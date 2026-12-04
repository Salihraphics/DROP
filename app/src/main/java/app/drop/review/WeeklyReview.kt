package app.drop.review

import app.drop.data.DropDatabase
import app.drop.data.Note
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** What the weekly review shows: open tasks (oldest first), the week's notes not in a project yet, and a short summary. */
data class ReviewSnapshot(
    val openTasks: List<Note>,
    val loose: List<Note>,
    val createdThisWeek: Int,
    val completedThisWeek: Int,
) {
    val isEmpty: Boolean get() = openTasks.isEmpty() && loose.isEmpty()
}

/**
 * A few minutes once a week to tidy what was captured: finish or drop old tasks and put new notes
 * into projects. It only reads; every change goes through the usual actions (complete, project,
 * Trash with undo), so nothing here can lose a note.
 */
class WeeklyReview(
    private val database: DropDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    suspend fun load(): ReviewSnapshot {
        val now = clock()
        val since = now - WEEK
        val notes = database.noteDao()
        return ReviewSnapshot(
            openTasks = notes.openTasksOldestFirst(MAX_ITEMS),
            loose = notes.looseSince(since, MAX_ITEMS),
            createdThisWeek = notes.countCreatedSince(since),
            completedThisWeek = notes.countCompletedSince(since),
        )
    }

    companion object {
        const val WEEK = 7 * 24 * 60 * 60 * 1000L
        const val MAX_ITEMS = 50

        /** Midnight on the latest [reviewDay] (1 = Monday … 7 = Sunday) at or before [now]. */
        fun weekStart(now: Long, reviewDay: Int, zone: ZoneId): Long {
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val day = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.of(reviewDay.coerceIn(1, 7))))
            return day.atStartOfDay(zone).toInstant().toEpochMilli()
        }

        /**
         * Whether Home offers the review: from the review day on, until a review is done (or skipped)
         * that week. Someone who never reviewed is offered it on the review day itself, not before.
         */
        fun isDue(lastReviewAt: Long?, now: Long, reviewDay: Int, zone: ZoneId): Boolean {
            val start = weekStart(now, reviewDay, zone)
            if (lastReviewAt == null) {
                return Instant.ofEpochMilli(now).atZone(zone).dayOfWeek.value == reviewDay.coerceIn(1, 7)
            }
            return lastReviewAt < start
        }
    }
}
