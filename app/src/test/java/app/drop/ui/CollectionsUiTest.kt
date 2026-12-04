package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.collections.RuleSet
import app.drop.data.Note
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Spaces → Smart Collections: a collection is made from rules and shows the notes matching them. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class CollectionsUiTest {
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
    fun aCollectionIsMadeFromRulesAndListsItsNotes() {
        settle()
        val (trip, _) = runBlocking {
            val dao = app.database.noteDao()
            dao.insert(Note(title = "Ferry times", body = "Istanbul", createdAt = 1, updatedAt = 1, pinned = true)) to
                dao.insert(Note(title = "Groceries", body = "milk", createdAt = 2, updatedAt = 2))
        }
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithTag("spaces").performClick()
        settle()
        rule.onNodeWithTag("space-Collections").performClick()
        settle()
        waitForTag("collections")
        rule.onNodeWithText(rule.activity.getString(R.string.collections_empty)).assertExists()
        rule.onNodeWithTag("collections-new").performClick()
        settle()
        waitForTag("collection_editor")

        // Saving without a name asks for one.
        rule.onNodeWithTag("collection-save").performClick()
        settle()
        rule.onNodeWithText(rule.activity.getString(R.string.collections_name_needed)).assertExists()

        rule.onNodeWithTag("collection_name").performTextReplacement("Istanbul")
        rule.onNodeWithTag("rule_value_0").performTextReplacement("istanbul")
        settle()
        rule.onNodeWithTag("collection_preview").performScrollTo().assertTextContains("1 note matches")

        // A second rule, "Pinned is No", with All: nothing matches; with Any: the trip again.
        rule.onNodeWithTag("collection-add-rule").performScrollTo().performClick()
        settle()
        rule.onNodeWithTag("rule_field_1").performScrollTo().performClick()
        settle()
        rule.onNodeWithText(rule.activity.getString(R.string.rule_field_pinned)).performClick()
        settle()
        rule.onNodeWithTag("rule_choice_1_false").performScrollTo().performClick()
        settle()
        rule.onNodeWithTag("collection_preview").performScrollTo().assertTextContains(rule.activity.getString(R.string.collections_no_match))
        rule.onNodeWithTag("match-any").performScrollTo().performClick()
        settle()
        rule.onNodeWithTag("collection_preview").performScrollTo().assertTextContains("2 notes match")
        rule.onNodeWithTag("rule_choice_1_true").performScrollTo().performClick()
        rule.onNodeWithTag("match-all").performScrollTo().performClick()
        settle()

        rule.onNodeWithTag("collection-save").performClick()
        settle()
        waitForTag("collection")
        waitForTag("collection-note-$trip")
        rule.onAllNodesWithTag("collection-note-$trip").assertCountEquals(1)

        val saved = runBlocking { app.database.collectionDao().all() }.single()
        assertEquals("Istanbul", saved.name)
        val rules = RuleSet.decode(saved.rules)!!
        assertEquals(true, rules.matchAll)
        assertEquals(listOf("text:contains:istanbul", "pinned:is:true"), rules.rules.map { "${it.field.id}:${it.op.id}:${it.value}" })
    }
}
