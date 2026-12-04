package app.drop.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.util.zip.ZipFile

/**
 * Export and import from the screens. The first test is 0.10.0's empty-export bug: the export dialog
 * closed before the file picker answered, so the chosen file was created but never written.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class PortabilityUiTest {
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

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out waiting for $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
    }

    /** Answers the file picker DROP just opened with [uri], as the system would. */
    private fun answerPicker(expectedAction: String, uri: Uri): Intent {
        val started = shadowOf(rule.activity).nextStartedActivityForResult
        assertEquals(expectedAction, started.intent.action)
        shadowOf(rule.activity).receiveResult(started.intent, Activity.RESULT_OK, Intent().setData(uri))
        return started.intent
    }

    private fun newFile(name: String): File = File(rule.activity.cacheDir, "picked").apply { mkdirs() }.let { File(it, name) }.apply { delete() }

    @Test
    fun aSavedNoteIsWrittenEvenThoughTheDialogClosedFirst() {
        settle()
        runBlocking { app.database.noteDao().insert(Note(title = "Packing", body = "passport\ncharger", createdAt = 1, updatedAt = 2)) }
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithText("Packing").performClick()
        settle()
        waitForTag("editor")
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.note_more)).performClick()
        settle()
        rule.onNodeWithTag("export-note-menu").performClick()
        settle()
        waitForTag("export-note")
        rule.onNodeWithTag("export-save").performClick()
        settle()
        // The dialog is gone before the picker answers; that is what lost the file in 0.10.0.
        assertTrue(rule.onAllNodesWithTag("export-note").fetchSemanticsNodes().isEmpty())

        val file = newFile("Packing.md")
        val asked = answerPicker(Intent.ACTION_CREATE_DOCUMENT, Uri.fromFile(file))
        assertEquals("Packing.md", asked.getStringExtra(Intent.EXTRA_TITLE))
        waitFor("the note file") { file.length() > 0 }
        val text = file.readText()
        assertTrue(text, text.startsWith("---\ntitle: \"Packing\"\n"))
        assertTrue(text, text.endsWith("# Packing\n\npassport\ncharger\n"))
    }

    private fun openPortability() {
        settle()
        waitForTag("nav-library")
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.home_settings)).performClick()
        settle()
        waitForTag("settings")
        rule.onNodeWithTag("open-portability").performScrollTo().performClick()
        settle()
        waitForTag("portability")
    }

    @Test
    fun thePortableArchiveHoldsTheLibrary() {
        settle()
        runBlocking {
            app.database.noteDao().insert(Note(title = "One", body = "first", createdAt = 1, updatedAt = 1))
            app.database.noteDao().insert(Note(title = "Two", body = "second", createdAt = 2, updatedAt = 2))
        }
        openPortability()
        rule.onNodeWithTag("export-archive").performClick()
        settle()
        val file = newFile("drop-export.zip")
        answerPicker(Intent.ACTION_CREATE_DOCUMENT, Uri.fromFile(file))
        waitFor("the archive") { file.length() > 0 && runCatching { ZipFile(file).use { it.size() } }.getOrDefault(0) >= 4 }
        val names = ZipFile(file).use { z -> z.entries().toList().map { it.name } }
        assertEquals(listOf("README.md", "notes/One.md", "notes/Two.md", "drop-backup.json"), names)
    }

    @Test
    fun markdownFilesAreShownFirstAndThenAdded() {
        openPortability()
        val file = newFile("Ideas.md").apply { writeText("---\ntitle: \"Ideas\"\n---\n# Ideas\n\n- [ ] paint the shed\n") }
        rule.onNodeWithTag("import-markdown").performClick()
        settle()
        answerPicker(Intent.ACTION_OPEN_DOCUMENT, Uri.fromFile(file))
        waitForTag("import_preview")
        rule.onNodeWithTag("import_preview").performScrollToNode(hasTestTag("import-item-0"))
        // Nothing is added until the person confirms.
        assertEquals(0, runBlocking { app.database.noteDao().allNotes() }.size)
        rule.onNodeWithTag("import-confirm").performClick()
        settle()
        waitFor("the imported note") { runBlocking { app.database.noteDao().allNotes() }.isNotEmpty() }
        val note = runBlocking { app.database.noteDao().allNotes() }.single()
        assertEquals("Ideas", note.title)
        assertEquals("- [ ] paint the shed", note.body)
        waitFor("the preview to close") { rule.onAllNodesWithTag("import_preview").fetchSemanticsNodes().isEmpty() }
    }
}
