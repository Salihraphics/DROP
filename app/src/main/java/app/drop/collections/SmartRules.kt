package app.drop.collections

import app.drop.data.DropDatabase
import app.drop.data.MemberRow
import app.drop.data.Note
import app.drop.data.NoteAlias
import app.drop.data.NoteLink
import app.drop.data.NoteProperty
import app.drop.data.SmartCollection
import app.drop.meta.Properties
import app.drop.meta.PropertyType
import app.drop.richtext.DropMarkdown
import app.drop.search.FoldedText
import app.drop.search.SearchQuery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What a rule looks at. Stored by [id]. */
enum class RuleField(val id: String) {
    Text("text"),
    Title("title"),
    Kind("kind"),
    TaskState("task"),
    Pinned("pinned"),
    Project("project"),
    Created("created"),
    Updated("updated"),
    Attachment("attachment"),
    Reminder("reminder"),
    Links("links"),
    Property("property");

    companion object {
        fun of(id: String): RuleField? = entries.firstOrNull { it.id == id }
    }
}

/** How a rule compares. Stored by [id]. */
enum class RuleOp(val id: String) {
    Contains("contains"),
    NotContains("not_contains"),
    IsEmpty("empty"),
    Is("is"),
    InProject("in"),
    NotInProject("not_in"),
    NoProject("none"),
    AnyProject("any"),
    WithinDays("within_days"),
    OlderThanDays("older_than_days"),
    Exists("exists"),
    Missing("missing"),
    Equals("eq"),
    NotEquals("neq"),
    GreaterThan("gt"),
    LessThan("lt"),
    IsTrue("is_true"),
    IsFalse("is_false");

    companion object {
        fun of(id: String): RuleOp? = entries.firstOrNull { it.id == id }
    }
}

/** One condition. [value] is a project's uuid for project rules; [property] names the property for property rules. */
data class Rule(val field: RuleField, val op: RuleOp, val value: String = "", val property: String = "")

/** A collection's rules: all of them must match, or any one. Stored as JSON, version [VERSION]. */
data class RuleSet(val matchAll: Boolean = true, val rules: List<Rule> = emptyList()) {
    fun encode(): String {
        val arr = JSONArray()
        rules.forEach { r ->
            val o = JSONObject().put("field", r.field.id).put("op", r.op.id).put("value", r.value)
            if (r.property.isNotEmpty()) o.put("property", r.property)
            arr.put(o)
        }
        return JSONObject().put("v", VERSION).put("match", if (matchAll) "all" else "any").put("rules", arr).toString()
    }

    companion object {
        const val VERSION = 1
        const val MAX_RULES = 20
        const val MAX_VALUE = 200

        /** The rules in [json], or null when it isn't a rule set this version understands. Unknown rules are dropped. */
        fun decode(json: String): RuleSet? = try {
            val o = JSONObject(json)
            if (o.optInt("v", -1) != VERSION) {
                null
            } else {
                val arr = o.optJSONArray("rules") ?: JSONArray()
                val rules = (0 until minOf(arr.length(), MAX_RULES)).mapNotNull { i ->
                    val r = arr.optJSONObject(i) ?: return@mapNotNull null
                    val field = RuleField.of(r.optString("field")) ?: return@mapNotNull null
                    val op = RuleOp.of(r.optString("op"))?.takeIf { it in SmartRules.opsFor(field) } ?: return@mapNotNull null
                    Rule(field, op, r.optString("value").take(MAX_VALUE), r.optString("property").take(Properties.MAX_NAME))
                }
                RuleSet(o.optString("match") != "any", rules)
            }
        } catch (e: JSONException) {
            null
        }
    }
}

/** Everything the rules look at, for the notes outside Trash. */
class LibraryFacts(
    val notes: List<Note>,
    /** Project uuids per note. */
    val projects: Map<Long, Set<String>> = emptyMap(),
    val withAttachments: Set<Long> = emptySet(),
    val withReminders: Set<Long> = emptySet(),
    /** Notes that link to, or are linked from, another note outside Trash. */
    val linked: Set<Long> = emptySet(),
    /** Each note's aliases, joined, for text rules. */
    val aliases: Map<Long, String> = emptyMap(),
    /** Each note's properties by key. */
    val properties: Map<Long, Map<String, NoteProperty>> = emptyMap(),
) {
    private val folded = HashMap<Long, Triple<FoldedText, FoldedText, FoldedText>>()

    internal fun foldedOf(n: Note): Triple<FoldedText, FoldedText, FoldedText> = folded.getOrPut(n.id) {
        Triple(FoldedText(n.title), FoldedText(DropMarkdown.plainOf(n.body, n.format)), FoldedText(aliases[n.id].orEmpty()))
    }
}

/** The rules of Smart Collections, as in 0.10.0. */
object SmartRules {
    private const val DAY = 86_400_000L

    fun opsFor(field: RuleField): List<RuleOp> = when (field) {
        RuleField.Text -> listOf(RuleOp.Contains, RuleOp.NotContains)
        RuleField.Title -> listOf(RuleOp.Contains, RuleOp.NotContains, RuleOp.IsEmpty)
        RuleField.Kind, RuleField.TaskState, RuleField.Pinned, RuleField.Attachment, RuleField.Reminder, RuleField.Links -> listOf(RuleOp.Is)
        RuleField.Project -> listOf(RuleOp.InProject, RuleOp.NotInProject, RuleOp.AnyProject, RuleOp.NoProject)
        RuleField.Created, RuleField.Updated -> listOf(RuleOp.WithinDays, RuleOp.OlderThanDays)
        RuleField.Property -> listOf(
            RuleOp.Exists, RuleOp.Missing, RuleOp.Equals, RuleOp.NotEquals, RuleOp.Contains,
            RuleOp.GreaterThan, RuleOp.LessThan, RuleOp.IsTrue, RuleOp.IsFalse,
        )
    }

    /** The values an [RuleOp.Is] rule can take. */
    fun choicesFor(field: RuleField): List<String> = when (field) {
        RuleField.Kind -> listOf("note", "task", "link")
        RuleField.TaskState -> listOf("open", "done")
        RuleField.Pinned, RuleField.Attachment, RuleField.Reminder, RuleField.Links -> listOf("true", "false")
        else -> emptyList()
    }

    /** Whether [rule] has what it needs; incomplete rules are ignored, never treated as matching nothing. */
    fun isComplete(rule: Rule): Boolean {
        if (rule.field == RuleField.Property && Properties.cleanName(rule.property) == null) return false
        return when (rule.op) {
            RuleOp.Contains, RuleOp.NotContains, RuleOp.Equals, RuleOp.NotEquals,
            RuleOp.InProject, RuleOp.NotInProject, RuleOp.GreaterThan, RuleOp.LessThan,
            -> rule.value.isNotBlank()
            RuleOp.WithinDays, RuleOp.OlderThanDays -> rule.value.toIntOrNull()?.let { it in 0..36500 } == true
            RuleOp.Is -> rule.value in choicesFor(rule.field)
            else -> true
        }
    }

    /** The notes matching [rules], most recently edited first. No complete rule: no notes. */
    fun evaluate(rules: RuleSet, facts: LibraryFacts, now: Long): List<Note> {
        val active = rules.rules.filter(::isComplete)
        if (active.isEmpty()) return emptyList()
        return facts.notes
            .filter { n -> if (rules.matchAll) active.all { matches(it, n, facts, now) } else active.any { matches(it, n, facts, now) } }
            .sortedWith(compareByDescending<Note> { it.updatedAt }.thenByDescending { it.id })
    }

    fun matches(rule: Rule, n: Note, facts: LibraryFacts, now: Long): Boolean = when (rule.field) {
        RuleField.Text -> {
            val (t, b, a) = facts.foldedOf(n)
            val hit = SearchQuery(rule.value).matches(t, b, a)
            if (rule.op == RuleOp.NotContains) !hit else hit
        }
        RuleField.Title -> if (rule.op == RuleOp.IsEmpty) {
            n.title.isBlank()
        } else {
            val hit = SearchQuery(rule.value).matches(facts.foldedOf(n).first)
            if (rule.op == RuleOp.NotContains) !hit else hit
        }
        RuleField.Kind -> when (rule.value) {
            "task" -> n.isTask
            "link" -> n.url != null
            else -> !n.isTask
        }
        RuleField.TaskState -> n.isTask && (n.completedAt != null) == (rule.value == "done")
        RuleField.Pinned -> n.pinned == (rule.value == "true")
        RuleField.Attachment -> (n.id in facts.withAttachments) == (rule.value == "true")
        RuleField.Reminder -> (n.id in facts.withReminders) == (rule.value == "true")
        RuleField.Links -> (n.id in facts.linked) == (rule.value == "true")
        RuleField.Project -> {
            val mine = facts.projects[n.id].orEmpty()
            when (rule.op) {
                RuleOp.InProject -> rule.value in mine
                RuleOp.NotInProject -> rule.value !in mine
                RuleOp.AnyProject -> mine.isNotEmpty()
                else -> mine.isEmpty()
            }
        }
        RuleField.Created, RuleField.Updated -> {
            val at = if (rule.field == RuleField.Created) n.createdAt else n.updatedAt
            val since = now - DAY * rule.value.toLong()
            if (rule.op == RuleOp.WithinDays) at >= since else at < since
        }
        RuleField.Property -> property(rule, facts.properties[n.id]?.get(Properties.key(rule.property)))
    }

    private fun property(rule: Rule, p: NoteProperty?): Boolean {
        if (rule.op == RuleOp.Missing) return p == null
        if (p == null) return false
        val type = PropertyType.of(p.type)
        return when (rule.op) {
            RuleOp.Exists -> true
            RuleOp.IsTrue -> type == PropertyType.Boolean && p.value == "true"
            RuleOp.IsFalse -> type == PropertyType.Boolean && p.value == "false"
            RuleOp.Contains -> FoldedText(p.value).folded.contains(FoldedText.fold(rule.value.trim()))
            RuleOp.Equals, RuleOp.NotEquals -> {
                val equal = when (type) {
                    PropertyType.Number -> {
                        val want = Properties.number(rule.value)
                        val have = Properties.number(p.value)
                        want != null && have != null && have.compareTo(want) == 0
                    }
                    PropertyType.Date, PropertyType.Boolean -> Properties.canonical(type, rule.value) == p.value
                    else -> FoldedText.fold(p.value.trim()) == FoldedText.fold(rule.value.trim())
                }
                if (rule.op == RuleOp.Equals) equal else !equal
            }
            RuleOp.GreaterThan, RuleOp.LessThan -> {
                val cmp: Int? = when (type) {
                    PropertyType.Number -> {
                        val have = Properties.number(p.value)
                        val want = Properties.number(rule.value)
                        if (have != null && want != null) have.compareTo(want) else null
                    }
                    PropertyType.Date -> Properties.canonical(PropertyType.Date, rule.value)?.let { p.value.compareTo(it) }
                    else -> null
                }
                cmp != null && if (rule.op == RuleOp.GreaterThan) cmp > 0 else cmp < 0
            }
            else -> false
        }
    }
}

/** Stored collections, and the facts their rules are checked against. */
class CollectionsRepository(
    private val database: DropDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao get() = database.collectionDao()

    fun observeAll(): Flow<List<SmartCollection>> = dao.observeAll()
    fun observe(id: Long): Flow<SmartCollection?> = dao.observe(id)
    suspend fun get(id: Long): SmartCollection? = dao.get(id)

    private class Relations(val members: List<MemberRow>, val attachments: List<Long>, val reminders: List<Long>, val links: List<NoteLink>)

    fun observeFacts(): Flow<LibraryFacts> {
        val insight = database.insightDao()
        val relations = combine(insight.observeMembership(), insight.observeNotesWithAttachments(), insight.observeNotesWithReminders(), insight.observeLinks(), ::Relations)
        return combine(database.noteDao().observeActive(), relations, insight.observeAliases(), insight.observeProperties()) { notes, r, aliases, props ->
            facts(notes, r.members, r.attachments, r.reminders, r.links, aliases, props)
        }
    }

    /** Saves a new collection ([id] null) or changes one; returns its id. */
    suspend fun save(id: Long?, name: String, rules: RuleSet): Long {
        val now = clock()
        val clean = cleanName(name)
        val existing = id?.let { dao.get(it) }
        if (existing == null) return dao.insert(SmartCollection(name = clean, rules = rules.encode(), createdAt = now, updatedAt = now))
        dao.update(existing.copy(name = clean, rules = rules.encode(), updatedAt = now))
        return existing.id
    }

    suspend fun rename(id: Long, name: String) {
        val existing = dao.get(id) ?: return
        dao.update(existing.copy(name = cleanName(name), updatedAt = clock()))
    }

    suspend fun delete(id: Long) = dao.delete(id)

    companion object {
        const val MAX_NAME = 60

        fun cleanName(name: String) = name.replace('\n', ' ').trim().take(MAX_NAME)

        internal fun facts(
            notes: List<Note>,
            members: List<MemberRow>,
            attachments: List<Long>,
            reminders: List<Long>,
            links: List<NoteLink>,
            aliases: List<NoteAlias>,
            props: List<NoteProperty>,
        ): LibraryFacts {
            val activeIds = notes.mapTo(HashSet()) { it.id }
            val linked = links
                .filter { it.sourceId in activeIds && it.targetId in activeIds && it.sourceId != it.targetId }
                .flatMapTo(HashSet()) { listOf(it.sourceId, it.targetId) }
            return LibraryFacts(
                notes = notes,
                projects = members.groupBy { it.noteId }.mapValues { (_, rows) -> rows.mapTo(HashSet()) { it.projectUuid } },
                withAttachments = attachments.toSet(),
                withReminders = reminders.toSet(),
                linked = linked,
                aliases = aliases.groupBy { it.noteId }.mapValues { (_, a) -> a.joinToString(" ") { it.alias } },
                properties = props.groupBy { it.noteId }.mapValues { (_, ps) -> ps.associateBy { it.key } },
            )
        }
    }
}
