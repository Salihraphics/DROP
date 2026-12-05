package app.drop.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import app.drop.DropApplication
import app.drop.MainActivity
import app.drop.R
import app.drop.data.Attachment
import app.drop.data.AttachmentKind
import app.drop.data.CanvasCard
import app.drop.data.CanvasEdge
import app.drop.data.CardColor
import app.drop.data.CardShape
import app.drop.data.IdeaCanvas
import app.drop.data.Note
import app.drop.data.NoteFormat
import app.drop.data.OcrStatus
import app.drop.data.Reminder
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
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * The real screens used for the Play Store screenshots, in the dark theme with example notes.
 * Runs only with -Dscreenshots=<folder>; each language writes into its own subfolder.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class StoreScreenshots(private val tr: Boolean) {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val root = System.getProperty("screenshots")?.let(::File)
    private val out by lazy { File(root, if (tr) "tr" else "en").apply { mkdirs() } }
    private val app get() = rule.activity.application as DropApplication

    private fun t(en: String, trText: String) = if (tr) trText else en
    private fun s(id: Int) = rule.activity.getString(id)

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
        view.draw(Canvas(bitmap))
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitForTag(tag: String, timeout: Long = 20_000) = rule.waitUntil(timeout) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForText(text: String) = rule.waitUntil(20_000) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    /** Clicks, retrying while a screen transition is still running. */
    private fun SemanticsNodeInteraction.tap() {
        rule.waitUntil(15_000) {
            shadowOf(Looper.getMainLooper()).idle()
            runCatching { performSemanticsAction(SemanticsActions.OnClick) }.isSuccess
        }
        settle()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private val h = 3_600_000L
    private val now = System.currentTimeMillis()

    private fun note(title: String, body: String, ago: Long, task: Boolean = false, done: Boolean = false, pinned: Boolean = false, markdown: Boolean = false) =
        runBlocking {
            app.database.noteDao().insert(
                Note(
                    title = title, body = body, createdAt = now - ago - h, updatedAt = now - ago, isTask = task,
                    completedAt = if (done) now - ago else null, pinned = pinned, format = if (markdown) NoteFormat.MARKDOWN else NoteFormat.PLAIN,
                ).withDerivedFields(),
            )
        }

    private fun at(hoursFromNow: Long) = LocalDateTime.now().plusHours(hoursFromNow).truncatedTo(ChronoUnit.HOURS).withMinute(0).toString()

    private class Seeded(val trip: Long, val receipt: Long, val receiptScan: Long, val canvas: Long)

    private fun seed(): Seeded {
        val trip = note(
            t("Weekend in İzmir", "İzmir'de hafta sonu"),
            t(
                "## Plan\n- [x] Book the ferry to **Bozcaada**\n- [ ] Pack the camera and two lenses\n- [ ] Ask Elif about the vineyard\n\n## Places\n- Kemeraltı market in the morning\n- Sunset at *Kordon*\n\nSee [[Reading list]] for the train.",
                "## Plan\n- [x] **Bozcaada** feribotunu ayırt\n- [ ] Kamerayı ve iki lensi hazırla\n- [ ] Bağ evini Elif'e sor\n\n## Gezilecekler\n- Sabah Kemeraltı çarşısı\n- *Kordon*'da gün batımı\n\nTren için [[Okuma listesi]] notuna bak.",
            ),
            ago = 2 * h, pinned = true, markdown = true,
        )
        note(t("Reading list", "Okuma listesi"), t("The Design of Everyday Things\nhttps://example.com/longread", "Gündelik Şeylerin Tasarımı\nhttps://example.com/uzun-okuma"), ago = 5 * h)
        note(t("Call the plumber", "Tesisatçıyı ara"), "", ago = 4 * h, task = true)
        note(t("Renew passport", "Pasaportu yenile"), t("Photos are in the drawer", "Fotoğraflar çekmecede"), ago = 8 * h, task = true)
        note(t("Send the invoice", "Faturayı gönder"), "", ago = 1 * h, task = true, done = true)
        note(t("Meeting notes", "Toplantı notları"), t("Launch moved to April. Sarah drafts the onboarding email.", "Lansman nisana kaydı. Selin karşılama e-postasını yazacak."), ago = 26 * h)
        note("", t("Idea: one random old note on the lock screen every morning.", "Fikir: her sabah kilit ekranında rastgele eski bir not."), ago = 60 * h)

        val due = note(t("Water the olive tree", "Zeytin ağacını sula"), "", ago = 30 * h, task = true)
        val receipt = note(t("Market receipt", "Market fişi"), t("Groceries for the week.", "Haftalık alışveriş."), ago = 20 * h)
        val idea1 = note(t("New app idea", "Yeni uygulama fikri"), t("Notes that come back when you need them", "İhtiyaç duyduğunda geri gelen notlar"), ago = 100 * h)
        val idea2 = note(t("Who is it for?", "Kimin için?"), t("Students, writers, busy parents", "Öğrenciler, yazarlar, yoğun ebeveynler"), ago = 99 * h)
        val idea3 = note(t("First version", "İlk sürüm"), t("Capture, search, resurface", "Yakala, ara, geri getir"), ago = 98 * h)
        val idea4 = note(t("Private by default", "Varsayılan olarak gizli"), t("Everything stays on the phone", "Her şey telefonda kalır"), ago = 97 * h)
        val idea5 = note(t("Launch in spring", "Baharda yayında"), "", ago = 96 * h, task = true)
        val old1 = note(t("Gift ideas for Mom", "Annem için hediye fikirleri"), t("The blue ceramic teapot from the market", "Pazardaki mavi seramik demlik"), ago = 900 * h)
        val old2 = note(t("Book club: next pick", "Kitap kulübü: sıradaki"), t("Something short for December", "Aralık için kısa bir şey"), ago = 400 * h)

        runBlocking {
            val reminders = app.database.reminderDao()
            reminders.put(Reminder(due, LocalDateTime.now().minusHours(2).truncatedTo(ChronoUnit.MINUTES).toString(), now - 30 * h, firedAt = now - 2 * h))
            reminders.put(Reminder(old1, LocalDateTime.now().minusHours(1).truncatedTo(ChronoUnit.MINUTES).toString(), now - 900 * h, firedAt = now - h))
            reminders.put(Reminder(old2, at(26), now - 400 * h))
            reminders.put(Reminder(idea5, at(70), now - 96 * h))
        }

        val receiptScan = runBlocking {
            val name = "receipt.png"
            val file = app.attachments.store.file(name)
            file.parentFile?.mkdirs()
            receiptImage(file)
            app.database.attachmentDao().insert(
                Attachment(
                    noteId = receipt, kind = AttachmentKind.Image.id, fileName = name, displayName = t("Receipt.png", "Fiş.png"), mimeType = "image/png",
                    sizeBytes = file.length(), createdAt = now - 20 * h, ocrStatus = OcrStatus.Done.id, ocrText = receiptLines().joinToString("\n"), ocrUpdatedAt = now - 20 * h,
                ),
            )
        }

        val canvas = runBlocking {
            val dao = app.database.canvasDao()
            val id = dao.insert(IdeaCanvas(name = t("App launch", "Uygulama lansmanı"), createdAt = now, updatedAt = now))
            val cards = dao.insertCards(
                listOf(
                    CanvasCard(canvasId = id, noteId = idea1, x = 60f, y = 40f, shape = CardShape.Card.id, color = CardColor.Lime.id),
                    CanvasCard(canvasId = id, noteId = idea2, x = 10f, y = 260f, shape = CardShape.Sticky.id, color = CardColor.Amber.id),
                    CanvasCard(canvasId = id, noteId = idea3, x = 200f, y = 300f, shape = CardShape.Card.id, color = CardColor.Blue.id),
                    CanvasCard(canvasId = id, noteId = idea4, x = 40f, y = 500f, shape = CardShape.Pill.id, color = CardColor.Rose.id),
                    CanvasCard(canvasId = id, noteId = idea5, x = 190f, y = 600f, shape = CardShape.Frame.id, color = CardColor.Default.id),
                ),
            )
            dao.insertEdges(listOf(CanvasEdge(cards[0], cards[1]), CanvasEdge(cards[0], cards[2]), CanvasEdge(cards[2], cards[3]), CanvasEdge(cards[2], cards[4])))
            id
        }
        return Seeded(trip, receipt, receiptScan, canvas)
    }

    private fun receiptLines() = if (tr) {
        listOf("ÇARŞI MARKET", "Alsancak / İZMİR", "", "Ekmek            15,00", "Zeytinyağı 1L   389,90", "Domates 2kg      64,50", "Beyaz peynir    142,00", "Çay 500g         96,00", "", "TOPLAM          707,40")
    } else {
        listOf("CORNER MARKET", "Alsancak / IZMIR", "", "Bread             1.20", "Olive oil 1L     12.90", "Tomatoes 2kg      3.40", "White cheese      6.80", "Tea 500g          4.10", "", "TOTAL            28.40")
    }

    /** A photographed receipt: off-white paper with monospaced lines, slightly rotated on a dark table. */
    private fun receiptImage(file: File) {
        val w = 900
        val hgt = 1200
        val bitmap = Bitmap.createBitmap(w, hgt, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.drawColor(Color.rgb(38, 40, 36))
        c.save()
        c.rotate(-3f, w / 2f, hgt / 2f)
        val paper = Paint().apply { color = Color.rgb(246, 243, 234) }
        c.drawRect(150f, 80f, 750f, 1120f, paper)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(40, 40, 40)
            typeface = Typeface.MONOSPACE
            textSize = 30f
        }
        var y = 170f
        receiptLines().forEachIndexed { i, line ->
            text.isFakeBoldText = i == 0 || line.startsWith("TOPLAM") || line.startsWith("TOTAL")
            c.drawText(line, 190f, y, text)
            y += 62f
        }
        val dash = Paint().apply { color = Color.rgb(170, 170, 160); strokeWidth = 3f }
        c.drawLine(190f, 230f + 62f * 8, 710f, 230f + 62f * 8, dash)
        c.restore()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun capture() {
        assumeTrue("set -Dscreenshots to run", root != null)
        app.settings.setThemeMode(ThemeMode.Dark)
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        settle()
        val seeded = seed()
        settle()

        // 1. Home: capture buttons, tasks with times, what comes back next.
        waitForTag("dashboard-list")
        shot("1-home")

        // 2. The editor: headings, checklist, formatting and a link to another note.
        rule.onNodeWithTag("nav-library").tap()
        settle()
        rule.onNodeWithText(t("Weekend in İzmir", "İzmir'de hafta sonu")).tap()
        waitForTag("editor")
        shot("2-editor")
        back()

        // 3. Idea Canvas.
        rule.onNodeWithTag("nav-library").tap()
        settle()
        rule.onNodeWithTag("spaces").tap()
        settle()
        rule.onNodeWithTag("space-Canvas").tap()
        waitForTag("canvas-${seeded.canvas}")
        rule.onNodeWithTag("canvas-${seeded.canvas}").tap()
        waitForTag("canvas")
        shot("3-canvas")
        back()
        back()

        // 4. A scanned receipt and the text read from it, on the phone.
        rule.onNodeWithTag("nav-library").tap()
        settle()
        rule.onNodeWithText(t("Market receipt", "Market fişi")).tap()
        waitForTag("attachment-${seeded.receiptScan}")
        rule.onNodeWithTag("attachment-${seeded.receiptScan}").performScrollTo().tap()
        waitForTag("attachment")
        shot("4-scan")
        back()
        back()

        // 5. Resurface: notes that came back, and what comes back next.
        rule.onNodeWithTag("nav-home").tap()
        settle()
        rule.onNodeWithContentDescription(s(R.string.home_settings)).tap()
        settle()
        rule.onNodeWithTag("open-resurface").performScrollTo().tap()
        waitForTag("resurface-list")
        shot("5-resurface")
        back()

        // 6. The Vault: private notes, encrypted on the phone.
        rule.onNodeWithTag("open-vault").performScrollTo().tap()
        waitForTag("vault-setup", 30_000)
        val pass = "correct horse battery staple"
        rule.onNodeWithTag("vault-passphrase").performTextReplacement(pass)
        rule.onNodeWithTag("vault-confirm").performTextReplacement(pass)
        settle()
        rule.onNodeWithTag("vault-acknowledge").performScrollTo().tap()
        rule.onNodeWithTag("vault-create").performScrollTo().tap()
        waitForTag("vault-list", 60_000)
        settle()
        listOf(
            t("Bank details", "Banka bilgileri") to t("IBAN and card PINs for the family account", "Aile hesabının IBAN ve kart şifreleri"),
            t("Health notes", "Sağlık notları") to t("Allergy list and the doctor's advice", "Alerji listesi ve doktorun önerileri"),
            t("Journal, 3 December", "Günlük, 3 Aralık") to t("Some days you just write it down.", "Bazı günler sadece yazmak gerekir."),
        ).forEach { (title, body) ->
            rule.onNodeWithTag("vault-new").tap()
            settle()
            waitForTag("vault-note-body")
            rule.onNodeWithTag("vault-note-title").performTextReplacement(title)
            rule.onNodeWithTag("vault-note-body").performTextReplacement(body)
            settle()
            rule.onNodeWithTag("vault-done").tap()
            waitForTag("vault-list")
            waitForText(title)
        }
        shot("6-vault")
    }
}

@Config(qualifiers = "en-w411dp-h891dp-xxhdpi")
class StoreScreenshotsEn : StoreScreenshots(tr = false)

@Config(qualifiers = "tr-w411dp-h891dp-xxhdpi")
class StoreScreenshotsTr : StoreScreenshots(tr = true)
