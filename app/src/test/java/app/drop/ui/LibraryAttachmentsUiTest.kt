package app.drop.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Attachment
import app.drop.data.AttachmentKind
import app.drop.data.Note
import app.drop.data.OcrStatus
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Library cards show a note's attachments, and a match in scanned text opens that scan, as in 0.10.0. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class LibraryAttachmentsUiTest {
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
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun attachment(noteId: Long, kind: AttachmentKind, durationMs: Long? = null, pageCount: Int? = null, ocrText: String? = null) =
        Attachment(
            noteId = noteId, kind = kind.id, fileName = "f-${System.nanoTime()}", displayName = "file", mimeType = "application/octet-stream",
            sizeBytes = 1, createdAt = 1, durationMs = durationMs, pageCount = pageCount,
            ocrStatus = if (ocrText != null) OcrStatus.Done.id else OcrStatus.None.id, ocrText = ocrText, ocrUpdatedAt = if (ocrText != null) 2 else null,
        )

    private fun openLibrary() {
        waitForTag("nav-library")
        rule.onNodeWithTag("nav-library").performClick()
        settle()
    }

    @Test
    fun cardsListUpToThreeAttachments() {
        settle()
        runBlocking {
            val dao = app.database.attachmentDao()
            val id = app.database.noteDao().insert(Note(title = "Meeting", body = "", createdAt = 1, updatedAt = 1))
            dao.insert(attachment(id, AttachmentKind.Audio, durationMs = 83_000))
            dao.insert(attachment(id, AttachmentKind.Pdf, pageCount = 4))
            dao.insert(attachment(id, AttachmentKind.Image))
            dao.insert(attachment(id, AttachmentKind.Image))
            app.database.noteDao().insert(Note(title = "Plain", body = "", createdAt = 2, updatedAt = 2))
        }
        openLibrary()
        waitForTag("card-attachments")
        rule.onAllNodesWithTag("card-attachments", useUnmergedTree = true).assertCountEquals(1)
        rule.onNodeWithText("1:23", useUnmergedTree = true).assertExists()
        rule.onNodeWithText(rule.activity.resources.getQuantityString(R.plurals.paper_pages, 4, 4), useUnmergedTree = true).assertExists()
        rule.onAllNodesWithText(rule.activity.getString(R.string.attachment_kind_image), useUnmergedTree = true).assertCountEquals(1)
        rule.onNodeWithText("+1", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aMatchInScannedTextOpensTheScan() {
        settle()
        val scan = runBlocking {
            val id = app.database.noteDao().insert(Note(title = "Receipt", body = "Paid in cash.", createdAt = 1, updatedAt = 1))
            app.database.attachmentDao().insert(attachment(id, AttachmentKind.Image, ocrText = "MARKET\nTOTAL 572.79"))
        }
        openLibrary()
        rule.onNodeWithTag("search").performClick()
        settle()
        rule.onNodeWithTag("search-field").performTextInput("572.79")
        settle()
        waitForTag("ocr-hit")
        rule.onAllNodesWithTag("card-attachments", useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithText("Receipt").performClick()
        settle()
        waitForTag("attachment")
        rule.onAllNodesWithTag("editor").assertCountEquals(0)
        check(scan > 0)
    }
}
