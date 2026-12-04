package app.drop.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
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
import app.drop.data.Attachment
import app.drop.data.AttachmentKind
import app.drop.data.Note
import app.drop.data.NoteProperty
import app.drop.data.OcrStatus
import app.drop.data.Project
import app.drop.data.ProjectItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Budget helpers on screen: a note's total, a project's totals, and a receipt's amount saved only after checking. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class BudgetUiTest {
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

    private fun openNote(title: String) {
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
        rule.onNodeWithText(title).performClick()
        settle()
        waitForTag("editor")
    }

    @Test
    fun aNoteWithAmountsShowsItsTotal() {
        settle()
        runBlocking { app.database.noteDao().insert(Note(title = "December", body = "Rent 1,200 $\nFood 350.50\nRefund -50\nTotal 1,500.50", createdAt = 1, updatedAt = 1)) }
        openNote("December")
        waitForTag("note-total")
        rule.onNodeWithTag("note-total-$", useUnmergedTree = true).assertTextContains("$1,500.50")
    }

    @Test
    fun aProjectAddsUpItsNumberProperties() {
        settle()
        val project = runBlocking {
            val meta = app.database.metaDao()
            val p = app.database.projectDao().insert(Project(name = "Holiday", createdAt = 1, updatedAt = 1))
            listOf("Flights" to "8400", "Hotel" to "9000.5", "Museum" to "1000").forEach { (title, amount) ->
                val id = app.database.noteDao().insert(Note(title = title, body = "", createdAt = 1, updatedAt = 1))
                app.database.projectDao().addItem(ProjectItem(p, id, 1))
                meta.putProperty(NoteProperty(id, "Amount", "amount", "number", amount))
            }
            // Text properties and notes in Trash don't count.
            val gone = app.database.noteDao().insert(Note(title = "Cancelled", body = "", createdAt = 1, updatedAt = 1, deletedAt = 5))
            app.database.projectDao().addItem(ProjectItem(p, gone, 1))
            meta.putProperty(NoteProperty(gone, "Amount", "amount", "number", "99999"))
            p
        }
        waitForTag("nav-library")
        rule.onNodeWithTag("spaces").performClick()
        settle()
        rule.onNodeWithTag("space-Projects").performClick()
        settle()
        rule.onNodeWithText("Holiday").performClick()
        settle()
        waitForTag("project-totals")
        rule.onNodeWithTag("project-total-amount").assertTextContains("18,400.50")
        assertEquals(project, project)
    }

    @Test
    fun aReceiptTotalIsSavedOnlyAfterChecking() {
        settle()
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawColor(Color.WHITE) }
        val file = File(rule.activity.cacheDir, "receipt.png").apply { outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val (noteId, attachmentId) = runBlocking {
            val noteId = app.database.noteDao().insert(Note(title = "Groceries", body = "", createdAt = 1, updatedAt = 1))
            file.copyTo(app.attachments.store.file("receipt.png"), overwrite = true)
            noteId to app.database.attachmentDao().insert(
                Attachment(
                    noteId = noteId, kind = AttachmentKind.Image.id, fileName = "receipt.png", displayName = "receipt.png", mimeType = "image/png",
                    sizeBytes = file.length(), createdAt = 1, ocrStatus = OcrStatus.Done.id,
                    ocrText = "MIGROS\nEKMEK *15,00\nARA TOPLAM *245,90\nTOPKDV *18,22\nTOPLAM *245,90", ocrUpdatedAt = 2,
                ),
            )
        }
        openNote("Groceries")
        waitForTag("attachment-$attachmentId")
        rule.onNodeWithTag("attachment-$attachmentId").performScrollTo().performClick()
        settle()
        waitForTag("receipt-suggestion")
        rule.onNodeWithTag("receipt-use").performScrollTo().performClick()
        settle()
        // Nothing is saved yet; the person corrects a misread digit first.
        assertEquals(0, runBlocking { app.database.metaDao().observeProperties(noteId).first() }.size)
        rule.onNodeWithTag("receipt-amount").performScrollTo().performTextReplacement("245.80")
        settle()
        rule.onNodeWithTag("receipt-save").performScrollTo().performClick()
        settle()
        rule.waitUntil(15_000) {
            shadowOf(Looper.getMainLooper()).idle()
            runBlocking { app.database.metaDao().observeProperties(noteId).first() }.isNotEmpty()
        }
        val saved = runBlocking { app.database.metaDao().observeProperties(noteId).first() }.single()
        assertEquals("Amount", saved.name)
        assertEquals("number", saved.type)
        assertEquals("245.8", saved.value)
    }
}
