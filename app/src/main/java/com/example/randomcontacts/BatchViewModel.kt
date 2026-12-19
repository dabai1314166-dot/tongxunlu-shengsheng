package com.tongxunlu.shengsheng

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

data class Preview(
    val contacts: List<Person> = emptyList(),
    val calls: List<CallRow> = emptyList(),
    val sms: List<SmsRow> = emptyList(),
    val callSpec: GenerationSpec? = null,
    val smsSpec: GenerationSpec? = null
) {
    fun size(kind: Kind) = when (kind) {
        Kind.CONTACT -> contacts.size
        Kind.CALL -> calls.size
        Kind.SMS -> sms.size
    }
}

data class Action(val kind: Kind, val deleting: Boolean, val search: String = "", val page: Int = 0)

data class Screen(
    val preview: Preview = Preview(),
    val message: String = "",
    val busy: Boolean = false,
    val picker: Pair<Action, Page>? = null,
    val progress: Pair<Int, Int>? = null,
    val history: String = ""
)

class BatchViewModel(app: Application) : AndroidViewModel(app) {
    private val records = SystemRecords(app)
    private val batch = app.getSharedPreferences("contact_batch_v1", Context.MODE_PRIVATE)
    val screen = MutableStateFlow(Screen())
    var pending: Action? = null
    var batches: List<ContactBatch> = emptyList()
        private set

    init {
        generateContacts()
    }

    private fun task(title: String, work: suspend (Preview) -> Screen) {
        val current = screen.value
        if (current.busy) return
        screen.value = current.copy(busy = true, message = title, picker = null)
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { work(current.preview) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                Screen(current.preview, "系统拒绝访问，请检查权限和默认应用。")
            } catch (e: Exception) {
                val reason = if (e is IllegalArgumentException && e.message?.startsWith("本批") == true) e.message
                    else "操作失败（${e.javaClass.simpleName}），请检查系统权限或参数。"
                Screen(current.preview, reason.orEmpty())
            }
            screen.value = result.copy(history = (result.message + "\n" + current.history).take(3000))
        }
    }

    fun generateContacts(requested: Int? = null, restore: ContactBatch? = null) {
        task("正在准备联系人…") {
            val history = batch.getString("history", null).orEmpty().lines().mapNotNull(ContactBatch::decode)
            val previous = history.firstOrNull() ?: if (batch.contains("seed"))
                ContactBatch(batch.getLong("seed", 0), batch.getInt("count", 50).coerceIn(1, 5000), 0)
                else null
            val chosen = restore ?: if (requested == null) previous else null
            val active = chosen ?: ContactBatch(Random.nextLong(), requested ?: 50, System.currentTimeMillis())
            val preview = Preview(contacts = Generator.contacts(active.count, active.seed))
            batches = active.activate(history)
            batch.edit().putString("history", batches.joinToString("\n") { it.encode() })
                .remove("seed").remove("count").apply()
            val label = if (chosen == null) "生成" else "恢复"
            Screen(preview, "已$label ${active.count} 位联系人。请先导入联系人，再导入对应通话。")
        }
    }

    fun generate(kind: Kind, spec: GenerationSpec) {
        task("正在生成${kind.label}…") { old ->
            val start = spec.range.startEpochMs
            val end = currentDayEnd(spec.range)
            val updated = when (kind) {
                Kind.CALL -> old.copy(callSpec = spec,
                    calls = Generator.callRows(old.contacts, spec.count, start, end))
                Kind.SMS -> old.copy(smsSpec = spec,
                    sms = Generator.smsRows(old.contacts, spec.count, start, end, spec.style))
                Kind.CONTACT -> error("请单独生成联系人")
            }
            Screen(updated, "已生成 ${spec.count} 条${kind.label}。请到预览页核对后导入。")
        }
    }

    fun run(action: Action) {
        val kind = action.kind
        task(if (action.deleting) "正在读取${kind.label}…" else "正在写入${kind.label}，请勿退出…") { preview ->
            if (action.deleting) {
                val page = records.list(kind, action.search, action.page)
                Screen(preview, "第 ${action.page + 1} 页 · ${page.rows.size} 条${kind.label}", picker = action to page)
            } else {
                val result = records.write(kind, preview) { done, total ->
                    screen.update { it.copy(progress = done to total) }
                }
                Screen(preview, result)
            }
        }
    }

    fun dismissPicker() {
        screen.value = screen.value.copy(picker = null)
    }

    fun delete(kind: Kind, selected: List<Record>) {
        task("正在删除所选${kind.label}…") { Screen(it, records.delete(kind, selected)) }
    }
}
