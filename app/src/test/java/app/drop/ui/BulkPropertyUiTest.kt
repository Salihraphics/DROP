package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Note
import app.drop.ui.notes.BULK_PROP_NAME_TAG
import app.drop.ui.notes.BULK_PROP_VALUE_TAG
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Library selection → ⋮ → Set a property…: one property on every selected note, as in 0.10.0. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class BulkPropertyUiTest {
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

    private fun properties() = runBlocking { app.database.metaDao().allProperties() }

    @Test
    fun aPropertyIsSetOnEverySelectedNote() {
        settle()
        val (a, b) = runBlocking {
            val dao = app.database.noteDao()
            dao.insert(Note(title = "Paper one", body = "", createdAt = 1, updatedAt = 1)) to
                dao.insert(Note(title = "Paper two", body = "", createdAt = 2, updatedAt = 2))
        }
        runBlocking { app.database.noteDao().insert(Note(title = "Unrelated", body = "", createdAt = 3, updatedAt = 3)) }
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithText("Paper one").performTouchInput { longClick() }
        settle()
        rule.onNodeWithText("Paper two").performClick()
        settle()
        rule.onNodeWithTag("bulk-more").performClick()
        settle()
        rule.onNodeWithTag("bulk-property").performClick()
        settle()

        // A number that isn't one is refused and nothing changes.
        rule.onNodeWithTag(BULK_PROP_NAME_TAG).performTextInput("Year")
        rule.onNodeWithTag("bulk-prop-type-number").performClick()
        rule.onNodeWithTag(BULK_PROP_VALUE_TAG).performTextInput("soon")
        rule.onNodeWithTag("bulk-prop-save").performClick()
        settle()
        waitForTag("bulk-prop-error")
        rule.onNodeWithTag("bulk-prop-error").assertTextEquals(rule.activity.getString(R.string.prop_invalid_number))
        assertEquals(0, properties().size)

        rule.onNodeWithTag(BULK_PROP_VALUE_TAG).performTextReplacement("2024")
        rule.onNodeWithTag("bulk-prop-save").performClick()
        settle()
        rule.waitUntil(10_000) { properties().size == 2 }
        assertEquals(setOf(a, b), properties().map { it.noteId }.toSet())
        assertEquals(setOf("2024"), properties().map { it.value }.toSet())
        rule.onNodeWithText(rule.activity.resources.getQuantityString(R.plurals.bulk_property_done, 2, 2)).assertExists()
    }
}
