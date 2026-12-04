package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Note
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Spaces → Knowledge Health: findings are listed; dismissing hides one; an empty note goes to Trash only after asking. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class HealthUiTest {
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
    fun findingsCanBeDismissedAndAnEmptyNoteTrashed() {
        settle()
        val (trip, empty) = runBlocking {
            val dao = app.database.noteDao()
            val now = System.currentTimeMillis()
            dao.insert(Note(title = "Trip", body = "See [[Nowhere]]", createdAt = now, updatedAt = now)) to
                dao.insert(Note(title = "", body = "", createdAt = now, updatedAt = now))
        }
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithTag("spaces").performClick()
        settle()
        rule.onNodeWithTag("space-Health").performClick()
        settle()
        waitForTag("health")
        waitForTag("finding-broken:$trip:nowhere")
        waitForTag("finding-empty:$empty")

        // Dismiss the broken link: it's hidden, and can be shown again.
        rule.onAllNodesWithTag("finding-dismiss")[0].performClick()
        settle()
        assertTrue("broken:$trip:nowhere" in app.healthDismissals.dismissed.value)
        rule.onAllNodesWithTag("finding-broken:$trip:nowhere").assertCountEquals(0)

        // The empty note: Trash after confirming.
        rule.onNodeWithTag("finding-trash").performClick()
        settle()
        rule.onNodeWithText(rule.activity.getString(R.string.health_trash_title)).assertExists()
        rule.onNode(hasText(rule.activity.getString(R.string.note_move_to_trash)) and hasAnyAncestor(isDialog())).performClick()
        rule.waitUntil(15_000) {
            shadowOf(Looper.getMainLooper()).idle()
            runBlocking { app.database.noteDao().getById(empty) }?.deletedAt != null
        }
        assertNotNull(runBlocking { app.database.noteDao().getById(empty) }!!.deletedAt)
        settle()
        rule.onNodeWithTag("health-list").performScrollToNode(hasTestTag("health-show-dismissed"))
        rule.onNodeWithTag("health-show-dismissed").performClick()
        settle()
        waitForTag("finding-broken:$trip:nowhere")
        assertEquals(0, rule.onAllNodesWithTag("finding-empty:$empty").fetchSemanticsNodes().size)
    }
}
