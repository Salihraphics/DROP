package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.ExperienceStyle
import app.drop.ui.onboarding.INTRO_TAG
import app.drop.ui.onboarding.PERSONALIZE_TAG
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Settings → Personalization shows and changes the answers; About shows the introduction again. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class PersonalizationSettingsUiTest {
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

    private fun tap(tag: String) {
        waitForTag(tag)
        rule.onNodeWithTag(tag).performClick()
        settle()
    }

    private fun openSettings() {
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.home_settings)).performClick()
        settle()
        waitForTag("settings")
    }

    @Test
    fun answersAreShownAndChanged() {
        settle()
        openSettings()
        rule.onNodeWithTag("personal-summary").performScrollTo().assertTextEquals(rule.activity.getString(R.string.settings_personal_none))
        rule.onNodeWithTag("edit-personalization").performScrollTo().performClick()
        settle()
        waitForTag(PERSONALIZE_TAG)
        // Editing: Cancel instead of Skip, and Save on the last question.
        rule.onNodeWithTag("personalize-skip").assertTextContains(rule.activity.getString(R.string.dialog_cancel))
        tap("personalize-next")
        tap("style-Organized")
        tap("personalize-next")
        rule.onNodeWithTag("personalize-next").assertTextContains(rule.activity.getString(R.string.onb_save))
        tap("personalize-next")
        waitForTag("settings")
        assertEquals(ExperienceStyle.Organized, app.settings.personalization.value.style)
        rule.onNodeWithTag("personal-summary").performScrollTo().assertTextEquals(rule.activity.getString(R.string.style_organized))

        // Cancel keeps the answers.
        rule.onNodeWithTag("edit-personalization").performScrollTo().performClick()
        settle()
        tap("personalize-next")
        tap("style-Organized")
        tap("personalize-skip")
        waitForTag("settings")
        assertEquals(ExperienceStyle.Organized, app.settings.personalization.value.style)
    }

    @Test
    fun theIntroductionCanBeSeenAgain() {
        settle()
        openSettings()
        // This version has release notes, so What's new can be opened again from Settings.
        rule.onNodeWithTag("show-whats-new").performScrollTo().performClick()
        settle()
        waitForTag("whats-new-done")
        rule.onNodeWithTag("whats-new-done").performScrollTo().performClick()
        settle()
        rule.onNodeWithTag("show-intro").performScrollTo().performClick()
        settle()
        waitForTag(INTRO_TAG)
        rule.onAllNodesWithTag("intro-skip").assertCountEquals(0)
        rule.activity.onBackPressedDispatcher.onBackPressed()
        settle()
        waitForTag("settings")
    }
}
