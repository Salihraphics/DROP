package app.drop.meta

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.drop.data.DropDatabase
import app.drop.data.Note
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The 0.10.0 rules for aliases and properties, kept by the repository. */
@RunWith(RobolectricTestRunner::class)
class MetadataTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: DropDatabase
    private lateinit var meta: Metadata
    private var noteId = 0L
    private var otherId = 0L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, DropDatabase::class.java).allowMainThreadQueries().build()
        meta = Metadata(db)
        runBlocking {
            noteId = db.noteDao().insert(Note(title = "Istanbul trip", body = "", createdAt = 1, updatedAt = 1))
            otherId = db.noteDao().insert(Note(title = "Packing", body = "", createdAt = 2, updatedAt = 2))
        }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun aliasesFollowTheRules() = runBlocking {
        assertEquals(AliasResult.Invalid, meta.addAlias(noteId, "Istanbul trip", "   "))
        assertEquals(AliasResult.SameAsTitle, meta.addAlias(noteId, "Istanbul trip", "  istanbul   TRIP "))
        assertEquals(AliasResult.Added, meta.addAlias(noteId, "Istanbul trip", "  City   break "))
        assertEquals(AliasResult.AlreadyThere, meta.addAlias(noteId, "Istanbul trip", "city break"))
        assertEquals(listOf("City break"), meta.observeAliases(noteId).first().map { it.alias })

        repeat(Metadata.MAX_ALIASES - 1) { assertEquals(AliasResult.Added, meta.addAlias(noteId, "Istanbul trip", "Name $it")) }
        assertEquals(AliasResult.TooMany, meta.addAlias(noteId, "Istanbul trip", "One more"))

        meta.removeAlias(noteId, meta.observeAliases(noteId).first().first { it.alias == "City break" }.key)
        assertEquals(AliasResult.Added, meta.addAlias(noteId, "Istanbul trip", "One more"))
    }

    @Test
    fun anAliasSharedWithAnotherNoteIsReported() = runBlocking {
        assertEquals(listOf("Packing"), meta.othersNamed(noteId, "packing").map { it.title })
        meta.addAlias(otherId, "Packing", "Luggage")
        assertEquals(listOf("Packing"), meta.othersNamed(noteId, "LUGGAGE").map { it.title })
        assertEquals(emptyList<String>(), meta.othersNamed(otherId, "Luggage").map { it.title })
        // A note in Trash doesn't count.
        db.noteDao().update(db.noteDao().getById(otherId)!!.copy(deletedAt = 5))
        assertEquals(emptyList<String>(), meta.othersNamed(noteId, "Luggage").map { it.title })
    }

    @Test
    fun propertiesAreTypedAndLimited() = runBlocking {
        assertEquals(PropertyResult.InvalidName, meta.setProperty(noteId, "  ", PropertyType.Text, "x"))
        assertEquals(PropertyResult.InvalidValue, meta.setProperty(noteId, "Budget", PropertyType.Number, "a lot"))
        assertEquals(PropertyResult.InvalidValue, meta.setProperty(noteId, "Due", PropertyType.Date, "31/12/2026"))
        assertEquals(PropertyResult.Saved, meta.setProperty(noteId, "Budget", PropertyType.Number, "1 250,50"))
        assertEquals(PropertyResult.Saved, meta.setProperty(noteId, "Due", PropertyType.Date, "2026-12-31"))
        assertEquals(PropertyResult.Saved, meta.setProperty(noteId, "Booked", PropertyType.Boolean, "evet"))
        // Same name, different case: replaces.
        assertEquals(PropertyResult.Saved, meta.setProperty(noteId, "budget", PropertyType.Number, "1300"))
        val props = meta.observeProperties(noteId).first().associate { it.name to it.value }
        assertEquals(mapOf("Booked" to "true", "budget" to "1300", "Due" to "2026-12-31"), props)

        repeat(Properties.MAX_PER_NOTE - 3) { meta.setProperty(noteId, "P$it", PropertyType.Text, "v") }
        assertEquals(PropertyResult.TooMany, meta.setProperty(noteId, "Extra", PropertyType.Text, "v"))
        // Changing one that exists is still allowed.
        assertEquals(PropertyResult.Saved, meta.setProperty(noteId, "Due", PropertyType.Date, "2027-01-02"))
    }

    @Test
    fun aNewPropertyStartsWithTheTypeMostNotesUse() = runBlocking {
        assertNull(meta.typeInUse("Pages"))
        meta.setProperty(noteId, "Pages", PropertyType.Number, "120")
        meta.setProperty(otherId, "pages", PropertyType.Number, "80")
        val third = db.noteDao().insert(Note(title = "C", body = "", createdAt = 3, updatedAt = 3))
        meta.setProperty(third, "Pages", PropertyType.Text, "many")
        assertEquals(PropertyType.Number, meta.typeInUse("PAGES"))
    }
}
