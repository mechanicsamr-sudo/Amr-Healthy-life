package com.amr.companion

import com.amr.companion.data.ListeningSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class ListeningScheduleTest {
    // Sunday to Thursday, 09:00-17:00 (the defaults).
    private val l = ListeningSettings(scheduleEnabled = true)

    @Test fun nextStartSkipsWeekend() {
        // Thursday 2026-12-24 18:00 -> next is Sunday 2026-12-27 09:00 (Friday and Saturday off).
        assertEquals(LocalDateTime.of(2026, 12, 27, 9, 0), ListeningSchedule.nextStart(LocalDateTime.of(2026, 12, 24, 18, 0), l))
    }

    @Test fun nextStartLaterTodayOrTomorrow() {
        assertEquals(LocalDateTime.of(2026, 12, 21, 9, 0), ListeningSchedule.nextStart(LocalDateTime.of(2026, 12, 21, 8, 30), l))
        assertEquals(LocalDateTime.of(2026, 12, 22, 9, 0), ListeningSchedule.nextStart(LocalDateTime.of(2026, 12, 21, 9, 0), l))
    }

    @Test fun noDaysMeansNoStart() = assertNull(ListeningSchedule.nextStart(LocalDateTime.of(2026, 12, 21, 8, 0), l.copy(scheduleDays = emptySet())))

    @Test fun minutesLeftOnlyInsideWindow() {
        assertEquals(30L, ListeningSchedule.minutesLeftInWindow(LocalDateTime.of(2026, 12, 21, 16, 30), l))   // Monday
        assertNull(ListeningSchedule.minutesLeftInWindow(LocalDateTime.of(2026, 12, 21, 17, 0), l))
        assertNull(ListeningSchedule.minutesLeftInWindow(LocalDateTime.of(2026, 12, 25, 10, 0), l))          // Friday
        assertNull(ListeningSchedule.minutesLeftInWindow(LocalDateTime.of(2026, 12, 21, 10, 0), l.copy(scheduleEnabled = false)))
    }
}
