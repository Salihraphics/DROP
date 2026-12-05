package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextRange
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Note
import app.drop.data.NoteFormat
import app.drop.ui.notes.FOCUS_EXIT_TAG
import app.drop.ui.notes.STATS_TAG
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** ⋮ → Focus Writer: only the words, with counts and an outline that jumps to a heading. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class FocusWriterUiTest {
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

    @Test
    fun focusWriterShowsCountsAndAnOutline() {
        settle()
        val body = "# Plan\nPack the bags today\n## Travel\nTrain at nine"
        runBlocking {
            app.database.noteDao().insert(Note(title = "Weekend", body = body, createdAt = 1, updatedAt = 1, format = NoteFormat.MARKDOWN))
        }
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithText("Weekend").performClick()
        settle()
        waitForTag("editor")
        rule.onAllNodesWithTag(STATS_TAG).assertCountEquals(0)

        rule.onNodeWithContentDescription(rule.activity.getString(R.string.note_more)).performClick()
        settle()
        rule.onNodeWithTag("focus-writer").performClick()
        settle()
        waitForTag(FOCUS_EXIT_TAG)
        // Only the text is counted: "Plan Pack the bags today Travel Train at nine" is 9 words.
        rule.onNodeWithTag(STATS_TAG).assertTextEquals("9 words · 42 characters · 1 min read")

        // How the counts are made.
        rule.onNodeWithTag("focus_stats_about").performClick()
        settle()
        rule.onNodeWithText(rule.activity.getString(R.string.fw_about_title)).assertExists()
        rule.onNodeWithText(rule.activity.getString(R.string.dialog_ok)).performClick()
        settle()

        // The outline lists the headings; choosing one puts the cursor at its start.
        rule.onNodeWithTag("focus_outline").performClick()
        settle()
        waitForTag("focus_outline_dialog")
        rule.onNodeWithTag("outline-0").assertExists()
        rule.onNodeWithTag("outline-2").performClick()
        settle()
        rule.onAllNodesWithTag("focus_outline_dialog").assertCountEquals(0)
        val selection = rule.onNodeWithTag("note-body").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        assertEquals(TextRange(25), selection)

        // Back leaves Focus Writer first, then the exit button is gone.
        rule.activity.onBackPressedDispatcher.onBackPressed()
        settle()
        rule.onAllNodesWithTag(FOCUS_EXIT_TAG).assertCountEquals(0)
        rule.onAllNodesWithTag(STATS_TAG).assertCountEquals(0)
        waitForTag("editor")
    }
}
