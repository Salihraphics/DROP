package app.drop.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Looper
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.Duration

/** Home → Link: the link on the clipboard becomes a note; without one, an empty note opens. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class LinkCaptureUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = rule.activity.application as DropApplication

    private fun settle() {
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        rule.waitForIdle()
    }

    private fun waitForTag(tag: String) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun clip(text: String) {
        rule.activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", text))
    }

    private fun tapLink() {
        waitForTag("dashboard-list")
        rule.onNodeWithTag("dashboard-list").performScrollToNode(hasTestTag("capture-link"))
        rule.onNodeWithTag("capture-link").performClick()
        settle()
    }

    @Test
    fun theClipboardLinkBecomesANote() {
        settle()
        clip("Worth reading: https://example.org/article.")
        tapLink()
        waitForTag("editor")
        val notes = runBlocking { app.database.noteDao().getActive() }
        assertEquals(listOf("https://example.org/article"), notes.map { it.body })
        assertEquals("https://example.org/article", notes.single().url)
    }

    @Test
    fun withoutALinkAnEmptyNoteOpens() {
        settle()
        clip("no link here")
        tapLink()
        waitForTag("editor")
        assertEquals(rule.activity.getString(R.string.dashboard_no_link), ShadowToast.getTextOfLatestToast())
    }
}
