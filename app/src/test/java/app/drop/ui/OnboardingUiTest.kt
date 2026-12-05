package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.CaptureWhere
import app.drop.data.ThemeMode
import app.drop.data.UseCase
import app.drop.ui.onboarding.INTRO_TAG
import app.drop.ui.onboarding.MORE_QUESTIONS_TAG
import app.drop.ui.onboarding.PERSONALIZE_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * A new installation, as in 0.10.0: the optional questions, then an introduction shaped by the
 * answers, then Home. Skipping the questions still introduces DROP, and that can be skipped too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp", application = DropApplication::class)
class OnboardingUiTest {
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

    @Test
    fun answersShapeTheIntroductionAndAreSaved() {
        settle()
        waitForTag(PERSONALIZE_TAG)
        assertFalse(app.settings.onboardingDone.value)

        // What DROP is for: several answers allowed.
        tap("use-Tasks")
        tap("use-Research")
        tap("use-Research")
        rule.onNodeWithTag("use-Tasks").assertIsOn()
        // "Answer a few more" opens the optional questions.
        tap(MORE_QUESTIONS_TAG)
        tap("style-Organized")
        tap("personalize-next")
        tap("familiar-Experienced")
        tap("personalize-next")
        // Where: on the go.
        tap("where-OnTheGo")
        tap("personalize-next")
        // Dictation: no, so the speech language is never asked.
        tap("answer-no")
        tap("personalize-next")
        rule.onAllNodesWithTag("speech-tr-TR").assertCountEquals(0)
        // Skip the yes/no questions up to the theme.
        repeat(8) { tap("personalize-skip-question") }
        tap("theme-Dark")
        tap("personalize-next")

        // Answered, so the introduction has no Skip; Experienced people get the short version.
        waitForTag(INTRO_TAG)
        rule.onAllNodesWithTag("intro-skip").assertCountEquals(0)
        rule.onNodeWithTag("intro-page-0").assertExists()
        tap("intro-next")
        tap("intro-back")
        tap("intro-next")
        tap("intro-next")
        rule.onNodeWithTag("intro-next").assertTextContains(rule.activity.getString(R.string.onb_finish))
        tap("intro-next")

        waitForTag("dashboard-list")
        val p = app.settings.personalization.value
        assertEquals(setOf(UseCase.Tasks), p.useCases)
        assertEquals(CaptureWhere.OnTheGo, p.where)
        assertEquals(false, p.dictation)
        assertNull(p.savesLinks)
        assertEquals(ThemeMode.Dark, app.settings.themeMode.value)
        assertTrue(app.settings.onboardingDone.value)
    }

    @Test
    fun skippingStillIntroducesDropAndThatCanBeSkippedToo() {
        settle()
        waitForTag(PERSONALIZE_TAG)
        tap("personalize-skip")
        waitForTag(INTRO_TAG)
        tap("intro-skip")
        waitForTag("dashboard-list")
        assertTrue(app.settings.onboardingDone.value)
        assertTrue(app.settings.personalization.value.useCases.isEmpty())
        // Not asked again.
        rule.activity.recreate()
        settle()
        waitForTag("dashboard-list")
        rule.onAllNodesWithTag(PERSONALIZE_TAG).assertCountEquals(0)
    }
}
