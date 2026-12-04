package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Note
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Editor → Aliases & properties: added from the sheet, summed up under the note. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class MetadataUiTest {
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
    fun aliasesAndPropertiesAreAddedFromTheSheet() {
        settle()
        val id = runBlocking {
            app.database.noteDao().insert(Note(title = "Istanbul trip", body = "Plan", createdAt = 1, updatedAt = 1))
        }
        runBlocking { app.database.noteDao().insert(Note(title = "City break", body = "", createdAt = 2, updatedAt = 2)) }
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithText("Istanbul trip").performClick()
        settle()
        waitForTag("editor")
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.note_more)).performClick()
        settle()
        rule.onNodeWithTag("note-metadata").performClick()
        settle()
        waitForTag("metadata")

        // The title itself is refused; a name another note has is accepted with a warning.
        rule.onNodeWithTag("alias_input").performTextReplacement("istanbul trip")
        rule.onNodeWithTag("alias-add").performClick()
        settle()
        rule.onNodeWithTag("alias-message").assertTextContains(rule.activity.getString(R.string.alias_same_as_title))
        rule.onNodeWithTag("alias_input").performTextReplacement("City break")
        rule.onNodeWithTag("alias-add").performClick()
        settle()
        waitForTag("alias-message")
        rule.onNodeWithTag("alias-message").assertTextContains("City break", substring = true)

        rule.onNodeWithTag("prop-add").performScrollTo().performClick()
        settle()
        rule.onNodeWithTag("prop_name").performTextReplacement("Budget")
        rule.onNodeWithTag("prop-type-number").performClick()
        rule.onNodeWithTag("prop_value").performTextReplacement("lots")
        rule.onNodeWithTag("prop-save").performScrollTo().performClick()
        settle()
        rule.onNodeWithTag("prop-error").assertTextContains(rule.activity.getString(R.string.prop_invalid_number))
        rule.onNodeWithTag("prop_value").performTextReplacement("12000")
        rule.onNodeWithTag("prop-save").performScrollTo().performClick()
        settle()
        waitForTag("prop-budget")

        val props = runBlocking { app.metadata.observeProperties(id).first() }
        assertEquals(listOf("Budget" to "12000"), props.map { it.name to it.value })
        assertEquals(listOf("City break"), runBlocking { app.metadata.observeAliases(id).first() }.map { it.alias })

        rule.onNodeWithTag("metadata-close").performClick()
        settle()
        waitForTag("metadata-summary")
        rule.onNodeWithTag("metadata-summary", useUnmergedTree = true).performScrollTo()
        rule.onNodeWithText("City break", substring = true, useUnmergedTree = true).assertTextContains("Budget: 12000", substring = true)
    }
}
