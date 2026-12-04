package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.data.Note
import app.drop.data.Reminder
import app.drop.resurface.ResurfaceTime
import app.drop.ui.spaces.DAILY_TAG
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** Spaces → Daily Log: the day's words are saved; captured, completed and planned items are listed by day. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class DailyLogUiTest {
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

    private fun waitUntil(check: () -> Boolean) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        Thread.sleep(20)
        check()
    }

    private fun entryOf(date: LocalDate) = runBlocking { app.database.dailyDao().get(date.toString()) }

    @Test
    fun aDayIsWrittenAndBrowsed() {
        settle()
        val now = System.currentTimeMillis()
        val (made, done, planned) = runBlocking {
            val dao = app.database.noteDao()
            val made = dao.insert(Note(title = "Shopping list", body = "", createdAt = now, updatedAt = now))
            val done = dao.insert(Note(title = "Pay rent", body = "", createdAt = now - 5L * 86_400_000, updatedAt = now, isTask = true, completedAt = now))
            val planned = dao.insert(Note(title = "Call the plumber", body = "", createdAt = now, updatedAt = now, isTask = true))
            app.database.reminderDao().put(Reminder(planned, ResurfaceTime.format(LocalDateTime.now().minusDays(2)), now))
            Triple(made, done, planned)
        }
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithTag("spaces").performClick()
        settle()
        rule.onNodeWithTag("space-DailyLog").performClick()
        settle()
        waitForTag(DAILY_TAG)

        // Today: what was captured and completed, and the overdue planned task (only once).
        rule.onAllNodesWithTag("daily-today").assertCountEquals(0)
        waitForTag("daily-note-$made")
        rule.onNodeWithTag("daily-list").performScrollToNode(hasTestTag("daily-note-$done"))
        // Completed today and so also last edited today: listed under both, as in 0.10.0.
        rule.onAllNodesWithTag("daily-note-$done").assertCountEquals(2)
        rule.onNodeWithTag("daily-list").performScrollToNode(hasTestTag("daily-planned-$planned"))
        rule.onAllNodesWithTag("daily-note-$planned").assertCountEquals(0)

        // A few words about the day are saved; emptying them removes the entry.
        rule.onNodeWithTag("daily-list").performScrollToNode(hasTestTag("daily-entry"))
        rule.onNodeWithTag("daily-entry").assertIsEnabled()
        rule.onNodeWithTag("daily-entry").performTextReplacement("  Quiet day, good walk.  ")
        val today = LocalDate.now()
        waitUntil { entryOf(today)?.text == "Quiet day, good walk." }

        // The day before is empty; Today comes back to the entry.
        rule.onNodeWithTag("daily-previous").performClick()
        settle()
        waitForTag("daily-nothing")
        rule.onNodeWithTag("daily-today").performClick()
        settle()
        waitForTag("daily-note-$made")
        rule.onNodeWithTag("daily-entry").assertTextContains("Quiet day, good walk.")
        rule.onNodeWithTag("daily-entry").performTextReplacement("")
        waitUntil { entryOf(today) == null }
        assertNull(entryOf(today))

        // Typing and leaving at once still saves.
        rule.onNodeWithTag("daily-entry").performTextReplacement("Left quickly")
        rule.onNodeWithTag("daily-previous").performClick()
        settle()
        waitUntil { entryOf(today)?.text == "Left quickly" }
        assertEquals("Left quickly", entryOf(today)?.text)
    }

    @Test
    fun homeOpensTheDailyLog() {
        settle()
        runBlocking {
            val now = System.currentTimeMillis()
            app.database.noteDao().insert(Note(title = "Something", body = "", createdAt = now, updatedAt = now))
        }
        waitForTag("dashboard-list")
        rule.onNodeWithTag("dashboard-list").performScrollToNode(hasTestTag("daily-open"))
        rule.onNodeWithTag("daily-open").performClick()
        settle()
        waitForTag(DAILY_TAG)
        waitForTag("daily-entry")
    }
}
