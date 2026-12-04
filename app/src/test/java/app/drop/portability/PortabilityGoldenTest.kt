package app.drop.portability

import app.drop.data.Note
import app.drop.data.NoteProperty
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Markdown export, text export, file names and Markdown import, against 991 cases recorded from
 * 0.10.0's own NoteExport and MarkdownImport.
 */
@RunWith(RobolectricTestRunner::class)
class PortabilityGoldenTest {
    private val cases: List<JSONObject> by lazy {
        javaClass.classLoader!!.getResource("port-golden-0.10.0.jsonl")!!.readText().lines().filter { it.isNotBlank() }.map { JSONObject(it) }
    }

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    private fun props(a: JSONArray, noteId: Long) = (0 until a.length()).map {
        val p = a.getJSONObject(it)
        NoteProperty(noteId, p.getString("name"), p.getString("key"), p.getString("type"), p.getString("value"))
    }

    private fun JSONObject.longOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)

    private fun candidate(c: ImportCandidate) = JSONObject()
        .put("source", c.source).put("title", c.title).put("body", c.body).put("format", c.format)
        .put("uuid", c.uuid ?: JSONObject.NULL).put("createdAt", c.createdAt ?: JSONObject.NULL).put("updatedAt", c.updatedAt ?: JSONObject.NULL)
        .put("isTask", c.isTask).put("done", c.done).put("pinned", c.pinned)
        .put("aliases", JSONArray(c.aliases))
        .put("properties", JSONArray(c.properties.map { JSONObject().put("name", it.name).put("key", it.key).put("type", it.type).put("value", it.value) }))
        .put("projects", JSONArray(c.projects))

    private fun same(expected: JSONObject, actual: JSONObject, what: String) = assertEquals(what, expected.toString(), actual.toString())

    @Test
    fun exportsMatch0100() {
        val exports = cases.filter { it.getString("kind") == "export" }
        assertEquals(400, exports.size)
        for (case in exports) {
            val n = case.getJSONObject("note")
            val note = Note(
                id = n.getLong("id"),
                uuid = n.getString("uuid"),
                title = n.getString("title"),
                body = n.getString("body"),
                createdAt = n.getLong("createdAt"),
                updatedAt = n.getLong("updatedAt"),
                pinned = n.getBoolean("pinned"),
                isTask = n.getBoolean("isTask"),
                completedAt = n.longOrNull("completedAt"),
                format = n.getInt("format"),
            )
            val extras = NoteExtras(
                aliases = case.getJSONArray("aliases").strings(),
                properties = props(case.getJSONArray("properties"), note.id),
                projects = case.getJSONArray("projects").strings(),
                attachments = case.getJSONArray("attachments").strings(),
            )
            val md = NoteExport.markdown(note, extras)
            assertEquals("markdown of $n", case.getString("markdown"), md)
            assertEquals("text of $n", case.getString("text"), NoteExport.text(note))
            same(case.getJSONObject("parsed"), candidate(MarkdownImport.parse(case.getString("file"), md)), "round trip of $n")
        }
    }

    @Test
    fun fileNamesMatch0100() {
        var used = HashSet<String>()
        val names = cases.filter { it.getString("kind") == "fileName" }
        assertTrue(names.size >= 100)
        for (case in names) {
            if (case.getBoolean("reset")) used = HashSet()
            assertEquals(case.toString(), case.getString("result"), NoteExport.fileName(case.getString("title"), case.getString("ext"), used, case.getString("fallback")))
        }
    }

    @Test
    fun markdownFromOtherAppsParsesAs0100Did() {
        val parses = cases.filter { it.getString("kind") == "parse" }
        assertTrue(parses.size >= 400)
        for (case in parses) {
            same(case.getJSONObject("result"), candidate(MarkdownImport.parse(case.getString("file"), case.getString("text"))), case.getString("text"))
        }
    }

    @Test
    fun unsafeArchivePathsAreRefusedAs0100Did() {
        for (case in cases.filter { it.getString("kind") == "safe" }) {
            assertEquals(case.getString("name"), case.getBoolean("result"), MarkdownImport.isSafeName(case.getString("name")))
        }
    }
}
