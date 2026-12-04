package app.drop.ui.spaces

import app.drop.data.Note
import app.drop.data.TaskWithTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** How 0.10.0 put a day together for the Daily Log. */
class DayViewTest {
    private val today = LocalDate.of(2026, 3, 4)

    private fun note(id: Long) = Note(id = id, title = "N$id", body = "", createdAt = 1, updatedAt = 1)

    private fun task(id: Long, at: String?) = TaskWithTime(id, "T$id", "", false, 1, at, null)

    @Test
    fun plannedTasksAreListedOnceAndOverdueOnesShowToday() {
        val plans = listOf(task(1, "2026-03-04T09:00"), task(2, "2026-03-01T18:00"), task(3, "2026-03-06T09:00"), task(4, null))
        val day = dayView(today, today, created = listOf(note(1), note(5)), edited = listOf(note(3), note(6)), completed = listOf(note(7)), scheduled = plans)
        // Today: its own plan and the overdue one; not the one for later.
        assertEquals(listOf(1L, 2L), day.planned.map { it.id })
        // A task with a planned day is not repeated as created or edited.
        assertEquals(listOf(5L), day.created.map { it.id })
        assertEquals(listOf(6L), day.lastEdited.map { it.id })
        assertEquals(listOf(7L), day.completed.map { it.id })

        // On another day, overdue tasks are not shown.
        val earlier = dayView(today.minusDays(3), today, emptyList(), emptyList(), emptyList(), plans)
        assertEquals(listOf(2L), earlier.planned.map { it.id })
        assertTrue(dayView(today.minusDays(10), today, emptyList(), emptyList(), emptyList(), plans).isEmpty())
    }

    @Test
    fun dayBoundsFollowTheZone() {
        val (start, end) = dayBounds(today, ZoneOffset.ofHours(3))
        assertEquals(today.atStartOfDay().toInstant(ZoneOffset.ofHours(3)).toEpochMilli(), start)
        assertEquals(24L * 60 * 60 * 1000, end - start)
    }
}
