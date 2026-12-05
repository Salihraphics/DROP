package app.drop.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Note
import app.drop.data.Reminder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Small 0.10.0 details: link buttons, the trash snackbar's View, task times on Home and Voice Dump's Cancel. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class SmallDetailsUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = rule.activity.application as DropApplication

    private fun s(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun settle() {
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        rule.waitForIdle()
    }

    private fun waitForTag(tag: String) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForText(text: String) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun openLibrary() {
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
    }

    @Test
    fun libraryCardsOpenLinksAndOfferSelectOnLongPress() {
        settle()
        val id = runBlocking { app.database.noteDao().insert(Note(title = "Article", body = "https://example.org/a", url = "https://example.org/a", createdAt = 1, updatedAt = 1)) }
        openLibrary()
        waitForTag("card-open-link")
        rule.onNodeWithContentDescription(s(R.string.link_open_host, "example.org"), useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("note-card-$id").assert(
            SemanticsMatcher("long press is labelled Select") { node ->
                node.children.any { it.config.getOrNull(SemanticsActions.OnLongClick)?.label == s(R.string.bulk_select_action) } ||
                    node.config.getOrNull(SemanticsActions.OnLongClick)?.label == s(R.string.bulk_select_action)
            },
        )
        rule.onNodeWithTag("card-open-link", useUnmergedTree = true).performClick()
        settle()
        val opened = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, opened.action)
        assertEquals("https://example.org/a", opened.dataString)
        // Opening the link doesn't open the note.
        rule.onAllNodesWithTag("editor").assertCountEquals(0)
    }

    @Test
    fun theEditorShowsTheNoteLinkWithOpenAndCopy() {
        settle()
        runBlocking { app.database.noteDao().insert(Note(title = "Read later", body = "See https://example.org/page for more", createdAt = 1, updatedAt = 1)) }
        openLibrary()
        rule.onNodeWithText("Read later").performClick()
        settle()
        waitForTag("link-row")
        rule.onNodeWithText("example.org", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("link-copy").performClick()
        settle()
        val clip = rule.activity.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals("https://example.org/page", clip?.getItemAt(0)?.text?.toString())
        waitForText(s(R.string.link_copied))
    }

    @Test
    fun theTrashSnackbarCanOpenTheTrash() {
        settle()
        runBlocking { app.database.noteDao().insert(Note(title = "Old idea", body = "Gone soon", createdAt = 1, updatedAt = 1)) }
        openLibrary()
        rule.onNodeWithText("Old idea").performClick()
        settle()
        rule.onNodeWithContentDescription(s(R.string.note_more)).performClick()
        settle()
        rule.onNodeWithTag("move-to-trash").performClick()
        settle()
        waitForText(s(R.string.home_view_trash))
        rule.onNodeWithText(s(R.string.home_view_trash)).performClick()
        settle()
        waitForTag("trash")
        waitForText("Old idea")
    }

    @Test
    fun undatedTasksNeedNoHeadingAndTimedTasksSayWhen() {
        settle()
        val now = System.currentTimeMillis()
        val undated = runBlocking { app.database.noteDao().insert(Note(title = "Water plants", body = "", isTask = true, createdAt = now, updatedAt = now)) }
        waitForTag("task-$undated")
        rule.onNodeWithTag("dashboard-list").performScrollToNode(hasTestTag("task-$undated"))
        settle()
        rule.onAllNodesWithText(s(R.string.dashboard_group_no_date)).assertCountEquals(0)
        rule.onAllNodesWithTag("tasks-times-note").assertCountEquals(0)

        // A task whose time has come says "Due now", and the section explains where times come from.
        val due = runBlocking {
            val id = app.database.noteDao().insert(Note(title = "Call the bank", body = "", isTask = true, createdAt = now, updatedAt = now))
            val past = LocalDateTime.now().minusHours(1).truncatedTo(ChronoUnit.MINUTES).toString()
            app.database.reminderDao().put(Reminder(noteId = id, localTime = past, createdAt = now))
            id
        }
        waitForTag("task-$due")
        rule.onNodeWithTag("dashboard-list").performScrollToNode(hasTestTag("task-$due"))
        settle()
        waitForText(s(R.string.dashboard_when_due))
        assertTrue(rule.onAllNodesWithText(s(R.string.dashboard_group_due)).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText(s(R.string.dashboard_group_no_date)).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithTag("dashboard-list").performScrollToNode(hasTestTag("tasks-times-note"))
        rule.onNodeWithText(s(R.string.dashboard_times_note)).assertExists()
    }

    @Test
    fun aRecordingCanBeCancelled() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        // Without on-device recognition Voice Dump opens on recording.
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false)
        settle()
        waitForTag("dashboard-list")
        rule.onNodeWithTag("dashboard-list").performScrollToNode(hasTestTag("capture-voice"))
        rule.onNodeWithTag("capture-voice").performClick()
        settle()
        rule.waitUntil(10_000) { rule.onAllNodesWithText(s(R.string.voice_record_hint)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("voice-start").performScrollTo().performClick()
        settle()
        waitForTag("voice-cancel")
        rule.onNodeWithTag("voice-cancel").performScrollTo().performClick()
        settle()
        waitForTag("voice-start")
        // Nothing was kept, and nothing waits for review.
        rule.onAllNodesWithTag("voice-discard").assertCountEquals(0)
        assertEquals(0, runBlocking { app.database.noteDao().allNotes() }.size)
    }
}
