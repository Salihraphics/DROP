package app.drop.portability

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.drop.attach.AttachmentStore
import app.drop.data.Attachment
import app.drop.data.AttachmentKind
import app.drop.data.DropDatabase
import app.drop.data.Note
import app.drop.data.NoteAlias
import app.drop.data.NoteFormat
import app.drop.data.NoteProperty
import app.drop.data.Project
import app.drop.data.ProjectItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Archives hold every note with its extras and files; imports only ever add; exports never leave empty files. */
@RunWith(RobolectricTestRunner::class)
class PortabilityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: DropDatabase
    private lateinit var store: AttachmentStore
    private lateinit var portability: Portability

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, DropDatabase::class.java).allowMainThreadQueries().build()
        store = AttachmentStore(File(context.filesDir, "portability-test"))
        portability = Portability(db, store, clock = { 1_700_000_000_000 })
    }

    @After
    fun tearDown() = db.close()

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                out[e.name] = zip.readBytes()
            }
        }
        return out
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { z -> entries.forEach { (name, text) -> z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    @Test
    fun anArchiveHoldsEveryNoteItsExtrasAndItsFiles() = runBlocking<Unit> {
        val notes = db.noteDao()
        val trip = notes.insert(Note(uuid = "trip", title = "Trip plan", body = "Ferry at **9**", createdAt = 1, updatedAt = 2, format = NoteFormat.MARKDOWN))
        val twin = notes.insert(Note(uuid = "twin", title = "Trip plan", body = "Same title", createdAt = 1, updatedAt = 2))
        notes.insert(Note(uuid = "gone", title = "In trash", body = "", createdAt = 1, updatedAt = 2, deletedAt = 3))
        db.metaDao().insertAliases(listOf(NoteAlias(trip, "Holiday", "holiday")))
        db.metaDao().insertProperties(listOf(NoteProperty(trip, "Budget", "budget", "number", "1200")))
        val pid = db.projectDao().insert(Project(name = "Summer", createdAt = 1, updatedAt = 1))
        db.projectDao().addItem(ProjectItem(pid, trip, 1))
        File(store.dir, "scan-1.jpg").writeBytes(byteArrayOf(1, 2, 3))
        db.attachmentDao().insert(Attachment(noteId = trip, kind = AttachmentKind.Image.id, fileName = "scan-1.jpg", displayName = "Ticket.jpg", mimeType = "image/jpeg", sizeBytes = 3, createdAt = 1))

        val out = ByteArrayOutputStream()
        val count = portability.writeArchive(notes.allNotes(), out, withAttachments = true, appVersion = "0.11.0-beta", includeBackup = true)
        assertEquals(2, count)
        val files = unzip(out.toByteArray())
        assertEquals(listOf("README.md", "notes/Trip plan.md", "notes/Trip plan (2).md", "attachments/Trip plan/Ticket.jpg", "drop-backup.json"), files.keys.toList())
        val md = String(files.getValue("notes/Trip plan.md"))
        assertTrue(md, md.contains("aliases: [\"Holiday\"]"))
        assertTrue(md, md.contains("projects: [\"Summer\"]"))
        assertTrue(md, md.contains("attachments: [\"attachments\\/Trip plan\\/Ticket.jpg\"]"))
        assertTrue(md, md.contains("\"Budget\": {\"type\":\"number\",\"value\":\"1200\"}"))
        assertTrue(md, md.endsWith("# Trip plan\n\nFerry at **9**\n"))
        assertEquals(listOf<Byte>(1, 2, 3), files.getValue("attachments/Trip plan/Ticket.jpg").toList())
        assertEquals(2, JSONObject(String(files.getValue("drop-backup.json"))).getJSONArray("items").length())
        val readme = String(files.getValue("README.md"))
        assertTrue(readme, readme.contains("2 notes as Markdown") && readme.contains("1 attached files") && readme.contains("drop-backup.json"))

        // A project export: its own title, no backup, and the caller's stream stays open.
        val project = ByteArrayOutputStream()
        portability.writeArchive(listOf(notes.getById(trip)!!), project, true, "v", includeBackup = false, title = "Summer")
        val p = unzip(project.toByteArray())
        assertFalse("drop-backup.json" in p)
        assertTrue(String(p.getValue("README.md")).startsWith("# Summer\n"))
    }

    @Test
    fun anExportedArchiveImportsBackIntoAnotherLibrary() = runBlocking<Unit> {
        val notes = db.noteDao()
        val a = notes.insert(Note(uuid = "a", title = "Call the plumber", body = "Ask about the boiler", createdAt = 10, updatedAt = 20, isTask = true, completedAt = 30))
        db.metaDao().insertAliases(listOf(NoteAlias(a, "Plumber", "plumber")))
        val pid = db.projectDao().insert(Project(name = "Ev taşıma", createdAt = 1, updatedAt = 1))
        db.projectDao().addItem(ProjectItem(pid, a, 1))
        val out = ByteArrayOutputStream()
        portability.writeArchive(notes.allNotes(), out, false, "v", includeBackup = true)

        val other = Room.inMemoryDatabaseBuilder(context, DropDatabase::class.java).allowMainThreadQueries().build()
        try {
            val importer = Portability(other, store, clock = { 99 })
            val files = MarkdownImport.read("export.zip", ByteArrayInputStream(out.toByteArray()))
            // README and the JSON backup aren't notes.
            assertEquals(listOf("notes/Call the plumber.md"), files.map { it.first })
            val preview = importer.preview(files)
            assertEquals(ImportCandidate.Status.New, preview.single().status)
            val added = importer.import(preview).single()
            assertEquals("a", added.uuid)
            assertEquals("Call the plumber", added.title)
            assertEquals("Ask about the boiler", added.body)
            assertEquals(10L, added.createdAt)
            assertTrue(added.isTask)
            assertEquals(20L, added.completedAt)
            assertEquals("Plumber", other.metaDao().allAliases().single().alias)
            assertEquals("Ev taşıma", other.projectDao().all().single().name)
            // The same archive again: nothing is added twice.
            assertEquals(ImportCandidate.Status.AlreadyHere, importer.preview(files).single().status)
        } finally {
            other.close()
        }
    }

    @Test
    fun importOnlyAddsAndMarksWhatLooksFamiliar() = runBlocking<Unit> {
        db.noteDao().insert(Note(uuid = "mine", title = "Groceries", body = "Bread\nMilk", createdAt = 1, updatedAt = 1))
        db.projectDao().insert(Project(name = "Summer", createdAt = 1, updatedAt = 1))
        val files = listOf(
            "a.md" to "---\nuuid: \"mine\"\n---\n# Something else\n",
            "b.md" to "# Groceries\n\nBread\nMilk",
            "c.md" to "---\ntitle: \"Fresh\"\nuuid: \"new-id\"\nprojects: [\"summer\", \"Winter\"]\naliases: [\"Fresh\", \"Neu\"]\n---\nHello",
            "d.md" to "---\ntitle: \"Fresh\"\nuuid: \"new-id\"\n---\nHello",
        )
        val preview = portability.preview(files)
        assertEquals(
            listOf(ImportCandidate.Status.AlreadyHere, ImportCandidate.Status.LooksDuplicate, ImportCandidate.Status.New, ImportCandidate.Status.LooksDuplicate),
            preview.map { it.status },
        )
        val added = portability.import(listOf(preview[2], preview[3]))
        assertEquals("new-id", added[0].uuid)
        // The second copy can't take an id that is now in use.
        assertNotEquals("new-id", added[1].uuid)
        assertEquals(1_700_000_000_000, added[0].createdAt)
        // An alias equal to the note's own title adds nothing.
        assertEquals(listOf("Neu"), db.metaDao().allAliases().map { it.alias })
        // "summer" joins the existing Summer; Winter is created.
        assertEquals(setOf("Summer", "Winter"), db.projectDao().all().map { it.name }.toSet())
        assertEquals(2, db.projectDao().allItems().size)
        assertEquals("Bread\nMilk", db.noteDao().getById(1)!!.body)
    }

    @Test
    fun archivesAreReadSafely() {
        val bytes = zip(
            "README.md" to "skip me",
            "notes/One.md" to "﻿# One\r\nWindows lines\r\n",
            "../evil.md" to "outside",
            "/abs.md" to "absolute",
            "pic.jpg" to "not text",
            "Two.TXT" to "plain",
        )
        val files = MarkdownImport.read("x.zip", ByteArrayInputStream(bytes))
        assertEquals(listOf("notes/One.md" to "# One\nWindows lines\n", "Two.TXT" to "plain"), files)
        assertEquals(listOf("note.md" to "just text"), MarkdownImport.read("note.md", ByteArrayInputStream("just text".toByteArray())))
        try {
            MarkdownImport.read("big.md", ByteArrayInputStream(ByteArray((MarkdownImport.MAX_FILE_BYTES + 1).toInt()) { 'a'.code.toByte() }))
            fail("a 4 MB text file is refused")
        } catch (e: PortabilityError.TooLarge) {
            // expected
        }
    }

    @Test
    fun aWriteThatFailsOrWritesNothingLeavesNoFileBehind() = runBlocking<Unit> {
        val uri = Uri.parse("content://test/doc/1")
        val deleted = ArrayList<Uri>()
        var stream = ByteArrayOutputStream()
        val modes = ArrayList<String>()
        val writer = DocumentWriter(
            openStream = { _, mode ->
                modes += mode
                stream = ByteArrayOutputStream()
                stream
            },
            delete = { deleted += it },
        )
        assertTrue(writer.write(uri) { it.write("hello".toByteArray()) })
        assertEquals("hello", stream.toString())
        assertTrue(deleted.isEmpty())

        assertFalse(writer.write(uri) { throw IOException("disk full") })
        assertFalse(writer.write(uri) { /* nothing */ })
        assertEquals(listOf(uri, uri), deleted)

        // Storage that doesn't understand "wt" still gets the file.
        val plain = ByteArrayOutputStream()
        val fallback = DocumentWriter(
            openStream = { _, mode -> if (mode == "wt") throw IllegalArgumentException("Unsupported mode") else plain },
            delete = { fail("nothing to delete") },
        )
        assertTrue(fallback.write(uri) { it.write(1) })
        assertEquals(1, plain.size())
        assertEquals(listOf("wt", "wt", "wt"), modes)
    }

    @OptIn(DelicateCoroutinesApi::class)
    @Test
    fun aWriteGoesOnWhenWhoeverStartedItGoesAway() = runBlocking<Unit> {
        val written = ByteArrayOutputStream()
        val writer = DocumentWriter(openStream = { _, _ -> written }, delete = { fail("kept") })
        val started = CompletableDeferred<Unit>()
        val job = GlobalScope.launch(Dispatchers.IO) {
            writer.write(Uri.parse("content://test/doc/2")) { out ->
                started.complete(Unit)
                repeat(10) {
                    Thread.sleep(10)
                    out.write(ByteArray(1000))
                }
            }
        }
        started.await()
        // The dialog closes, the screen goes away: the caller is cancelled mid-write.
        job.cancel()
        job.join()
        assertEquals(10_000, written.size())
    }
}
