package app.drop.collections

import app.drop.data.MemberRow
import app.drop.data.Note
import app.drop.data.NoteAlias
import app.drop.data.NoteLink
import app.drop.data.NoteProperty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Smart Collection rules: the 0.10.0 JSON, every field, and incomplete rules ignored. */
@RunWith(RobolectricTestRunner::class)
class SmartRulesTest {
    private val day = 86_400_000L
    private val now = 100 * day

    private val trip = Note(id = 1, title = "Istanbul trip", body = "Book the ferry", createdAt = now - 2 * day, updatedAt = now - day, pinned = true)
    private val task = Note(id = 2, title = "Pay rent", body = "", createdAt = now - 40 * day, updatedAt = now - 30 * day, isTask = true)
    private val done = Note(id = 3, title = "Call bank", body = "", createdAt = now - 5 * day, updatedAt = now - 5 * day, isTask = true, completedAt = now - 4 * day)
    private val link = Note(id = 4, title = "", body = "https://example.com", createdAt = now - 10 * day, updatedAt = now - 3 * day, url = "https://example.com")

    private val facts = CollectionsRepository.facts(
        notes = listOf(trip, task, done, link),
        members = listOf(MemberRow(1, "p-travel", "Travel"), MemberRow(2, "p-home", "Home")),
        attachments = listOf(1L),
        reminders = listOf(2L),
        links = listOf(NoteLink(1, "pay rent", 2), NoteLink(3, "ghost", 99)),
        aliases = listOf(NoteAlias(4, "Reading", "reading")),
        props = listOf(
            NoteProperty(1, "Budget", "budget", "number", "1250.5"),
            NoteProperty(2, "Budget", "budget", "number", "900"),
            NoteProperty(1, "Due", "due", "date", "2026-12-31"),
            NoteProperty(3, "Paid", "paid", "boolean", "true"),
            NoteProperty(4, "Status", "status", "text", "Okunacak"),
        ),
    )

    private fun ids(vararg rules: Rule, all: Boolean = true) = SmartRules.evaluate(RuleSet(all, rules.toList()), facts, now).map { it.id }

    @Test
    fun theStoredFormIsThe0100One() {
        val set = RuleSet(false, listOf(Rule(RuleField.Title, RuleOp.Contains, "trip"), Rule(RuleField.Property, RuleOp.GreaterThan, "1000", "Budget")))
        val json = set.encode()
        assertEquals(
            """{"v":1,"match":"any","rules":[{"field":"title","op":"contains","value":"trip"},{"field":"property","op":"gt","value":"1000","property":"Budget"}]}""",
            json,
        )
        assertEquals(set, RuleSet.decode(json))
        // Another version, broken JSON: not read. An op a field doesn't allow, an unknown field: dropped.
        assertNull(RuleSet.decode("""{"v":2,"rules":[]}"""))
        assertNull(RuleSet.decode("not json"))
        val odd = RuleSet.decode("""{"v":1,"match":"all","rules":[{"field":"pinned","op":"gt","value":"1"},{"field":"mood","op":"is"},{"field":"pinned","op":"is","value":"true"}]}""")!!
        assertEquals(listOf(Rule(RuleField.Pinned, RuleOp.Is, "true")), odd.rules)
    }

    @Test
    fun textKindStateAndFlags() {
        assertEquals(listOf(1L), ids(Rule(RuleField.Text, RuleOp.Contains, "ferry")))
        assertEquals(listOf(4L), ids(Rule(RuleField.Text, RuleOp.Contains, "reading"))) // by alias
        assertEquals(listOf(4L, 3L, 2L), ids(Rule(RuleField.Text, RuleOp.NotContains, "ferry")))
        assertEquals(listOf(4L), ids(Rule(RuleField.Title, RuleOp.IsEmpty)))
        assertEquals(listOf(3L, 2L), ids(Rule(RuleField.Kind, RuleOp.Is, "task")))
        assertEquals(listOf(4L), ids(Rule(RuleField.Kind, RuleOp.Is, "link")))
        assertEquals(listOf(2L), ids(Rule(RuleField.TaskState, RuleOp.Is, "open")))
        assertEquals(listOf(1L), ids(Rule(RuleField.Pinned, RuleOp.Is, "true")))
        assertEquals(listOf(1L), ids(Rule(RuleField.Attachment, RuleOp.Is, "true")))
        assertEquals(listOf(2L), ids(Rule(RuleField.Reminder, RuleOp.Is, "true")))
        // Only links between notes outside Trash count: 3 → 99 doesn't.
        assertEquals(listOf(1L, 2L), ids(Rule(RuleField.Links, RuleOp.Is, "true")).sorted())
    }

    @Test
    fun projectsAndDates() {
        assertEquals(listOf(1L), ids(Rule(RuleField.Project, RuleOp.InProject, "p-travel")))
        assertEquals(listOf(4L, 3L, 2L), ids(Rule(RuleField.Project, RuleOp.NotInProject, "p-travel")))
        assertEquals(listOf(1L, 2L), ids(Rule(RuleField.Project, RuleOp.AnyProject)).sorted())
        assertEquals(listOf(4L, 3L), ids(Rule(RuleField.Project, RuleOp.NoProject)))
        assertEquals(listOf(1L, 3L), ids(Rule(RuleField.Created, RuleOp.WithinDays, "7")).sorted())
        assertEquals(listOf(2L), ids(Rule(RuleField.Updated, RuleOp.OlderThanDays, "7")))
    }

    @Test
    fun properties() {
        fun p(op: RuleOp, value: String = "", name: String = "Budget") = ids(Rule(RuleField.Property, op, value, name))
        assertEquals(listOf(1L, 2L), p(RuleOp.Exists).sorted())
        assertEquals(listOf(4L, 3L), p(RuleOp.Missing))
        assertEquals(listOf(1L), p(RuleOp.GreaterThan, "1000"))
        assertEquals(listOf(2L), p(RuleOp.LessThan, "1 000"))
        assertEquals(listOf(1L), p(RuleOp.Equals, "1250,50"))
        assertEquals(listOf(2L), p(RuleOp.NotEquals, "1250.5"))
        assertEquals(listOf(1L), p(RuleOp.LessThan, "2027-01-01", "due"))
        assertEquals(listOf(3L), p(RuleOp.IsTrue, name = "PAID"))
        assertEquals(listOf(4L), p(RuleOp.Contains, "okunacak", "Status"))
        assertEquals(listOf(4L), p(RuleOp.Equals, "OKUNACAK", "Status"))
    }

    @Test
    fun allOrAnyAndIncompleteRulesAreIgnored() {
        val pinned = Rule(RuleField.Pinned, RuleOp.Is, "true")
        val tasks = Rule(RuleField.Kind, RuleOp.Is, "task")
        assertEquals(emptyList<Long>(), ids(pinned, tasks))
        assertEquals(listOf(1L, 3L, 2L), ids(pinned, tasks, all = false))
        // A rule still being filled in changes nothing; no complete rule shows nothing.
        assertEquals(listOf(1L), ids(pinned, Rule(RuleField.Title, RuleOp.Contains, "  ")))
        assertEquals(emptyList<Long>(), ids(Rule(RuleField.Created, RuleOp.WithinDays, "x")))
        assertFalse(SmartRules.isComplete(Rule(RuleField.Property, RuleOp.Exists, "", " ")))
        assertFalse(SmartRules.isComplete(Rule(RuleField.Updated, RuleOp.WithinDays, "40000")))
        assertTrue(SmartRules.isComplete(Rule(RuleField.Project, RuleOp.NoProject)))
    }
}
