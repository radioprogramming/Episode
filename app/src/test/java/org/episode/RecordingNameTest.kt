package org.episode

import org.junit.Assert.*
import org.junit.Test

class RecordingNameTest {
    @Test fun transliterationAndSanitization() {
        assertEquals("Soobrazheniya", RecordingName.component("Соображения", "Unknown"))
        assertEquals("Ivan-Ivanov", RecordingName.component("Ivan / Ivanov", "Unknown"))
        assertEquals("Unknown", RecordingName.component("/..", "Unknown"))
        assertTrue(RecordingName.component("я".repeat(100), "Unknown").length <= 70)
    }
    @Test fun emptyFieldsAreUsable() {
        assertTrue(RecordingName.base(Project(), 0).startsWith("Unknown-Untitled-"))
    }
}
