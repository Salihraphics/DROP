package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Familiarity
import app.drop.data.Note
import app.drop.data.Personalization
import app.drop.data.UseCase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Home shows one tip at a time, picked by the answers, once the library has something in it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class HomeTipUiTest {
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

    @Test
    fun aTipIsShownAndDismissed() {
        settle()
        rule.runOnUiThread { app.settings.setPersonalization(Personalization(useCases = setOf(UseCase.Tasks), familiarity = Familiarity.New)) }
        settle()
        // An empty library shows the first steps instead.
        waitForTag("dashboard-list")
        rule.onAllNodesWithTag("tip-tasks-resurface").assertCountEquals(0)

        runBlocking { app.database.noteDao().insert(Note(title = "Groceries", body = "", createdAt = 1, updatedAt = 1)) }
        waitForTag("tip-tasks-resurface")
        rule.onNodeWithText(rule.activity.getString(R.string.tip_tasks)).assertExists()
        rule.onNodeWithTag("tip-dismiss").performClick()
        settle()
        assertTrue("tasks-resurface" in app.settings.dismissedHints.value)
        rule.onAllNodesWithTag("tip-tasks-resurface").assertCountEquals(0)
        // The next tip takes its place.
        rule.onNodeWithTag("dashboard-list").performScrollToNode(hasTestTag("tip-links-share"))
    }
}
