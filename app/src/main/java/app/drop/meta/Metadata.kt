package app.drop.meta

import androidx.room.withTransaction
import app.drop.data.DropDatabase
import app.drop.data.Note
import app.drop.data.NoteAlias
import app.drop.data.NoteProperty
import app.drop.links.WikiLinks
import app.drop.ui.notes.cardTitle
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale

/** The kinds of value a property holds. Stored by [id]. */
enum class PropertyType(val id: String) {
    Text("text"),
    Number("number"),
    Date("date"),
    Boolean("boolean");

    companion object {
        fun of(id: String): PropertyType? = entries.firstOrNull { it.id == id }
    }
}

enum class AliasResult { Added, Invalid, AlreadyThere, SameAsTitle, TooMany }

enum class PropertyResult { Saved, InvalidName, InvalidValue, TooMany }

/** The rules for property names and values. Values are stored in one canonical form. */
object Properties {
    const val MAX_NAME = 40
    const val MAX_TEXT = 500
    const val MAX_PER_NOTE = 30

    fun key(name: String): String = WikiLinks.key(name)

    /** The name with single spaces, or null when it is empty or too long. */
    fun cleanName(name: String): String? = Regex("\\s+").replace(name, " ").trim().takeIf { it.isNotEmpty() && it.length <= MAX_NAME }

    /** [raw] in its stored form, or null when it isn't a valid value of [type]. */
    fun canonical(type: PropertyType, raw: String): String? {
        val t = raw.trim()
        return when (type) {
            PropertyType.Text -> Regex("\\s*\\n\\s*").replace(t, " ").takeIf { it.isNotEmpty() && it.length <= MAX_TEXT }
            PropertyType.Number -> number(t)?.stripTrailingZeros()?.toPlainString()?.let { if (it == "-0") "0" else it }
            PropertyType.Date -> try {
                LocalDate.parse(t).toString()
            } catch (e: DateTimeParseException) {
                null
            }
            PropertyType.Boolean -> when (t.lowercase(Locale.ROOT)) {
                "true", "yes", "evet" -> "true"
                "false", "no", "hayır", "hayir" -> "false"
                else -> null
            }
        }
    }

    /** A number written with a dot or a comma, spaces allowed as thousands separators. */
    fun number(text: String): BigDecimal? {
        val t = text.replace(" ", "").replace(" ", "")
        return if (Regex("^-?\\d{1,15}([.,]\\d{1,10})?$").matches(t)) t.replace(',', '.').toBigDecimalOrNull() else null
    }
}

/**
 * A note's aliases (other names its [[links]] can use) and properties (typed values such as
 * Amount: 1200 or Due: 2026-12-31). Rules as in 0.10.0.
 */
class Metadata(private val database: DropDatabase) {
    private val dao get() = database.metaDao()

    fun observeAliases(noteId: Long): Flow<List<NoteAlias>> = dao.observeAliases(noteId)
    fun observeProperties(noteId: Long): Flow<List<NoteProperty>> = dao.observeProperties(noteId)
    fun observePropertyNames(): Flow<List<String>> = dao.observePropertyNames()

    /** Adds [raw] as another name for the note titled [title]: at most [MAX_ALIASES], never the title itself, never twice. */
    suspend fun addAlias(noteId: Long, title: String, raw: String): AliasResult {
        val alias = WikiLinks.cleanLabel(Regex("\\s+").replace(raw, " "))
        if (alias.isEmpty()) return AliasResult.Invalid
        val key = WikiLinks.key(alias)
        if (key == WikiLinks.key(title)) return AliasResult.SameAsTitle
        return database.withTransaction {
            val existing = dao.allAliases().filter { it.noteId == noteId }
            when {
                existing.any { it.key == key } -> AliasResult.AlreadyThere
                existing.size >= MAX_ALIASES -> AliasResult.TooMany
                else -> {
                    dao.putAlias(NoteAlias(noteId, alias, key))
                    AliasResult.Added
                }
            }
        }
    }

    suspend fun removeAlias(noteId: Long, key: String) = dao.deleteAlias(noteId, key)

    /** Other notes (outside Trash) already called [alias], by title or alias: a [[link]] with it would be ambiguous. */
    suspend fun othersNamed(noteId: Long, alias: String): List<Note> {
        val key = WikiLinks.key(alias)
        val notes = database.noteDao().getActive()
        val byAlias = dao.activeAliases().filter { it.key == key && it.noteId != noteId }.mapTo(HashSet()) { it.noteId }
        return notes.filter { it.id != noteId && (it.id in byAlias || WikiLinks.key(cardTitle(it)) == key) }
    }

    /** Saves a property (replacing one with the same name): at most [Properties.MAX_PER_NOTE] per note. */
    suspend fun setProperty(noteId: Long, name: String, type: PropertyType, raw: String): PropertyResult {
        val clean = Properties.cleanName(name) ?: return PropertyResult.InvalidName
        val value = Properties.canonical(type, raw) ?: return PropertyResult.InvalidValue
        val key = Properties.key(clean)
        return database.withTransaction {
            val mine = dao.allProperties().filter { it.noteId == noteId }
            if (mine.none { it.key == key } && mine.size >= Properties.MAX_PER_NOTE) {
                PropertyResult.TooMany
            } else {
                dao.putProperty(NoteProperty(noteId, clean, key, type.id, value))
                PropertyResult.Saved
            }
        }
    }

    suspend fun removeProperty(noteId: Long, key: String) = dao.deleteProperty(noteId, key)

    /** The type most notes use for a property called [name], so a new one starts with the same type. */
    suspend fun typeInUse(name: String): PropertyType? {
        val key = Properties.key(name)
        val counts = dao.allProperties().filter { it.key == key }.groupingBy { it.type }.eachCount()
        var best: Map.Entry<String, Int>? = null
        for (e in counts.entries) if (best == null || best.value < e.value) best = e
        return best?.key?.let(PropertyType::of)
    }

    companion object {
        const val MAX_ALIASES = 20
    }
}
