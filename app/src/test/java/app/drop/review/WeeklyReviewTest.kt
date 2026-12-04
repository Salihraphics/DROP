package app.drop.review

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.drop.data.DropDatabase
import app.drop.data.Note
import app.drop.data.Project
import app.drop.data.ProjectItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId

/** The weekly review lists the right notes, and Home offers it on the right days. */
@RunWith(RobolectricTestRunner::class)
class WeeklyReviewTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: DropDatabase
    private val zone = ZoneId.of("Europe/Istanbul")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private val now = at("2026-12-04T12:00") // a Friday

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, DropDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun listsOldOpenTasksAndThisWeeksLooseNotes() = runBlocking {
        val notes = db.noteDao()
        val oldTask = notes.insert(Note(title = "Old task", body = "", createdAt = at("2026-10-01T09:00"), updatedAt = 1, isTask = true))
        val newTask = notes.insert(Note(title = "New task", body = "", createdAt = at("2026-12-03T09:00"), updatedAt = 1, isTask = true))
        notes.insert(Note(title = "Done", body = "", createdAt = at("2026-12-02T09:00"), updatedAt = 1, isTask = true, completedAt = at("2026-12-03T10:00")))
        val loose = notes.insert(Note(title = "Loose", body = "", createdAt = at("2026-12-01T09:00"), updatedAt = 1))
        val filed = notes.insert(Note(title = "Filed", body = "", createdAt = at("2026-12-02T09:00"), updatedAt = 1))
        notes.insert(Note(title = "Last month", body = "", createdAt = at("2026-11-01T09:00"), updatedAt = 1))
        notes.insert(Note(title = "Trashed", body = "", createdAt = at("2026-12-02T09:00"), updatedAt = 1, deletedAt = 5))
        val project = db.projectDao().insert(Project(name = "P", createdAt = 1, updatedAt = 1))
        db.projectDao().addItem(ProjectItem(project, filed, 1))

        val snapshot = WeeklyReview(db, { now }, { zone }).load()
        assertEquals(listOf(oldTask, newTask), snapshot.openTasks.map { it.id })
        assertEquals(listOf(loose), snapshot.loose.map { it.id })
        assertEquals(4, snapshot.createdThisWeek) // new task, done, loose, filed; not the trashed or older ones
        assertEquals(1, snapshot.completedThisWeek)
        assertFalse(snapshot.isEmpty)
    }

    @Test
    fun homeOffersItFromTheReviewDayUntilDone() {
        val sunday = 7
        val friday = 5
        // Never reviewed: offered on the review day itself only.
        assertTrue(WeeklyReview.isDue(null, now, friday, zone))
        assertFalse(WeeklyReview.isDue(null, now, sunday, zone))
        // Reviewed last Sunday: this week's Friday is due if Friday is the day.
        val lastSunday = at("2026-11-29T20:00")
        assertTrue(WeeklyReview.isDue(lastSunday, now, friday, zone))
        // Reviewed this morning: not again this week.
        assertFalse(WeeklyReview.isDue(at("2026-12-04T08:00"), now, friday, zone))
        // Sunday reviewer on Friday: last Sunday's review covers the week.
        assertFalse(WeeklyReview.isDue(lastSunday, now, sunday, zone))
        // ... and on the next Sunday it's due again, also after missing a day.
        assertTrue(WeeklyReview.isDue(lastSunday, at("2026-12-06T10:00"), sunday, zone))
        assertTrue(WeeklyReview.isDue(lastSunday, at("2026-12-07T10:00"), sunday, zone))
        assertEquals(at("2026-11-29T00:00"), WeeklyReview.weekStart(now, sunday, zone))
        assertEquals(at("2026-12-04T00:00"), WeeklyReview.weekStart(now, friday, zone))
    }
}
