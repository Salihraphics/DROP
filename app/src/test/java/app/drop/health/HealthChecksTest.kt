package app.drop.health

import app.drop.collections.Rule
import app.drop.collections.RuleField
import app.drop.collections.RuleOp
import app.drop.collections.RuleSet
import app.drop.data.Note
import app.drop.data.NoteAlias
import app.drop.data.NoteLink
import app.drop.data.NoteProperty
import app.drop.data.ProjectRef
import app.drop.data.SmartCollection
import app.drop.data.TrashedUse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Knowledge Health finds what 0.10.0 found, with the same ids, and nothing on a tidy library. */
@RunWith(RobolectricTestRunner::class)
class HealthChecksTest {
    private val day = 86_400_000L
    private val now = 1000 * day
    private fun note(id: Long, title: String, body: String = "", ageDays: Int = 1, task: Boolean = false, pinned: Boolean = false) =
        Note(id = id, title = title, body = body, createdAt = now - ageDays * day, updatedAt = now - ageDays * day, isTask = task, pinned = pinned)

    private fun kinds(findings: List<Finding>) = findings.map { it.id to it.kind }.toSet()

    @Test
    fun aTidyLibraryHasNoFindings() {
        val a = note(1, "Trip", "Plan the trip, see [[Packing]] for the list")
        val b = note(2, "Packing", "Socks and a charger")
        val inputs = HealthInputs(notes = listOf(a, b), links = listOf(NoteLink(1, "packing", 2)))
        assertEquals(emptyList<Finding>(), HealthChecks.run(inputs, now))
    }

    @Test
    fun linksAliasesAndProperties() {
        val notes = listOf(
            note(1, "Trip", "See [[Nowhere]], [[Plans]] and [[Old]]"),
            note(2, "Plans"),
            note(3, "Plans"),
            note(4, "Budget"),
        )
        val trashed = listOf(note(9, "Old").copy(deletedAt = now))
        val inputs = HealthInputs(
            notes = notes,
            trashed = trashed,
            aliases = listOf(NoteAlias(4, "Trip", "trip")),
            links = listOf(NoteLink(1, "old", 9)),
            properties = listOf(
                NoteProperty(2, "Cost", "cost", "number", "10"),
                NoteProperty(3, "cost", "cost", "text", "ten"),
                NoteProperty(4, "Due", "due", "date", "31/12/2026"),
            ),
        )
        val f = HealthChecks.run(inputs, now)
        val found = kinds(f)
        assertTrue("broken:1:nowhere" to FindingKind.BrokenLink in found)
        assertTrue("ambiguous:1:plans" to FindingKind.AmbiguousLink in found)
        assertTrue("trashlink:1:old" to FindingKind.LinkToTrash in found)
        assertTrue("alias:4:trip" to FindingKind.AliasConflict in found)
        assertTrue("proptype:cost" to FindingKind.PropertyTypeMismatch in found)
        assertTrue("propvalue:4:due" to FindingKind.InvalidPropertyValue in found)
        assertEquals(listOf(1L, 2L, 3L), f.single { it.kind == FindingKind.AmbiguousLink }.noteIds)
        assertEquals(9L, f.single { it.kind == FindingKind.LinkToTrash }.targetId)
        assertEquals(listOf(4L, 1L), f.single { it.kind == FindingKind.AliasConflict }.noteIds)
        assertEquals(2, f.single { it.kind == FindingKind.PropertyTypeMismatch }.count)
    }

    @Test
    fun trashedUsesAndCollections() {
        val inputs = HealthInputs(
            notes = listOf(note(1, "Keep")),
            trashedUses = listOf(TrashedUse(7, "Gone", "", 0, "Home", 3), TrashedUse(8, "Card", "", 0, "Ideas", -5)),
            collections = listOf(
                SmartCollection(id = 11, name = "Old project", rules = RuleSet(rules = listOf(Rule(RuleField.Project, RuleOp.InProject, "deleted-uuid"))).encode(), createdAt = 0, updatedAt = 0),
                SmartCollection(id = 12, name = "Fine", rules = RuleSet(rules = listOf(Rule(RuleField.Project, RuleOp.InProject, "p1"))).encode(), createdAt = 0, updatedAt = 0),
            ),
            projects = listOf(ProjectRef("p1", "Home")),
            inProjects = setOf(1),
        )
        val f = HealthChecks.run(inputs, now)
        assertEquals(
            setOf("project:3:7" to FindingKind.TrashedInProject, "canvas:5:8" to FindingKind.TrashedOnCanvas, "collection:11" to FindingKind.CollectionMissingProject),
            kinds(f),
        )
        assertEquals(3L, f.single { it.kind == FindingKind.TrashedInProject }.targetId)
    }

    @Test
    fun suggestionsForEmptyAloneDraftsAndUntitled() {
        val long = (1..45).joinToString(" ") { "word$it" }
        val inputs = HealthInputs(
            notes = listOf(
                note(1, "", ""), // empty
                note(2, "", "", ageDays = 40), // no text, but an attachment: neither empty nor alone
                note(3, "", long, ageDays = 2), // long without title
                note(4, "Idea", "buy milk", ageDays = 45), // forgotten draft, alone
                note(5, "Pinned idea", "buy milk soon", ageDays = 45, pinned = true), // pinned: not a draft, still alone
                note(6, "Chore", "", ageDays = 45, task = true), // tasks are neither
            ),
            withAttachments = setOf(2),
        )
        val f = HealthChecks.run(inputs, now)
        assertEquals(
            setOf(
                "empty:1" to FindingKind.EmptyNote,
                "title:3" to FindingKind.MissingTitle,
                "draft:4" to FindingKind.ForgottenDraft,
                "alone:4" to FindingKind.Unconnected,
                "alone:5" to FindingKind.Unconnected,
            ),
            kinds(f),
        )
        assertEquals(45, f.single { it.id == "title:3" }.count)
        assertEquals(45, f.single { it.id == "draft:4" }.count)
    }

    @Test
    fun duplicatesAndNearDuplicates() {
        val text = "the quick brown fox jumps over the lazy dog near the river bank today"
        val inputs = HealthInputs(
            notes = listOf(
                note(1, "Fox", text),
                note(2, "  fox ", text.uppercase()), // exact duplicate (case and spacing)
                note(3, "Fox", "$text again"), // near duplicate of both
                note(4, "Other", "completely different words about cooking pasta with garlic and oil tonight"),
            ),
        )
        val f = HealthChecks.run(inputs, now)
        val dup = f.single { it.kind == FindingKind.Duplicate }
        assertEquals("dup:1,2", dup.id)
        assertEquals(2, dup.count)
        val near = f.filter { it.kind == FindingKind.NearDuplicate }.map { it.id }.toSet()
        assertEquals(setOf("near:1,3", "near:2,3"), near)
        assertTrue(f.filter { it.kind == FindingKind.NearDuplicate }.all { it.count in 80..100 })
    }
}
