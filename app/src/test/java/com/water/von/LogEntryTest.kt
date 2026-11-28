package com.water.von

import com.water.von.data.LogEntry
import org.junit.Assert.*
import org.junit.Test

class LogEntryTest {

    @Test
    fun jsonRoundTrip_preservesAllFields() {
        val original = LogEntry(
            time = "20:15:30",
            channel = 2,
            level = "WARN",
            message = "热脉冲 CH2 检测到液体 (衰减比: 61.5%)",
            imagePath = "images/IMG_20261128_201530.jpg"
        )
        val json = original.toJsonString()
        val parsed = LogEntry.fromJsonString(json)

        assertNotNull(parsed)
        assertEquals(original, parsed)
    }

    @Test
    fun fromJsonString_returnsNullOnMalformedJson() {
        assertNull(LogEntry.fromJsonString("{broken json"))
    }
}
