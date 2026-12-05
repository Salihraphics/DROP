package app.drop.ui.onboarding

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.drop.MainActivity
import app.drop.R
import app.drop.data.ExperienceStyle
import app.drop.data.Familiarity
import app.drop.data.Personalization
import app.drop.data.UseCase
import app.drop.experience.ReleaseNotesCatalog
import app.drop.ui.theme.DropTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which introduction pages people see, and the What's new card, as in 0.10.0. */
@RunWith(RobolectricTestRunner::class)
class OnboardingPagesTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun newcomersGetTheFullTourAndExperiencedPeopleTheShortOne() {
        val newcomer = pages(Personalization(familiarity = Familiarity.New))
        assertEquals(
            listOf(R.string.onb_welcome_title, R.string.onb_capture_title, R.string.onb_organize_title, R.string.onb_rediscover_title, R.string.onb_privacy_title),
            newcomer.map { it.title },
        )
        assertEquals(R.string.onb_organize_body_new, newcomer[2].body)
        assertEquals(R.string.onb_cap_note, newcomer[1].points.first().text)

        val experienced = pages(Personalization(familiarity = Familiarity.Experienced, longWriting = true, journal = true, privateNotes = true))
        assertEquals(
            listOf(
                R.string.onb_welcome_title, R.string.onb_diff_title, R.string.onb_write_title,
                R.string.onb_templates_title, R.string.onb_vault_title, R.string.onb_privacy_title,
            ),
            experienced.map { it.title },
        )
        assertEquals(listOf(R.string.onb_templates_point, R.string.onb_journal_point), experienced[3].points.map { it.text })
        assertNull(experienced[0].body)
    }

    @Test
    fun answersReorderWhatIsShown() {
        val p = Personalization(useCases = setOf(UseCase.Tasks, UseCase.Projects), style = ExperienceStyle.Explore, reminders = true)
        val list = pages(p)
        // Capture follows Home's quick-action order: notes first, then tasks.
        assertEquals(listOf(R.string.onb_cap_note, R.string.onb_cap_task), list[1].points.take(2).map { it.text })
        assertEquals(R.string.onb_org_projects, list[2].points.first().text)
        // Explore puts ECHO first, but reminders bring Resurface back to the top.
        assertEquals(listOf(R.string.onb_re_resurface, R.string.onb_re_echo, R.string.onb_re_links), list[3].points.map { it.text })
        assertNull(list[2].body)
    }

    /** People updating get a What's new for the version they install, in English and Turkish. */
    @Test
    fun theVersionBeingBuiltHasReleaseNotes() {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName!!
        assertEquals("1.0.0", version)
        val notes = ReleaseNotesCatalog.forVersion(version)!!
        assertEquals(5, notes.highlights.size)
        rule.runOnUiThread { rule.activity.setContent { DropTheme { WhatsNewCard(notes, onDismiss = {}) } } }
        rule.onNodeWithText(context.getString(R.string.whatsnew_title, version)).assertExists()
        notes.highlights.forEach { rule.onAllNodesWithText(context.getString(it.body)).assertCountEquals(1) }
    }

    @Test
    fun whatsNewListsTheHighlights() {
        val notes = ReleaseNotesCatalog.forVersion("0.10.0")!!
        var dismissed = 0
        rule.runOnUiThread { rule.activity.setContent { DropTheme { WhatsNewCard(notes, onDismiss = { dismissed++ }) } } }
        rule.onNodeWithText(context.getString(R.string.whatsnew_title, "0.10.0")).assertExists()
        notes.highlights.forEach { rule.onAllNodesWithText(context.getString(it.title)).assertCountEquals(1) }
        rule.onNodeWithTag("whats-new-done").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("done", 1, dismissed)
        rule.onNodeWithTag("whats-new-close").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("close", 2, dismissed)
    }
}
