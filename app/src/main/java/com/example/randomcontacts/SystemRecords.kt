package com.tongxunlu.shengsheng

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.provider.Telephony.Sms
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class Kind(val label: String, val uri: Uri) {
    CONTACT("联系人", RawContacts.CONTENT_URI),
    CALL("通话记录", Calls.CONTENT_URI),
    SMS("短信", Sms.CONTENT_URI)
}

private fun Collection<Long>.placeholders() = joinToString(",") { "?" }

class SystemRecords(context: Context) {
    private val resolver = context.contentResolver

    private fun query(
        uri: Uri, columns: Array<String>, filter: String? = null, args: Array<String>? = null,
        order: String? = null, read: (Cursor) -> Unit
    ) {
        val cursor = resolver.query(uri, columns, filter, args, order)
            ?: error("系统未返回查询结果，请检查读取权限。")
        cursor.use(read)
    }

    private fun existingNumbers(phones: List<String>): Set<String> {
        if (phones.isEmpty()) return emptySet()
        val wanted = phones.toHashSet()
        val result = hashSetOf<String>()
        // Read only the number column; do not keep unrelated phone numbers.
        query(Phone.CONTENT_URI, arrayOf(Phone.NUMBER)) { c ->
            while (result.size < wanted.size && c.moveToNext()) {
                val number = localMobile(c.getString(0).orEmpty())
                if (number in wanted) result.add(number)
            }
        }
        return result
    }

    private fun CallRow.code() = when (type) {
        "incoming" -> Calls.INCOMING_TYPE
        "outgoing" -> Calls.OUTGOING_TYPE
        else -> Calls.MISSED_TYPE
    }

    private fun SmsRow.code() =
        if (direction == "inbox") Sms.MESSAGE_TYPE_INBOX else Sms.MESSAGE_TYPE_SENT

    private suspend fun pendingRows(kind: Kind, preview: Preview): List<Int> {
        val sms = kind == Kind.SMS
        val keys = if (sms) preview.sms.map { EntryKey(it.epochMs, it.phone, it.code(), it.body) }
            else preview.calls.map { EntryKey(it.epochMs, it.phone, it.code(), it.durationSeconds.toString()) }
        val columns = if (sms) arrayOf(Sms.DATE, Sms.ADDRESS, Sms.TYPE, Sms.BODY)
            else arrayOf(Calls.DATE, Calls.NUMBER, Calls.TYPE, Calls.DURATION)
        val existing = mutableSetOf<EntryKey>()
        val wanted = keys.toHashSet()
        for (times in keys.map { it.time }.distinct().chunked(200)) {
            currentCoroutineContext().ensureActive()
            query(kind.uri, columns, "${columns[0]} IN (${times.placeholders()})",
                times.map(Long::toString).toTypedArray()) { c ->
                while (c.moveToNext()) {
                    val key = EntryKey(c.getLong(0), localMobile(c.getString(1).orEmpty()), c.getInt(2), c.getString(3).orEmpty())
                    if (key in wanted) existing.add(key)
                }
            }
        }
        return newIndices(keys, existing)
    }

    private fun insertContact(person: Person): Uri? {
        val operations = arrayListOf(
            ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, null)
                .withValue(RawContacts.ACCOUNT_NAME, null).build()
        )
        fun field(mime: String) = ContentProviderOperation.newInsert(Data.CONTENT_URI)
            .withValueBackReference(Data.RAW_CONTACT_ID, 0).withValue(Data.MIMETYPE, mime)
        operations += field(StructuredName.CONTENT_ITEM_TYPE)
            .withValue(StructuredName.DISPLAY_NAME, person.name).build()
        operations += field(Phone.CONTENT_ITEM_TYPE)
            .withValue(Phone.NUMBER, person.phone).withValue(Phone.TYPE, Phone.TYPE_MOBILE).build()
        val details = listOf(person.company, person.title).filter { it.isNotBlank() }.joinToString(" / ")
        val note = listOf(person.note, details, "[通讯录生生]").filter { it.isNotBlank() }.joinToString("\n")
        operations += field(Note.CONTENT_ITEM_TYPE).withValue(Note.NOTE, note).build()
        return resolver.applyBatch(ContactsContract.AUTHORITY, operations).firstOrNull()?.uri
    }

    private fun insertSms(row: SmsRow): Uri? {
        val inbox = row.direction == "inbox"
        val values = ContentValues().apply {
            put(Sms.ADDRESS, row.phone)
            put(Sms.BODY, row.body)
            put(Sms.DATE, row.epochMs)
            put(Sms.TYPE, if (inbox) Sms.MESSAGE_TYPE_INBOX else Sms.MESSAGE_TYPE_SENT)
            put(Sms.READ, 1)
            put(Sms.SEEN, 1)
        }
        return resolver.insert(if (inbox) Sms.Inbox.CONTENT_URI else Sms.Sent.CONTENT_URI, values)
    }

    private fun insertCall(row: CallRow): Uri? {
        val values = ContentValues().apply {
            put(Calls.NUMBER, row.phone)
            put(Calls.CACHED_NAME, row.name)
            put(Calls.CACHED_NUMBER_TYPE, Phone.TYPE_MOBILE)
            put(Calls.DATE, row.epochMs)
            put(Calls.DURATION, row.durationSeconds.toLong())
            put(Calls.NEW, 0)
            put(Calls.IS_READ, 1)
            put(Calls.NUMBER_PRESENTATION, Calls.PRESENTATION_ALLOWED)
            put(Calls.TYPE, row.code())
        }
        return resolver.insert(Calls.CONTENT_URI, values)
    }

    suspend fun write(kind: Kind, preview: Preview, progress: (Int, Int) -> Unit): String {
        val callNumbers = if (kind == Kind.CALL) preview.calls.map { it.phone }.distinct() else emptyList()
        val matched = existingNumbers(callNumbers)
        if (matched.size < callNumbers.size) {
            return "尚有 ${callNumbers.size - matched.size} 个通话号码未在通讯录中匹配。请先导入本批联系人，未写入通话。"
        }
        val indices = if (kind == Kind.CONTACT) {
            val existing = existingNumbers(preview.contacts.map { it.phone })
            preview.contacts.indices.filter { preview.contacts[it].phone !in existing }
        } else pendingRows(kind, preview)
        val total = preview.size(kind)
        val skipped = total - indices.size
        progress(0, indices.size)
        val inserted = linkedMapOf<Long, Int>()
        var problem: String? = null
        try {
            for (index in indices) {
                currentCoroutineContext().ensureActive()
                val uri = when (kind) {
                    Kind.CONTACT -> insertContact(preview.contacts[index])
                    Kind.CALL -> insertCall(preview.calls[index])
                    Kind.SMS -> insertSms(preview.sms[index])
                }
                val id = uri?.lastPathSegment?.toLongOrNull()
                if (id == null || id <= 0 || id in inserted) {
                    problem = "系统未返回有效的新记录 ID"
                    break
                }
                inserted[id] = index
                if (inserted.size % 25 == 0 || inserted.size == indices.size) progress(inserted.size, indices.size)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = if (e is SecurityException) "系统拒绝写入，请检查权限及默认应用" else e.javaClass.simpleName
        }
        return buildString {
            append("${kind.label}：写入 ${inserted.size} / $total")
            if (skipped > 0) append("，跳过重复 $skipped 条")
            if (callNumbers.isNotEmpty()) append("，系统通讯录匹配 ${matched.size} / ${callNumbers.size} 个号码")
            if (problem != null) append("。已停止：$problem")
            if (kind == Kind.CALL && inserted.isNotEmpty()) {
                try {
                    append("，按 ID、号码和时间核实 ${verifyCalls(inserted, preview.calls)} 条")
                } catch (e: Exception) {
                    append("，回读失败（${e.javaClass.simpleName}）")
                }
            }
        }
    }

    private fun verifyCalls(inserted: Map<Long, Int>, rows: List<CallRow>): Int {
        val verified = hashSetOf<Long>()
        for (batch in inserted.keys.chunked(200)) {
            query(Calls.CONTENT_URI, arrayOf(Calls._ID, Calls.NUMBER, Calls.DATE),
                "${Calls._ID} IN (${batch.placeholders()})", batch.map(Long::toString).toTypedArray()) { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val row = rows[inserted[id] ?: continue]
                    if (row.phone == localMobile(cursor.getString(1).orEmpty()) && row.epochMs == cursor.getLong(2)) verified.add(id)
                }
            }
        }
        return verified.size
    }

    // Raw contact IDs match applyBatch results. Never delete an entire merged contact.
    private fun contacts(search: String, page: Int): Page {
        var result = Page(emptyList(), false)
        query(Phone.CONTENT_URI, arrayOf(Phone.RAW_CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER),
            order = "${Phone.DISPLAY_NAME} ASC, ${Phone.RAW_CONTACT_ID} ASC, ${Phone._ID} ASC") { c ->
            val source = sequence {
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    yield(Record(id, 0, "${c.getString(1) ?: "未命名"}  ${c.getString(2).orEmpty()}\n联系人条目 #$id"))
                }
            }.filter { it.label.contains(search.trim(), ignoreCase = true) }.distinctBy { it.id }
            result = pageOf(source, "", page)
        }
        val ids = result.rows.map { it.id }
        if (ids.isEmpty()) return result
        val versions = mutableMapOf<Long, Long>()
        query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID, RawContacts.VERSION),
            "${RawContacts._ID} IN (${ids.placeholders()}) AND ${RawContacts.DELETED}=0",
            ids.map(Long::toString).toTypedArray()) { c ->
            while (c.moveToNext()) versions[c.getLong(0)] = c.getLong(1)
        }
        return result.copy(rows = result.rows.mapNotNull { row ->
            versions[row.id]?.let { row.copy(stamp = it) }
        })
    }

    fun list(kind: Kind, search: String, page: Int): Page {
        if (kind == Kind.CONTACT) return contacts(search, page)
        val sms = kind == Kind.SMS
        val columns = if (sms) arrayOf(Sms._ID, Sms.DATE, Sms.ADDRESS, Sms.BODY)
            else arrayOf(Calls._ID, Calls.DATE, Calls.NUMBER, Calls.CACHED_NAME, Calls.TYPE)
        var result = Page(emptyList(), false)
        query(kind.uri, columns, order = "${columns[1]} DESC, _id DESC") { c ->
            val source = sequence {
                while (c.moveToNext()) {
                    val time = c.getLong(1)
                    val number = c.getString(2) ?: "未知号码"
                    val text = c.getString(3).orEmpty()
                    val title = if (sms) number else "$text  $number"
                    val info = if (sms) text.take(36) else when (c.getInt(4)) {
                        Calls.INCOMING_TYPE -> "呼入"
                        Calls.OUTGOING_TYPE -> "呼出"
                        Calls.MISSED_TYPE -> "未接"
                        else -> "通话"
                    }
                    yield(Record(c.getLong(0), time, "$title\n${formatTimestamp(time)}  $info"))
                }
            }
            result = pageOf(source, search, page)
        }
        return result
    }

    suspend fun delete(kind: Kind, selected: List<Record>): String {
        val removed = mutableSetOf<String>()
        var problem: String? = null
        try {
            for (item in selected) {
                currentCoroutineContext().ensureActive()
                val stamp = when (kind) {
                    Kind.CONTACT -> RawContacts.VERSION
                    Kind.CALL -> Calls.DATE
                    Kind.SMS -> Sms.DATE
                }
                if (resolver.delete(kind.uri, "_id=? AND $stamp=?", arrayOf(item.id.toString(), item.stamp.toString())) > 0) {
                    removed.add(item.id.toString())
                }
            }
        } catch (e: SecurityException) {
            problem = "权限不足或默认应用已变化"
        } catch (e: RuntimeException) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            problem = e.javaClass.simpleName
        }
        val reason = problem ?: "记录已变化或系统限制删除"
        val suffix = if (removed.size == selected.size) "" else "。未完成：$reason"
        return "${kind.label}：已删除 ${removed.size} / ${selected.size} 条$suffix"
    }
}
