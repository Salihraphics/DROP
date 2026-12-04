package app.drop.ui

import android.os.Looper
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Under a note: its [[links]] (open, create the missing note) and the notes linking to it; the menu adds a link. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class LinksUiTest {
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

    private fun waitUntil(cond: () -> Boolean) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        cond()
    }

    private fun openNote(title: String) {
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithText(title).performClick()
        settle()
        waitForTag("editor")
    }

    @Test
    fun linksAndBacklinksAreShownAndAMissingNoteCanBeCreated() {
        settle()
        val packing = runBlocking {
            app.database.noteDao().insert(Note(title = "Trip", body = "See [[Packing]] and [[Hotels]]", createdAt = 1, updatedAt = 1))
            app.database.noteDao().insert(Note(title = "Packing", body = "Socks", createdAt = 2, updatedAt = 2))
        }
        openNote("Trip")
        waitForTag("links-in-note")
        val chips = hasTestTag("link-chip")
        rule.onNode(chips and hasText("Packing", substring = true)).assertExists()
        rule.onNode(chips and hasText("Hotels", substring = true) and hasText(rule.activity.getString(R.string.links_missing), substring = true)).assertExists()

        // The missing one: confirm, and DROP creates the note and opens it.
        rule.onNode(chips and hasText("Hotels", substring = true)).performScrollTo().performClick()
        settle()
        rule.onNodeWithText(rule.activity.getString(R.string.links_create)).performClick()
        waitUntil { runBlocking { app.database.noteDao().getActive() }.any { it.title == "Hotels" } }
        val hotels = runBlocking { app.database.noteDao().getActive() }.single { it.title == "Hotels" }
        waitUntil { runBlocking { app.database.linkDao().forSource(1) }.any { it.targetId == hotels.id } }
        settle()

        // The new note lists Trip under "Linked from".
        waitForTag("backlinks")
        rule.onNodeWithTag("backlink-1").assertExists()
        assertTrue(runBlocking { app.database.linkDao().forSource(1) }.any { it.targetId == packing })
    }

    @Test
    fun linkToANoteAddsALinkToThePickedNote() {
        settle()
        runBlocking {
            app.database.noteDao().insert(Note(title = "Ideas", body = "Start", createdAt = 1, updatedAt = 1))
            app.database.noteDao().insert(Note(title = "Reading list", body = "", createdAt = 2, updatedAt = 2))
        }
        openNote("Ideas")
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.note_more)).performClick()
        settle()
        rule.onNodeWithTag("link-to-note").performClick()
        settle()
        waitForTag("note-picker")
        rule.onNode(hasAnyAncestor(hasTestTag("note-picker")) and hasText("Reading list")).performClick()
        settle()
        waitUntil { runBlocking { app.database.linkDao().forSource(1) }.isNotEmpty() }
        assertEquals("Start [[Reading list]]", runBlocking { app.database.noteDao().getById(1) }!!.body)
        assertEquals(2L, runBlocking { app.database.linkDao().forSource(1) }.single().targetId)
        waitForTag("links-in-note")
    }
}
