package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Note
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * 1.0 brief, Rich Text 2.0: a button on the formatting bar changes the selected text only, never
 * the rest of the line or the note. Checked through the editor itself, down to what is saved.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class SelectionFormattingUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = rule.activity.application as DropApplication

    private fun settle() {
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        rule.waitForIdle()
    }

    private fun waitForTag(tag: String) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun open(body: String): Long {
        settle()
        val id = runBlocking { app.database.noteDao().insert(Note(title = "Format me", body = body, createdAt = 1, updatedAt = 1)) }
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithText("Format me").performClick()
        settle()
        waitForTag("note-body")
        return id
    }

    private fun select(start: Int, end: Int) {
        rule.onNodeWithTag("note-body").performClick()
        rule.onNodeWithTag("note-body").performTextInputSelection(TextRange(start, end))
        settle()
    }

    private fun tool(label: Int) {
        rule.onNodeWithContentDescription(rule.activity.getString(label)).performClick()
        settle()
    }

    private fun savedBody(id: Long, expected: String) {
        runCatching {
            rule.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking { app.database.noteDao().getById(id) }!!.body == expected
            }
        }
        assertEquals(expected, runBlocking { app.database.noteDao().getById(id) }!!.body)
    }

    @Test
    fun inlineStylesChangeOnlyTheSelectedWords() {
        val id = open("Hello world again")
        select(6, 11)
        tool(R.string.fmt_bold)
        savedBody(id, "Hello **world** again")
        // Italic on a different, overlapping range leaves the bold where it was.
        select(0, 8)
        tool(R.string.fmt_italic)
        savedBody(id, "_Hello _**_wo_rld** again")
        // Pressing Bold again on the same words removes it from them only.
        select(6, 11)
        tool(R.string.fmt_bold)
        savedBody(id, "_Hello wo_rld again")
    }

    @Test
    fun aHeadingOnPartOfALineLeavesTheRestAlone() {
        val id = open("Intro text then a title")
        select(16, 23)
        tool(R.string.fmt_h2)
        savedBody(id, "Intro text then\n## a title")
    }
}
