package app.drop.screens

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Note
import app.drop.data.Project
import app.drop.data.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Captures the main screens for design review. Runs only with -Dscreenshots=<folder>. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotHarness {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val out = System.getProperty("screenshots")?.let(::File)
    private val app get() = rule.activity.application as DropApplication

    private fun settle() {
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        Thread.sleep(200)
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        settle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitForTag(tag: String) = rule.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun s(id: Int) = rule.activity.getString(id)

    private fun seed() = runBlocking {
        val dao = app.database.noteDao()
        val now = System.currentTimeMillis()
        val h = 3_600_000L
        dao.insert(Note(title = "Trip to İzmir", body = "Book the ferry to Bozcaada.\nPack the camera and two lenses.", createdAt = now - 30 * h, updatedAt = now - 2 * h, pinned = true))
        dao.insert(Note(title = "Reading list", body = "Kitchen Confidential\nThe Design of Everyday Things\nhttps://example.com/longread", createdAt = now - 50 * h, updatedAt = now - 5 * h))
        dao.insert(Note(title = "Call the plumber", body = "", createdAt = now - 4 * h, updatedAt = now - 4 * h, isTask = true))
        dao.insert(Note(title = "Renew passport", body = "Photos are in the drawer", createdAt = now - 8 * h, updatedAt = now - 8 * h, isTask = true))
        dao.insert(Note(title = "Send the invoice", body = "", createdAt = now - 9 * h, updatedAt = now - 1 * h, isTask = true, completedAt = now - h))
        dao.insert(Note(title = "Meeting notes", body = "Launch moved to April.\nSarah drafts the onboarding email; Tom checks payments on older phones.", createdAt = now - 70 * h, updatedAt = now - 26 * h))
        dao.insert(Note(title = "", body = "Idea: a small widget that shows one random old note every morning.", createdAt = now - 90 * h, updatedAt = now - 60 * h))
        app.database.projectDao().insert(Project(name = "Home renovation", createdAt = now, updatedAt = now))
    }

    @Test
    fun capture() {
        assumeTrue("set -Dscreenshots to run", out != null)
        out!!.mkdirs()
        for (mode in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            val suffix = mode.name.lowercase()
            app.settings.setThemeMode(mode)
            if (mode == ThemeMode.Light) seed()
            settle()
            waitForTag("dashboard-list")
            shot("home-$suffix")
            rule.onNodeWithTag("nav-library").performClick()
            shot("library-$suffix")
            rule.onNodeWithText("Trip to İzmir").performClick()
            waitForTag("editor")
            shot("editor-$suffix")
            rule.activity.onBackPressedDispatcher.onBackPressed()
            settle()
            rule.onNodeWithContentDescription(s(R.string.home_settings)).performClick()
            shot("settings-$suffix")
            rule.activity.onBackPressedDispatcher.onBackPressed()
            settle()
            rule.onNodeWithTag("nav-home").performClick()
            settle()
        }
    }
}
