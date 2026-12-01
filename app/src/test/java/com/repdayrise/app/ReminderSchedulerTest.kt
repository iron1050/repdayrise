package com.repdayrise.app

import com.repdayrise.app.data.model.DaysMask
import com.repdayrise.app.data.model.Reminder
import com.repdayrise.app.notifications.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

class ReminderSchedulerTest {
    @Test
    fun nextTriggerPicksLaterTodayWhenScheduled() {
        val reminder = Reminder(id = 1, habitId = 1, hour = 9, minute = 30, daysMask = DaysMask.ALL)
        val now = LocalDateTime.of(2026, 9, 15, 8, 0) // Tuesday 08:00
        assertEquals(LocalDateTime.of(2026, 9, 15, 9, 30), ReminderScheduler.nextTrigger(reminder, now))
    }

    @Test
    fun nextTriggerSkipsUnscheduledDays() {
        val mondayOnly = DaysMask.with(0, DayOfWeek.MONDAY)
        val reminder = Reminder(id = 1, habitId = 1, hour = 9, minute = 0, daysMask = mondayOnly)
        val now = LocalDateTime.of(2026, 9, 15, 8, 0) // Tuesday
        assertEquals(LocalDateTime.of(2026, 9, 21, 9, 0), ReminderScheduler.nextTrigger(reminder, now))
    }

    @Test
    fun nextTriggerReturnsNullWhenNoDaysSelected() {
        val reminder = Reminder(id = 1, habitId = 1, hour = 9, minute = 0, daysMask = 0)
        val now = LocalDateTime.of(2026, 9, 15, 8, 0)
        assertNull(ReminderScheduler.nextTrigger(reminder, now))
    }
}
