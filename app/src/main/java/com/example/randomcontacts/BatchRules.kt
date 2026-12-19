package com.tongxunlu.shengsheng

import java.time.Instant
import java.time.ZoneId

data class ContactBatch(val seed: Long, val count: Int, val created: Long) {
    fun encode() = "$seed:$count:$created"

    companion object {
        fun decode(text: String): ContactBatch? {
            val fields = text.split(':')
            if (fields.size != 3) return null
            val seed = fields[0].toLongOrNull() ?: return null
            val count = fields[1].toIntOrNull()?.takeIf { it in 1..5000 } ?: return null
            val created = fields[2].toLongOrNull() ?: return null
            return ContactBatch(seed, count, created)
        }
    }

    fun activate(history: List<ContactBatch>) =
        (listOf(this) + history).distinctBy { it.seed to it.count }.take(8)
}

data class GenerationSpec(val count: Int, val range: TimeRange, val style: String = "")

fun localMobile(value: String): String {
    val compact = value.filterNot { it.isWhitespace() || it == '-' || it == '(' || it == ')' }
    return when {
        compact.startsWith("+86") && compact.length == 14 -> compact.drop(3)
        compact.startsWith("0086") && compact.length == 15 -> compact.drop(4)
        else -> compact
    }
}

data class EntryKey(val time: Long, val number: String, val type: Int, val detail: String)

// Return source indices, not a second mutable copy of the preview.
fun newIndices(keys: List<EntryKey>, existing: Set<EntryKey>): List<Int> {
    val seen = existing.toMutableSet()
    return keys.indices.filter { seen.add(keys[it]) }
}

const val PAGE_SIZE = 200
data class Record(val id: Long, val stamp: Long, val label: String)
data class Page(val rows: List<Record>, val more: Boolean)

fun pageOf(source: Sequence<Record>, search: String, page: Int): Page {
    require(page in 0..(Int.MAX_VALUE / PAGE_SIZE))
    val term = search.trim()
    val slice = source.filter { it.label.contains(term, ignoreCase = true) }
        .drop(page * PAGE_SIZE).take(PAGE_SIZE + 1).toList()
    return Page(slice.take(PAGE_SIZE), slice.size > PAGE_SIZE)
}

fun currentDayEnd(range: TimeRange, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Long {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return if (Instant.ofEpochMilli(range.endEpochMs).atZone(zone).toLocalDate() == today)
        now.coerceIn(range.startEpochMs, range.endEpochMs) else range.endEpochMs
}
