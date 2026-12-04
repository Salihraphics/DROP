package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Note
import app.drop.data.Reminder
import app.drop.resurface.Preset
import app.drop.resurface.ResurfaceTime
import app.drop.ui.resurface.RESURFACE_DIALOG_TAG
import app.drop.ui.resurface.RESURFACE_TAG
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Resurface as in 0.10.0: ⋮ → Resurface… sets a time shown under the title; the Resurface
 * screen lists resurfaced and coming-up notes; Home shows a banner while notes wait.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ResurfaceUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = rule.activity.application as DropApplication

    private fun settle() {
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        Thread.sleep(150)
        rule.waitForIdle()
    }

    private fun waitForTag(tag: String) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitUntil(check: () -> Boolean) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(20)
        check()
    }

    private fun reminderOf(id: Long) = runBlocking { app.database.reminderDao().get(id) }

    private fun openMenuItem(tag: String) {
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.note_more)).performClick()
        settle()
        rule.onNodeWithTag(tag).performClick()
        settle()
    }

    @Test
    fun aNoteIsSetToResurfaceFromTheEditorAndCanBeRemoved() {
        settle()
        val id = runBlocking { app.database.noteDao().insert(Note(title = "Trip plan", body = "Book trains", createdAt = 1, updatedAt = 1)) }
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithText("Trip plan").performClick()
        settle()
        waitForTag("editor")
        rule.onAllNodesWithTag("resurface-chip").assertCountEquals(0)

        // A quick choice: tomorrow morning.
        openMenuItem("note-resurface")
        waitForTag(RESURFACE_DIALOG_TAG)
        rule.onAllNodesWithTag("resurface-remove").assertCountEquals(0)
        rule.onNodeWithTag("resurface-preset-${Preset.Tomorrow.name}").performClick()
        settle()
        val tomorrow = ResurfaceTime.format(LocalDate.now().plusDays(1).atTime(ResurfaceTime.MORNING))
        waitUntil { reminderOf(id)?.localTime == tomorrow }
        waitForTag("resurface-chip")

        // The chip reopens the choices, now with "Don't resurface".
        rule.onNodeWithTag("resurface-chip").performClick()
        settle()
        waitForTag("resurface-remove")
        rule.onNodeWithTag("resurface-remove").performClick()
        settle()
        waitUntil { reminderOf(id) == null }
        rule.onAllNodesWithTag("resurface-chip").assertCountEquals(0)

        // A chosen date and time: the date picker starts on tomorrow, the time on 09:00.
        openMenuItem("note-resurface")
        waitForTag(RESURFACE_DIALOG_TAG)
        rule.onNodeWithTag("resurface-pick").performClick()
        settle()
        waitForTag("resurface-date-next")
        rule.onNodeWithTag("resurface-date-next").performClick()
        settle()
        waitForTag("resurface-time-done")
        rule.onNodeWithTag("resurface-time-done").performClick()
        settle()
        waitUntil { reminderOf(id)?.localTime == tomorrow }
        rule.onAllNodesWithTag("resurface-past").assertCountEquals(0)
    }

    @Test
    fun theResurfaceScreenListsResurfacedAndComingUpNotes() {
        settle()
        val (back, later) = runBlocking {
            val dao = app.database.noteDao()
            val back = dao.insert(Note(title = "Came back", body = "", createdAt = 1, updatedAt = 1))
            val later = dao.insert(Note(title = "Coming later", body = "", createdAt = 2, updatedAt = 2))
            val now = System.currentTimeMillis()
            val reminders = app.database.reminderDao()
            reminders.put(Reminder(back, ResurfaceTime.format(LocalDateTime.now().minusHours(2)), now, firedAt = now))
            reminders.put(Reminder(later, ResurfaceTime.format(LocalDateTime.now().plusDays(3)), now))
            back to later
        }

        // Home shows how many notes came back; the banner opens Resurface.
        waitForTag("due-banner")
        rule.onNodeWithTag("due-banner").performClick()
        settle()
        waitForTag(RESURFACE_TAG)
        waitForTag("reminder-$back")
        waitForTag("reminder-$later")
        rule.onNodeWithText(rule.activity.getString(R.string.resurface_section_due)).assertExists()
        rule.onNodeWithText(rule.activity.getString(R.string.resurface_section_upcoming)).assertExists()

        // Dismissing a resurfaced note clears its reminder.
        rule.onNode(hasText(rule.activity.getString(R.string.resurface_dismiss)) and hasAnyAncestor(hasTestTag("reminder-$back"))).performClick()
        settle()
        waitUntil { reminderOf(back) == null }
        rule.onAllNodesWithTag("reminder-$back").assertCountEquals(0)

        // A coming-up note's time can be changed.
        rule.onNode(hasText(rule.activity.getString(R.string.resurface_change)) and hasAnyAncestor(hasTestTag("reminder-$later"))).performClick()
        settle()
        waitForTag(RESURFACE_DIALOG_TAG)
        rule.onNodeWithTag("resurface-preset-${Preset.NextWeek.name}").performClick()
        settle()
        val nextWeek = ResurfaceTime.format(ResurfaceTime.presetTime(Preset.NextWeek, LocalDateTime.now())!!)
        waitUntil { reminderOf(later)?.localTime == nextWeek }
        assertNull(reminderOf(later)?.firedAt)

        // Opening it keeps the reminder and shows the time under the title.
        rule.onNode(hasText(rule.activity.getString(R.string.resurface_open)) and hasAnyAncestor(hasTestTag("reminder-$later"))).performClick()
        settle()
        waitForTag("editor")
        waitForTag("resurface-chip")
        assertNotNull(reminderOf(later))
    }

    @Test
    fun withNothingToResurfaceTheScreenExplainsHow() {
        settle()
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onAllNodesWithTag("due-banner").assertCountEquals(0)
        val id = runBlocking {
            val noteId = app.database.noteDao().insert(Note(title = "Waiting", body = "", createdAt = 1, updatedAt = 1))
            val now = System.currentTimeMillis()
            app.database.reminderDao().put(Reminder(noteId, ResurfaceTime.format(LocalDateTime.now().minusHours(1)), now, firedAt = now))
            noteId
        }
        // The Library shows the banner too.
        waitForTag("due-banner")
        rule.onNodeWithTag("due-banner").performClick()
        settle()
        waitForTag("reminder-$id")
        rule.onNodeWithTag(RESURFACE_TAG).assertExists()
        rule.onNode(hasText(rule.activity.getString(R.string.resurface_dismiss)) and hasAnyAncestor(hasTestTag("reminder-$id"))).performClick()
        settle()
        waitForTag("resurface-empty")
        assertEquals(null, reminderOf(id))
    }

    @Test
    fun settingsLeadToResurface() {
        settle()
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.home_settings)).performClick()
        settle()
        waitForTag("settings")
        rule.onNodeWithTag("open-resurface").performScrollTo().performClick()
        settle()
        waitForTag(RESURFACE_TAG)
        waitForTag("resurface-empty")
    }
}
