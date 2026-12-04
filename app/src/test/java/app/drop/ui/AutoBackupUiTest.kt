package app.drop.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.backup.AutoBackupProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Settings → Automatic backup: turning it on asks for a folder, and a folder DROP can't reach is said plainly. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class AutoBackupUiTest {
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
    fun turningItOnAsksForAFolder() {
        settle()
        waitForTag("nav-library")
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.home_settings)).performClick()
        settle()
        waitForTag("settings")
        rule.onNodeWithTag("auto-backup-toggle").performScrollTo().performClick()
        settle()

        val started = shadowOf(rule.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, started.intent.action)
        val tree = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FDROP")
        shadowOf(rule.activity).receiveResult(started.intent, Activity.RESULT_OK, Intent().setData(tree))
        settle()

        val state = app.settings.autoBackupState
        assertTrue(state.enabled)
        assertEquals(tree.toString(), state.folder)
        rule.onNodeWithTag("auto-backup-toggle").assertIsOn()
        rule.onNodeWithTag("auto-backup-folder").assertTextContains("Documents/DROP", substring = true)

        // The test system holds no permission for that folder, so the first backup fails, and says why.
        rule.waitUntil(15_000) {
            shadowOf(Looper.getMainLooper()).idle()
            app.settings.autoBackupState.problem != null
        }
        assertEquals(AutoBackupProblem.FolderUnavailable, app.settings.autoBackupState.problem)
        settle()
        rule.onNodeWithTag("auto-backup-problem").performScrollTo()
    }
}
