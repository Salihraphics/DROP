package app.drop.portability

import androidx.room.withTransaction
import app.drop.attach.AttachmentStore
import app.drop.data.Attachment
import app.drop.data.BackupManager
import app.drop.data.DropDatabase
import app.drop.data.Note
import app.drop.data.NoteAlias
import app.drop.data.NoteProperty
import app.drop.data.Project
import app.drop.data.ProjectItem
import app.drop.links.WikiLinks
import app.drop.meta.Properties
import app.drop.meta.PropertyType
import app.drop.richtext.DropMarkdown
import app.drop.richtext.RichDoc
import app.drop.search.FoldedText
import app.drop.ui.notes.cardTitle
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

sealed class PortabilityError : Exception() {
    data object TooLarge : PortabilityError() {
        private fun readResolve(): Any = TooLarge
    }

    data object TooManyFiles : PortabilityError() {
        private fun readResolve(): Any = TooManyFiles
    }

    data object NotReadable : PortabilityError() {
        private fun readResolve(): Any = NotReadable
    }
}

/** What a Markdown export carries besides the note itself. */
data class NoteExtras(
    val aliases: List<String> = emptyList(),
    val properties: List<NoteProperty> = emptyList(),
    val projects: List<String> = emptyList(),
    val attachments: List<String> = emptyList(),
)

/** One note as Markdown (with front matter) or plain text, and safe file names. */
object NoteExport {
    private val UNSAFE = Regex("[\\\\/:*?\"<>|\\p{Cc}]")

    fun markdown(note: Note, extras: NoteExtras = NoteExtras()): String {
        val title = cardTitle(note)
        val fm = StringBuilder("---\n")
        fun line(key: String, value: Any) {
            val v = JSONObject.wrap(value)
            fm.append(key).append(": ").append(if (v is String) JSONObject.quote(v) else v.toString()).append('\n')
        }
        line("title", note.title)
        line("uuid", note.uuid)
        line("created", Instant.ofEpochMilli(note.createdAt).toString())
        line("updated", Instant.ofEpochMilli(note.updatedAt).toString())
        if (note.isTask) line("task", if (note.completedAt != null) "done" else "open")
        if (note.pinned) line("pinned", true)
        if (extras.aliases.isNotEmpty()) line("aliases", JSONArray(extras.aliases))
        if (extras.projects.isNotEmpty()) line("projects", JSONArray(extras.projects))
        if (extras.attachments.isNotEmpty()) line(AttachmentStore.DIR, JSONArray(extras.attachments))
        if (extras.properties.isNotEmpty()) {
            fm.append("properties:\n")
            extras.properties.forEach { p ->
                fm.append("  ").append(JSONObject.quote(p.name)).append(": ")
                    .append(JSONObject().put("type", p.type).put("value", p.value).toString()).append('\n')
            }
        }
        fm.append("---\n")
        val body = DropMarkdown.serialize(DropMarkdown.docOf(note.body, note.format))
        val heading = if (title.isBlank()) "" else "# " + DropMarkdown.serialize(RichDoc.plain(title.replace('\n', ' '))) + "\n\n"
        return "$fm\n$heading$body\n"
    }

    fun text(note: Note): String {
        val body = DropMarkdown.toPlainText(DropMarkdown.docOf(note.body, note.format), true)
        val title = note.title.trim()
        return (if (title.isEmpty()) body else "$title\n\n$body").trimEnd() + "\n"
    }

    /** A file name made from [title], unique (ignoring case) within [used], which it joins. */
    fun fileName(title: String, extension: String, used: MutableSet<String>, fallback: String = "Note"): String {
        val base = Regex("\\s+").replace(UNSAFE.replace(title, " "), " ").trim().trim('.').take(80).ifBlank { fallback }
        var name = "$base.$extension"
        var n = 2
        while (!used.add(name.lowercase(Locale.ROOT))) name = "$base (${n++}).$extension"
        return name
    }
}

/** A note found in an imported file, and whether DROP already has it. */
data class ImportCandidate(
    val source: String,
    val title: String,
    val body: String,
    val format: Int,
    val uuid: String?,
    val createdAt: Long?,
    val updatedAt: Long?,
    val isTask: Boolean,
    val done: Boolean,
    val pinned: Boolean,
    val aliases: List<String>,
    val properties: List<NoteProperty>,
    val projects: List<String>,
    val status: Status = Status.New,
) {
    enum class Status { New, AlreadyHere, LooksDuplicate }
}

/** Reads Markdown and text files, alone or in a ZIP, as written by DROP or by other apps. */
object MarkdownImport {
    const val MAX_ARCHIVE_BYTES = 64L * 1024 * 1024
    const val MAX_FILE_BYTES = 4L * 1024 * 1024
    const val MAX_ENTRIES = 5000
    const val MAX_NOTES = 5000
    private val TEXT_FILE = Regex(".*\\.(md|markdown|txt)$", RegexOption.IGNORE_CASE)

    /** The text files in [input]: the file itself, or each Markdown or text file in a ZIP (README.md left out). */
    fun read(name: String, input: InputStream): List<Pair<String, String>> {
        val bytes = readCapped(input, MAX_ARCHIVE_BYTES)
        val isZip = bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() && bytes[2] == 3.toByte() && bytes[3] == 4.toByte()
        if (!isZip) {
            if (bytes.size > MAX_FILE_BYTES) throw PortabilityError.TooLarge
            return listOf(name to decodeText(bytes))
        }
        val out = ArrayList<Pair<String, String>>()
        var total = 0L
        var entries = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) throw PortabilityError.TooManyFiles
                val entryName = entry.name
                if (entry.isDirectory || !isSafeName(entryName) || !TEXT_FILE.matches(entryName)) continue
                val data = readCapped(zip, MAX_FILE_BYTES)
                total += data.size
                if (total > MAX_ARCHIVE_BYTES) throw PortabilityError.TooLarge
                out += entryName to decodeText(data)
                if (out.size > MAX_NOTES) throw PortabilityError.TooManyFiles
            }
        }
        return out.filterNot { it.first.equals("README.md", ignoreCase = true) }
    }

    /** A relative path with no way out of the folder it is unpacked into. */
    fun isSafeName(name: String): Boolean =
        name.isNotEmpty() && name.length <= 512 && !name.startsWith("/") && '\\' !in name && ':' !in name &&
            name.none { Character.isISOControl(it) } && name.split('/').none { it == ".." || it == "." }

    private fun readCapped(input: InputStream, limit: Long): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(chunk)
            if (n < 0) return buffer.toByteArray()
            total += n
            if (total > limit) throw PortabilityError.TooLarge
            buffer.write(chunk, 0, n)
        }
    }

    private fun decodeText(bytes: ByteArray): String =
        String(bytes, Charsets.UTF_8).removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')

    fun parse(fileName: String, text: String): ImportCandidate {
        val fm = HashMap<String, Any>()
        val props = ArrayList<NoteProperty>()
        var rest = text
        if (text.startsWith("---\n")) {
            val end = text.indexOf("\n---\n", 4).takeIf { it >= 0 }
                ?: text.indexOf("\n---", 4).takeIf { it >= 0 && it + 4 == text.length }
            if (end != null) {
                val block = text.substring(4, end)
                rest = text.substring(minOf(text.length, end + 5)).trimStart('\n')
                var inProperties = false
                for (line in block.split('\n')) {
                    if (line.isBlank()) continue
                    if (inProperties && line.startsWith("  ")) {
                        val colon = propertyColon(line)
                        if (colon <= 0) continue
                        val name = jsonValue(line.substring(0, colon).trim()) as? String ?: line.substring(0, colon).trim()
                        val o = jsonValue(line.substring(colon + 1).trim()) as? JSONObject
                        val type = o?.optString("type")?.let { PropertyType.of(it) }
                        val clean = Properties.cleanName(name)
                        val value = type?.let { Properties.canonical(it, o.optString("value")) }
                        if (clean != null && value != null) props += NoteProperty(0, clean, Properties.key(clean), type.id, value)
                        continue
                    }
                    inProperties = false
                    val colon = line.indexOf(':')
                    if (colon <= 0) continue
                    val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                    val value = line.substring(colon + 1).trim()
                    if (key == "properties" && value.isEmpty()) {
                        inProperties = true
                        continue
                    }
                    fm[key] = jsonValue(value) ?: value
                }
            }
        }
        val fmTitle = (fm["title"] as? String)?.trim()
        val lines = rest.split('\n')
        val first = lines.indexOfFirst { it.isNotBlank() }
        var title = fmTitle
        var bodyLines = lines
        if (first >= 0 && Regex("^# +(.+)$").matches(lines[first])) {
            val heading = DropMarkdown.parse(lines[first]).text.trim()
            if (fmTitle == null || fmTitle == heading || fmTitle.isEmpty()) {
                if (title.isNullOrEmpty()) title = heading
                bodyLines = lines.drop(first + 1).dropWhile { it.isBlank() }
            }
        }
        if (title.isNullOrEmpty() && fmTitle == null) title = fileName.substringAfterLast('/').substringBeforeLast('.').trim()
        val markdown = bodyLines.joinToString("\n").trimEnd()
        val (body, format) = if (fileName.endsWith(".txt", ignoreCase = true)) markdown to 0 else DropMarkdown.store(DropMarkdown.parse(markdown, true))
        val task = fm["task"] as? String
        fun strings(key: String): List<String> {
            val a = fm[key] as? JSONArray ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.opt(it) as? String }
        }
        fun time(key: String): Long? = (fm[key] as? String)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
        return ImportCandidate(
            source = fileName,
            title = (title ?: "").take(10_000),
            body = body,
            format = format,
            uuid = (fm["uuid"] as? String)?.takeIf { it.isNotBlank() && it.length <= 64 },
            createdAt = time("created"),
            updatedAt = time("updated"),
            isTask = task == "open" || task == "done",
            done = task == "done",
            pinned = fm["pinned"] == true,
            aliases = strings("aliases").map { WikiLinks.cleanLabel(it) }.filter { it.isNotEmpty() }.take(20),
            properties = props.distinctBy { it.key }.take(Properties.MAX_PER_NOTE),
            projects = strings("projects").map { it.trim().take(200) }.filter { it.isNotEmpty() }.take(50),
        )
    }

    /** The colon after a property name, which may be quoted and contain colons itself. */
    private fun propertyColon(line: String): Int {
        val t = line.trimStart()
        val offset = line.length - t.length
        if (!t.startsWith("\"")) return line.indexOf(':')
        var i = 1
        while (i < t.length) {
            when (t[i]) {
                '"' -> return t.indexOf(':', i).let { if (it < 0) -1 else it + offset }
                '\\' -> i++
            }
            i++
        }
        return -1
    }

    private fun jsonValue(text: String): Any? = try {
        JSONTokener(text).nextValue().takeIf { it != JSONObject.NULL }
    } catch (e: JSONException) {
        null
    }
}

/** Export to Markdown archives and import from Markdown files, without ever replacing what is there. */
class Portability(
    private val database: DropDatabase,
    private val store: AttachmentStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Aliases, properties, projects and attachment paths of [notes], by note id. */
    suspend fun extras(notes: List<Note>, attachmentPaths: Map<Long, List<String>> = emptyMap()): Map<Long, NoteExtras> {
        val ids = notes.mapTo(HashSet()) { it.id }
        val meta = database.metaDao()
        val aliases = meta.allAliases().filter { it.noteId in ids }.groupBy { it.noteId }
        val props = meta.allProperties().filter { it.noteId in ids }.groupBy { it.noteId }
        val projects = database.projectDao().all().associateBy { it.id }
        val membership = database.projectDao().allItems().filter { it.noteId in ids }.groupBy { it.noteId }
        return notes.associate { n ->
            n.id to NoteExtras(
                aliases = aliases[n.id].orEmpty().map { it.alias },
                properties = props[n.id].orEmpty(),
                projects = membership[n.id].orEmpty().mapNotNull { projects[it.projectId]?.name },
                attachments = attachmentPaths[n.id].orEmpty(),
            )
        }
    }

    suspend fun noteMarkdown(note: Note): String = NoteExport.markdown(note, extras(listOf(note)).getValue(note.id))

    /**
     * Writes [notes] (Trash left out) as a ZIP: a README, one Markdown file per note, their attachments
     * when [withAttachments], and a full backup when [includeBackup]. [output] is left open.
     * Returns how many notes were written.
     */
    suspend fun writeArchive(
        notes: List<Note>,
        output: OutputStream,
        withAttachments: Boolean,
        appVersion: String,
        includeBackup: Boolean,
        title: String? = null,
    ): Int {
        val active = notes.filter { it.deletedAt == null }
        val ids = active.map { it.id }
        val attachments: List<Attachment> =
            if (withAttachments) ids.chunked(500).flatMap { database.attachmentDao().forNotes(it) }.filter { it.noteId in ids.toSet() } else emptyList()
        val usedNotes = HashSet<String>()
        val names = active.associate { it.id to NoteExport.fileName(cardTitle(it), "md", usedNotes) }
        val paths = HashMap<Long, List<String>>()
        val files = ArrayList<Pair<String, Attachment>>()
        attachments.groupBy { it.noteId }.forEach { (noteId, list) ->
            val folder = names.getValue(noteId).removeSuffix(".md")
            val used = HashSet<String>()
            paths[noteId] = list.map { a ->
                val ext = a.fileName.substringAfterLast('.', "bin")
                val path = "attachments/$folder/" + NoteExport.fileName(a.displayName.substringBeforeLast('.'), ext, used, "file")
                files += path to a
                path
            }
        }
        val extras = extras(active, paths)
        val backup = if (includeBackup) {
            ByteArrayOutputStream().also { BackupManager(database).export(it, clock(), appVersion) }.toByteArray()
        } else {
            null
        }
        val zip = ZipOutputStream(NonClosing(output))
        fun put(name: String, write: (OutputStream) -> Unit) {
            zip.putNextEntry(ZipEntry(name))
            write(zip)
            zip.closeEntry()
        }
        put("README.md") { it.write(readme(active.size, files.size, appVersion, backup != null, title).toByteArray(Charsets.UTF_8)) }
        active.forEach { n -> put("notes/" + names.getValue(n.id)) { it.write(NoteExport.markdown(n, extras.getValue(n.id)).toByteArray(Charsets.UTF_8)) } }
        files.forEach { (path, a) ->
            val file = store.file(a.fileName)
            if (file.isFile) put(path) { out -> file.inputStream().use { it.copyTo(out) } }
        }
        backup?.let { b -> put("drop-backup.json") { it.write(b) } }
        zip.finish()
        zip.flush()
        return active.size
    }

    private fun readme(notes: Int, files: Int, version: String, backup: Boolean, title: String?): String = buildString {
        append("# ").append(title ?: "DROP export").append("\n\n")
        append("Exported from DROP ").append(version).append(" on ").append(Instant.ofEpochMilli(clock())).append(".\n\n")
        append("- `notes/`: ").append(notes).append(" notes as Markdown. Each starts with a front matter block (title, dates, task state, aliases, properties, projects).\n")
        if (files > 0) append("- `attachments/`: ").append(files).append(" attached files, listed in each note's front matter.\n")
        if (backup) {
            append("- `drop-backup.json`: a full DROP backup (format 3). Import it in DROP under Settings → Backup to restore projects, links, canvases, daily log, templates and collections exactly.\n")
        }
        append("\nNot included: Vault notes, note history, and items in Trash.\n")
        append("Markdown can't hold canvas layouts, daily log entries or which [[link]] was chosen when several notes share a title; the backup file can.\n")
    }

    /** What importing [files] would add: notes DROP has (same id) or seem to have (same words) are marked. */
    suspend fun preview(files: List<Pair<String, String>>): List<ImportCandidate> {
        val notes = database.noteDao().allNotes()
        val uuids = notes.mapTo(HashSet()) { it.uuid }
        val keys = notes.filter { it.deletedAt == null }.mapTo(HashSet()) { key(it.title, DropMarkdown.plainOf(it.body, it.format)) }
        val seen = HashSet<String>()
        return files.map { (name, text) -> MarkdownImport.parse(name, text) }.map { c ->
            val k = key(c.title, DropMarkdown.plainOf(c.body, c.format))
            val status = when {
                c.uuid != null && c.uuid in uuids -> ImportCandidate.Status.AlreadyHere
                k in keys || !seen.add(k) -> ImportCandidate.Status.LooksDuplicate
                else -> ImportCandidate.Status.New
            }
            c.copy(status = status)
        }
    }

    private fun key(title: String, text: String): String = Regex("\\s+").replace(FoldedText.fold(title.trim() + "\n" + text.trim()), " ")

    /** Adds [chosen] as new notes, with their aliases, properties and projects. Nothing existing changes. */
    suspend fun import(chosen: List<ImportCandidate>): List<Note> = database.withTransaction {
        val dao = database.noteDao()
        val known = dao.allUuids().toHashSet()
        val now = clock()
        val projectDao = database.projectDao()
        val projects = projectDao.all().associateByTo(HashMap()) { it.name.lowercase(Locale.ROOT) }
        val added = ArrayList<Note>()
        for (c in chosen) {
            // A file's own id is kept when it is new to this library.
            val uuid = c.uuid?.takeIf { c.status == ImportCandidate.Status.New && known.add(it) }
                ?: UUID.randomUUID().toString().also { known.add(it) }
            val updatedAt = c.updatedAt ?: now
            val note = Note(
                uuid = uuid,
                title = c.title,
                body = c.body,
                createdAt = c.createdAt ?: now,
                updatedAt = updatedAt,
                pinned = c.pinned,
                isTask = c.isTask,
                completedAt = if (c.isTask && c.done) updatedAt else null,
                format = c.format,
            ).withDerivedFields()
            val id = dao.insert(note)
            val ownKey = WikiLinks.key(cardTitle(note))
            database.metaDao().insertAliases(c.aliases.filter { WikiLinks.key(it) != ownKey }.map { NoteAlias(id, it, WikiLinks.key(it)) })
            database.metaDao().insertProperties(c.properties.map { it.copy(noteId = id) })
            for (name in c.projects) {
                val project = projects.getOrPut(name.lowercase(Locale.ROOT)) {
                    val pid = projectDao.insert(Project(name = name, createdAt = now, updatedAt = now))
                    projectDao.all().first { it.id == pid }
                }
                projectDao.addItem(ProjectItem(project.id, id, now))
            }
            added += note.copy(id = id)
        }
        added
    }

    /** Lets a ZIP finish without closing the stream it writes to. */
    private class NonClosing(out: OutputStream) : FilterOutputStream(out) {
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)

        override fun close() = flush()
    }
}
