package app.drop.health

import android.content.Context
import android.content.SharedPreferences
import app.drop.collections.RuleOp
import app.drop.collections.RuleSet
import app.drop.data.DropDatabase
import app.drop.data.Note
import app.drop.data.NoteAlias
import app.drop.data.NoteLink
import app.drop.data.NoteProperty
import app.drop.data.ProjectRef
import app.drop.data.SmartCollection
import app.drop.data.TrashedUse
import app.drop.links.WikiLinks
import app.drop.meta.Properties
import app.drop.meta.PropertyType
import app.drop.richtext.DropMarkdown
import app.drop.search.FoldedText
import app.drop.ui.notes.cardTitle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlin.math.abs

/** What Knowledge Health can find. [integrity] findings are things that are broken; the others are suggestions. */
enum class FindingKind(val integrity: Boolean) {
    BrokenLink(true),
    AmbiguousLink(true),
    LinkToTrash(true),
    AliasConflict(true),
    PropertyTypeMismatch(true),
    InvalidPropertyValue(true),
    TrashedInProject(true),
    TrashedOnCanvas(true),
    CollectionMissingProject(true),
    EmptyNote(true),
    Duplicate(false),
    NearDuplicate(false),
    Unconnected(false),
    ForgottenDraft(false),
    MissingTitle(false),
}

/**
 * One finding. [id] is stable for the same problem, so a dismissed finding stays dismissed.
 * [detail] is a link label, alias, property or place name; [count] a number to show (types,
 * words, days, notes or a similarity percentage); [targetId] the linked note, project, canvas or collection.
 */
data class Finding(
    val id: String,
    val kind: FindingKind,
    val noteIds: List<Long>,
    val detail: String = "",
    val count: Int = 0,
    val targetId: Long? = null,
)

/** Everything the checks read. */
data class HealthInputs(
    val notes: List<Note>,
    val trashed: List<Note> = emptyList(),
    val aliases: List<NoteAlias> = emptyList(),
    val links: List<NoteLink> = emptyList(),
    val properties: List<NoteProperty> = emptyList(),
    val inProjects: Set<Long> = emptySet(),
    val onCanvases: Set<Long> = emptySet(),
    val withAttachments: Set<Long> = emptySet(),
    val trashedUses: List<TrashedUse> = emptyList(),
    val collections: List<SmartCollection> = emptyList(),
    val projects: List<ProjectRef> = emptyList(),
)

/** The checks of Knowledge Health, as in 0.10.0. They only read; fixing is always the person's choice. */
object HealthChecks {
    private const val DAY = 86_400_000L
    const val DRAFT_MAX_WORDS = 25
    const val FORGOTTEN_AFTER_DAYS = 30
    const val TITLE_NEEDED_WORDS = 40
    const val UNCONNECTED_AFTER_DAYS = 14
    const val NEAR_DUPLICATE = 0.8
    private const val HASHES = 24
    private const val ROWS = 3
    private const val MAX_BUCKET = 50
    private const val MAX_PAIRS = 5000
    private val WORD = Regex("[\\p{L}\\p{N}]+")

    fun run(i: HealthInputs, now: Long): List<Finding> {
        val out = ArrayList<Finding>()
        val notes = i.notes
        val activeIds = notes.mapTo(HashSet()) { it.id }
        val plain = notes.associate { it.id to DropMarkdown.plainOf(it.body, it.format) }
        val activeAliases = i.aliases.filter { it.noteId in activeIds }

        // Notes by link key: their title and each alias.
        val byKey = HashMap<String, HashSet<Long>>()
        notes.forEach { byKey.getOrPut(WikiLinks.key(cardTitle(it))) { HashSet() }.add(it.id) }
        activeAliases.forEach { byKey.getOrPut(it.key) { HashSet() }.add(it.noteId) }
        val trashedById = i.trashed.associateBy { it.id }
        val linksBySource = i.links.groupBy { it.sourceId }

        for (n in notes) {
            val stored = linksBySource[n.id].orEmpty().associateBy { it.label }
            for (label in WikiLinks.labels(n.title + "\n" + plain.getValue(n.id))) {
                val key = WikiLinks.key(label)
                val link = stored[key]
                if (link != null && link.targetId in activeIds) continue
                if (link != null && trashedById.containsKey(link.targetId)) {
                    out += Finding("trashlink:${n.id}:$key", FindingKind.LinkToTrash, listOf(n.id), label, targetId = link.targetId)
                    continue
                }
                val candidates = byKey[key].orEmpty() - n.id
                when {
                    candidates.isEmpty() -> out += Finding("broken:${n.id}:$key", FindingKind.BrokenLink, listOf(n.id), label)
                    candidates.size > 1 -> out += Finding("ambiguous:${n.id}:$key", FindingKind.AmbiguousLink, listOf(n.id) + candidates.sorted(), label)
                }
            }
        }

        for (a in activeAliases) {
            val others = byKey[a.key].orEmpty() - a.noteId
            if (others.isNotEmpty()) out += Finding("alias:${a.noteId}:${a.key}", FindingKind.AliasConflict, listOf(a.noteId) + others.sorted(), a.alias)
        }

        val props = i.properties.filter { it.noteId in activeIds }
        props.groupBy { it.key }.forEach { (key, list) ->
            val types = list.map { it.type }.toSet()
            if (types.size > 1) {
                out += Finding("proptype:$key", FindingKind.PropertyTypeMismatch, list.map { it.noteId }.distinct().sorted(), list.first().name, types.size)
            }
        }
        for (p in props) {
            val type = PropertyType.of(p.type)
            if (type == null || Properties.canonical(type, p.value) != p.value) {
                out += Finding("propvalue:${p.noteId}:${p.key}", FindingKind.InvalidPropertyValue, listOf(p.noteId), p.name)
            }
        }

        for (u in i.trashedUses) {
            val onCanvas = u.placeId < 0
            val placeId = abs(u.placeId)
            out += Finding(
                "${if (onCanvas) "canvas" else "project"}:$placeId:${u.noteId}",
                if (onCanvas) FindingKind.TrashedOnCanvas else FindingKind.TrashedInProject,
                listOf(u.noteId),
                u.place,
                targetId = placeId,
            )
        }

        val projectUuids = i.projects.mapTo(HashSet()) { it.uuid }
        for (c in i.collections) {
            val rules = RuleSet.decode(c.rules) ?: continue
            val missing = rules.rules.any { (it.op == RuleOp.InProject || it.op == RuleOp.NotInProject) && it.value.isNotEmpty() && it.value !in projectUuids }
            if (missing) out += Finding("collection:${c.id}", FindingKind.CollectionMissingProject, emptyList(), c.name, targetId = c.id)
        }

        val linked = i.links
            .filter { it.sourceId in activeIds && it.targetId in activeIds && it.sourceId != it.targetId }
            .flatMapTo(HashSet()) { listOf(it.sourceId, it.targetId) }
        for (n in notes) {
            val text = plain.getValue(n.id)
            val words = WORD.findAll(text).count()
            if (n.title.isBlank() && text.isBlank() && n.id !in i.withAttachments) {
                out += Finding("empty:${n.id}", FindingKind.EmptyNote, listOf(n.id))
            } else if (n.title.isBlank() && words >= TITLE_NEEDED_WORDS) {
                out += Finding("title:${n.id}", FindingKind.MissingTitle, listOf(n.id), count = words)
            }
            val idleDays = ((now - n.updatedAt) / DAY).toInt()
            if (!n.isTask && !n.pinned && words in 1 until DRAFT_MAX_WORDS && idleDays >= FORGOTTEN_AFTER_DAYS) {
                out += Finding("draft:${n.id}", FindingKind.ForgottenDraft, listOf(n.id), count = idleDays)
            }
            val ageDays = ((now - n.createdAt) / DAY).toInt()
            val alone = !n.isTask && ageDays >= UNCONNECTED_AFTER_DAYS && n.id !in linked && n.id !in i.inProjects && n.id !in i.onCanvases &&
                WikiLinks.labels(n.title + "\n" + text).isEmpty() && !(text.isBlank() && n.title.isBlank())
            if (alone) out += Finding("alone:${n.id}", FindingKind.Unconnected, listOf(n.id), count = ageDays)
        }

        out += duplicates(notes, plain)
        return out
    }

    /** Exact duplicates (same title and text, ignoring case, accents and spacing) and near duplicates (≥ 80% of word pairs shared). */
    internal fun duplicates(notes: List<Note>, plain: Map<Long, String>): List<Finding> {
        val out = ArrayList<Finding>()
        val exactGroups = notes
            .filter { !(it.title.isBlank() && plain.getValue(it.id).isBlank()) }
            .groupBy { Regex("\\s+").replace(FoldedText.fold(it.title.trim() + "\n" + plain.getValue(it.id).trim()), " ") }
            .values.filter { it.size > 1 }
        val exact = HashMap<Long, Int>()
        exactGroups.forEachIndexed { group, g ->
            val ids = g.map { it.id }.sorted()
            ids.forEach { exact[it] = group }
            out += Finding("dup:${ids.joinToString(",")}", FindingKind.Duplicate, ids, count = ids.size)
        }

        // Word pairs (shingles) of notes with at least 8 words, compared through MinHash buckets.
        val shingles = HashMap<Long, IntArray>()
        for (n in notes) {
            val words = WORD.findAll(FoldedText.fold(n.title + " " + plain.getValue(n.id))).map { it.value }.toList()
            if (words.size >= 8) {
                val set = HashSet<Int>()
                for (k in 0 until words.size - 1) set += (words[k] + " " + words[k + 1]).hashCode()
                shingles[n.id] = set.toIntArray()
            }
        }
        val signatures = shingles.mapValues { (_, s) -> IntArray(HASHES) { h -> s.minOf { mix(it, h) } } }
        val buckets = HashMap<Long, MutableList<Long>>()
        for ((id, sig) in signatures) {
            for (b in 0 until HASHES / ROWS) {
                var key = b.toLong()
                for (r in 0 until ROWS) key = 1_000_003L * key + sig[b * ROWS + r]
                buckets.getOrPut(key) { ArrayList() }.add(id)
            }
        }
        val pairs = HashSet<Pair<Long, Long>>()
        for (ids in buckets.values) {
            if (ids.size < 2 || ids.size > MAX_BUCKET) continue
            for (x in ids.indices) {
                for (y in x + 1 until ids.size) {
                    val a = minOf(ids[x], ids[y])
                    val b = maxOf(ids[x], ids[y])
                    if (a != b && (exact[a] == null || exact[a] != exact[b])) pairs += a to b
                    if (pairs.size >= MAX_PAIRS) break
                }
            }
        }
        for ((a, b) in pairs.sortedWith(compareBy({ it.first }, { it.second }))) {
            val sa = shingles.getValue(a).toHashSet()
            val sb = shingles.getValue(b)
            val common = sb.count { it in sa }
            val similarity = common.toDouble() / (sa.size + sb.size - common)
            if (similarity >= NEAR_DUPLICATE) out += Finding("near:$a,$b", FindingKind.NearDuplicate, listOf(a, b), count = (100 * similarity).toInt())
        }
        return out
    }

    private fun mix(x: Int, seed: Int): Int {
        val h = -1640531527 * x + 668265261 * seed
        val h2 = (h xor (h ushr 15)) * -2048144789
        return (h2 ushr 13) xor h2
    }
}

/** Findings the person chose to hide, by [Finding.id]. Kept on this device only. */
class HealthDismissals(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val _dismissed = MutableStateFlow(prefs.getStringSet(KEY, emptySet()).orEmpty().toSet())
    val dismissed: StateFlow<Set<String>> = _dismissed.asStateFlow()

    fun dismiss(id: String) = write(_dismissed.value + id)
    fun restore(id: String) = write(_dismissed.value - id)
    fun restoreAll() = write(emptySet())

    private fun write(next: Set<String>) {
        val set = if (next.size > MAX) next.toList().takeLast(MAX).toSet() else next
        prefs.edit().putStringSet(KEY, set).apply()
        _dismissed.value = set
    }

    companion object {
        private const val FILE = "health_dismissals"
        private const val KEY = "dismissed"
        const val MAX = 1000
    }
}

class HealthRepository(private val database: DropDatabase) {
    private class Rel(val aliases: List<NoteAlias>, val links: List<NoteLink>, val props: List<NoteProperty>, val members: Set<Long>, val canvases: Set<Long>)
    private class More(val attachments: Set<Long>, val uses: List<TrashedUse>, val collections: List<SmartCollection>, val projects: List<ProjectRef>)

    fun observeInputs(): Flow<HealthInputs> {
        val d = database.insightDao()
        val rel = combine(d.observeAliases(), d.observeLinks(), d.observeProperties(), d.observeMembership(), d.observeNotesOnCanvases()) { a, l, p, m, c ->
            Rel(a, l, p, m.mapTo(HashSet()) { it.noteId }, c.toSet())
        }
        val more = combine(d.observeNotesWithAttachments(), d.observeTrashedUses(), database.collectionDao().observeAll(), d.observeProjects()) { at, u, c, p ->
            More(at.toSet(), u, c, p)
        }
        return combine(database.noteDao().observeActive(), database.noteDao().observeTrash(), rel, more) { notes, trash, r, m ->
            HealthInputs(notes, trash, r.aliases, r.links, r.props, r.members, r.canvases, m.attachments, m.uses, m.collections, m.projects)
        }
    }
}
