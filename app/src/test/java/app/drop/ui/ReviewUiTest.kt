package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.data.Note
import app.drop.data.Project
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
import java.time.LocalDate

/** The weekly review from Home: complete an old task, file a loose note, finish. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ReviewUiTest {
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

    private fun waitFor(condition: () -> Boolean) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    @Test
    fun aReviewFromHome() {
        settle()
        val now = System.currentTimeMillis()
        var task = 0L
        var loose = 0L
        runBlocking {
            task = app.database.noteDao().insert(Note(title = "Renew passport", body = "", createdAt = now - 40L * 86_400_000, updatedAt = now, isTask = true))
            loose = app.database.noteDao().insert(Note(title = "Gift ideas", body = "", createdAt = now - 86_400_000, updatedAt = now))
            app.database.projectDao().insert(Project(name = "Birthday", createdAt = now, updatedAt = now))
        }
        // Today is the review day.
        app.settings.setReviewDay(LocalDate.now().dayOfWeek.value)
        waitForTag("dashboard-list")
        rule.onNodeWithTag("dashboard-list").performScrollToNode(hasTestTag("review-start"))
        rule.onNodeWithTag("review-start").performClick()
        settle()
        waitForTag("review-item-$task")

        rule.onNodeWithTag("review-complete-$task").performClick()
        settle()
        waitFor { runBlocking { app.database.noteDao().getById(task) }?.completedAt != null }
        assertTrue(rule.onAllNodesWithTag("review-item-$task").fetchSemanticsNodes().isEmpty())

        rule.onNodeWithTag("review-list").performScrollToNode(hasTestTag("review-project-$loose"))
        rule.onNodeWithTag("review-project-$loose").performClick()
        settle()
        // Under a loaded machine the project dialog can take a moment to appear.
        waitFor { rule.onAllNodesWithText("Birthday").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Birthday").performClick()
        settle()
        waitFor { runBlocking { app.database.projectDao().allItems() }.any { it.noteId == loose } }

        rule.onNodeWithTag("review-list").performScrollToNode(hasTestTag("review-finish"))
        rule.onNodeWithTag("review-finish").performClick()
        settle()
        assertNotNull(app.settings.lastReviewAt.value)
        // Done for this week: Home no longer offers it.
        waitForTag("dashboard-list")
        assertEquals(0, rule.onAllNodesWithTag("review-start").fetchSemanticsNodes().size)
    }
}
