package com.tongxunlu.shengsheng

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class GeneratorTest {
    @Test fun generatedContactsAreStableUniqueAndBounded() {
        val a = Generator.contacts(5000, seed = 42)
        val b = Generator.contacts(5000, seed = 42)
        assertEquals(5000, a.size)
        assertEquals(a.map { it.phone }, b.map { it.phone })
        assertEquals(5000, a.map { it.phone }.toSet().size)
        assertTrue(a.all { it.phone.matches(Regex("\\d{11}")) })
    }
    @Test fun callsAlwaysReferenceCurrentContactsAndMissedCallsHaveZeroDuration() {
        val people = Generator.contacts(80, seed = 7)
        val range = TimeRange.parse("2026-03-01", "2026-03-31", ZoneId.of("UTC"))
        val calls = Generator.callRows(people, 5000, range.startEpochMs, range.endEpochMs)
        assertEquals(5000, calls.size)
        val names = people.associate { it.phone to it.name }
        assertTrue(calls.all { names[it.phone] == it.name })
        assertTrue(calls.zipWithNext().all { (newer, older) -> newer.epochMs >= older.epochMs })
        assertTrue(calls.filter { it.type == "missed" }.all { it.durationSeconds == 0 })
        assertTrue(calls.all { it.epochMs in range.startEpochMs..range.endEpochMs })
    }
    @Test fun smsGenerationKeepsContactNumbersAndValidDates() {
        val people = Generator.contacts(80, seed = 9)
        val range = TimeRange.parse("2026-02-01", "2026-02-28", ZoneId.of("UTC"))
        val messages = Generator.smsRows(people, 5000, range.startEpochMs, range.endEpochMs, "混合")
        assertEquals(5000, messages.size)
        val phones = people.map(Person::phone).toSet()
        assertTrue(messages.filter { it.direction == "sent" }.all { it.phone in phones })
        assertTrue(messages.all { it.epochMs in range.startEpochMs..range.endEpochMs })
    }
    @Test fun dateRangeRejectsReversedAndInvalidDates() {
        assertTrue(runCatching { TimeRange.parse("2026-02-02", "2026-02-01") }.isFailure)
        assertTrue(runCatching { TimeRange.parse("2026-02-30", "2026-03-01") }.isFailure)
    }
    @Test(timeout = 5000) fun singleNightInstantTerminatesAndKeepsExactTime() {
        val people = Generator.contacts(50, 1)
        val midnight = TimeRange.parse("2026-02-01", "2026-02-01").startEpochMs
        val calls = Generator.callRows(people, 10, midnight, midnight)
        assertTrue(calls.all { it.epochMs == midnight })
        val sms = Generator.smsRows(people, 10, midnight, midnight, "家人")
        assertTrue(sms.all { it.epochMs == midnight })
    }

    @Test fun smsStyleSelectsExpectedContacts() {
        val people = Generator.contacts(80, seed = 9)
        val groups = people.associate { it.phone to it.group }
        for (style in listOf("家人", "同事", "客户", "情侣")) {
            val messages = Generator.smsRows(people, 120, 0, 86400000, style)
            assertEquals(120, messages.size)
            assertTrue(messages.all { if (style == "情侣") groups[it.phone] != "家人" else groups[it.phone] == style })
        }
    }
}
