package app.drop.resurface

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.drop.data.DropDatabase
import app.drop.data.Note
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** When notes come back: presets, the single alarm for the soonest reminder, and firing exactly once. */
@RunWith(RobolectricTestRunner::class)
class ResurfacerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: DropDatabase
    private val zone: ZoneId = ZoneOffset.UTC
    private var now = LocalDateTime.of(2026, 3, 4, 10, 0) // a Wednesday

    private val alarms = object : AlarmScheduler {
        var at: Long? = null
        override fun set(atMillis: Long) { at = atMillis }
        override fun cancel() { at = null }
    }

    private val notifier = object : ResurfaceNotifier {
        val shown = mutableListOf<Pair<Long, String>>()
        val cancelled = mutableListOf<Long>()
        override fun canNotify() = true
        override fun show(noteId: Long, title: String) { shown += noteId to title }
        override fun cancel(noteId: Long) { cancelled += noteId }
    }

    private lateinit var resurfacer: Resurfacer

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, DropDatabase::class.java).allowMainThreadQueries().build()
        resurfacer = Resurfacer(db.reminderDao(), db.noteDao(), alarms, notifier, clock = { now.toInstant(ZoneOffset.UTC).toEpochMilli() }, zone = { zone })
    }

    @After
    fun tearDown() = db.close()

    private fun millis(t: LocalDateTime) = t.toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun presetsMatchTheOriginal() {
        assertEquals(LocalDateTime.of(2026, 3, 4, 14, 0), ResurfaceTime.presetTime(Preset.LaterToday, now))
        assertEquals(LocalDateTime.of(2026, 3, 5, 9, 0), ResurfaceTime.presetTime(Preset.Tomorrow, now))
        assertEquals(LocalDateTime.of(2026, 3, 7, 9, 0), ResurfaceTime.presetTime(Preset.Weekend, now))
        assertEquals(LocalDateTime.of(2026, 3, 9, 9, 0), ResurfaceTime.presetTime(Preset.NextWeek, now))
        // Too late in the evening for "later today".
        assertNull(ResurfaceTime.presetTime(Preset.LaterToday, LocalDateTime.of(2026, 3, 4, 18, 30)))
        // Times are kept to the minute, as local wall-clock text.
        assertEquals("2026-03-05T09:00", ResurfaceTime.format(LocalDateTime.of(2026, 3, 5, 9, 0, 41)))
        assertNull(ResurfaceTime.parse("not a time"))
    }

    @Test
    fun theSoonestReminderSetsTheAlarmAndFiresOnce() = runBlocking {
        val a = db.noteDao().insert(Note(title = "Call bank", body = "", createdAt = 1, updatedAt = 1))
        val b = db.noteDao().insert(Note(title = "", body = "Renew passport\nsoon", createdAt = 2, updatedAt = 2))
        resurfacer.schedule(a, now.plusDays(2))
        resurfacer.schedule(b, now.plusHours(1))
        assertEquals(millis(now.plusHours(1)), alarms.at)

        now = now.plusHours(1)
        resurfacer.sync()
        assertEquals(listOf(b to "Renew passport"), notifier.shown)
        assertNotNull(db.reminderDao().get(b)?.firedAt)
        assertEquals(millis(now.plusDays(2).minusHours(1)), alarms.at)

        // A second sync does not show it again.
        resurfacer.sync()
        assertEquals(1, notifier.shown.size)

        // Rescheduling clears the fired state; cancelling removes it and its notification.
        resurfacer.schedule(b, now.plusHours(2))
        assertNull(db.reminderDao().get(b)?.firedAt)
        assertEquals(millis(now.plusHours(2)), alarms.at)
        resurfacer.cancel(b)
        resurfacer.cancel(a)
        assertNull(db.reminderDao().get(b))
        assertNull(alarms.at)
        assertEquals(true, b in notifier.cancelled)
    }

    @Test
    fun remindersOfNotesInTrashAreDropped() = runBlocking {
        val id = db.noteDao().insert(Note(title = "Old", body = "", createdAt = 1, updatedAt = 1))
        resurfacer.schedule(id, now.plusMinutes(5))
        db.noteDao().setDeletedAt(id, 1)
        now = now.plusMinutes(10)
        resurfacer.sync()
        assertEquals(emptyList<Pair<Long, String>>(), notifier.shown)
        assertNull(db.reminderDao().get(id))
    }
}
