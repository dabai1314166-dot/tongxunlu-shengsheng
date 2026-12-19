package com.tongxunlu.shengsheng

import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class BatchRulesTest {
    @Test fun mobileComparisonUsesWholeNumbers() {
        val local = "10000000000"
        assertEquals(local, localMobile("+86 (100) 0000-0000"))
        assertEquals(local, localMobile("0086 100 0000 0000"))
        assertEquals("0010000000000", localMobile("00 10000000000"))
        assertEquals("+8610000", localMobile("+86 10000"))
    }

    @Test fun identicalRowsAndPriorImportsAreSkipped() {
        val a = EntryKey(42, "A", 1, "15")
        val b = a.copy(number = "B")
        val keys = listOf(a, b, b, a.copy(type = 2), a.copy(time = 43), a.copy(detail = "16"))
        assertEquals(listOf(1, 3, 4, 5), newIndices(keys, setOf(a)))
        assertTrue(newIndices(keys, keys.toSet()).isEmpty())
    }

    @Test fun smsBodyIsPartOfDuplicateCheck() {
        val a = EntryKey(10, "A", 1, "明天见")
        val b = a.copy(detail = "几点？")
        assertEquals(listOf(1), newIndices(listOf(a, b, b), setOf(a)))
    }

    @Test fun filterPrecedesPagingAndLastPageIsExact() {
        val rows = (1L..800L).asSequence().map { Record(it, 0, if (it % 2 == 0L) "Alice" else "Bob") }
        val first = pageOf(rows, " ALICE ", 0)
        assertEquals(200, first.rows.size)
        assertTrue(first.more)
        assertEquals(400L, first.rows.last().id)
        val second = pageOf(rows, "ali", 1)
        assertEquals(402L, second.rows.first().id)
        assertEquals(800L, second.rows.last().id)
        assertFalse(second.more)
        assertTrue(pageOf(rows, "ali", 2).rows.isEmpty())
        assertTrue(pageOf(rows, "none", 0).rows.isEmpty())
        assertTrue(runCatching { pageOf(rows, "", -1) }.isFailure)
    }

    @Test fun recentBatchesAreBoundedAndStableWhenRestored() {
        val original = (1L..10L).map { ContactBatch(it, 50, it) }
        val latest = original.last().activate(original)
        assertEquals(8, latest.size)
        assertEquals(original.last(), latest.first())
        val restored = latest[5].activate(latest)
        assertEquals(latest[5], restored.first())
        assertEquals(8, restored.distinct().size)
        val item = ContactBatch(Long.MIN_VALUE, 5000, 0)
        assertEquals(item, ContactBatch.decode(item.encode()))
        for (bad in listOf("x", "a:1:0", "1:5001:0", "1:0:1", "1:10:")) {
            assertNull(ContactBatch.decode(bad))
        }
    }

    @Test fun todayEndsAtNowEvenWithDst() {
        val zone = ZoneId.of("America/New_York")
        val day = TimeRange.parse("2026-03-08", "2026-03-08", zone)
        assertEquals(23 * 3600000L, day.endEpochMs - day.startEpochMs + 1)
        val now = day.startEpochMs + 123456L
        assertEquals(now, currentDayEnd(day, now, zone))
        assertEquals(day.endEpochMs, currentDayEnd(day, day.endEpochMs + 1, zone))
        assertEquals(day.startEpochMs, currentDayEnd(day, day.startEpochMs, zone))
    }

    @Test fun parameterChangesInvalidateMatchingSpec() {
        val spec = GenerationSpec(20, TimeRange(0, 50), "同事")
        assertEquals(spec, spec.copy())
        assertNotEquals(spec, spec.copy(style = "混合"))
        assertNotEquals(spec, spec.copy(count = 30))
        assertNotEquals(spec, spec.copy(range = TimeRange(1, 50)))
    }

    @Test fun tinyBatchRequiresAnAvailableGroup() {
        val people = Generator.contacts(1, 22)
        assertTrue(runCatching { Generator.smsRows(people, 1, 0, 5000, "客户") }.isFailure)
        val rows = Generator.smsRows(people, 200, 0, 5000, "混合")
        assertTrue(rows.all { it.phone == people.first().phone ||
            (it.direction == "inbox" && it.body.startsWith("【模拟通知】")) })
    }
}
