package app.drop.backup

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.drop.data.AppSettings
import app.drop.data.BackupManager
import app.drop.data.DropDatabase
import app.drop.data.Note
import app.drop.portability.DocumentWriter
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.ZoneId

/** Automatic backups go into the chosen folder on time, keep the newest few and never touch other files. */
@RunWith(RobolectricTestRunner::class)
class AutoBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: DropDatabase
    private lateinit var dir: File
    private val settings = AppSettings(context)
    private var now = 1_764_806_400_000L // 2025-12-04 00:00 UTC
    private var folderGone = false
    private var failWrites = false

    private val folder = object : BackupFolder {
        override fun create(name: String): Uri? {
            if (folderGone) return null
            val f = File(dir, name)
            check(f.createNewFile()) { "$name exists" }
            return Uri.fromFile(f)
        }

        override fun files() = dir.listFiles().orEmpty().map { it.name to Uri.fromFile(it) }
        override fun delete(uri: Uri) {
            File(uri.path!!).delete()
        }
    }

    private val documents = DocumentWriter(
        openStream = { uri, _ -> if (failWrites) throw IOException("full") else FileOutputStream(File(uri.path!!)) },
        delete = { File(it.path!!).delete() },
    )

    private lateinit var auto: AutoBackup

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, DropDatabase::class.java).allowMainThreadQueries().build()
        dir = File(context.cacheDir, "auto").apply { deleteRecursively(); mkdirs() }
        auto = AutoBackup(settings, BackupManager(db), documents, { folder }, { "test" }, { now }, { ZoneId.of("UTC") })
        runBlocking { db.noteDao().insert(Note(title = "Keep me", body = "safe", createdAt = 1, updatedAt = 1)) }
    }

    @After
    fun tearDown() = db.close()

    private fun names() = dir.list().orEmpty().sorted()

    @Test
    fun nothingHappensUntilAFolderIsChosen() = runBlocking {
        assertEquals(AutoBackupOutcome.Off, auto.runIfDue())
        assertEquals(AutoBackupOutcome.Off, auto.runNow())
        assertTrue(names().isEmpty())
    }

    @Test
    fun aDailyBackupIsTakenOncePerDayAndRestores() = runBlocking {
        settings.setAutoBackupFolder("content://tree/x", "DROP")
        val first = auto.runIfDue()
        assertEquals(AutoBackupOutcome.Done(1, "drop-auto-2025-12-04-0000.json", 0), first)
        assertEquals(now, settings.autoBackupState.lastAt)
        assertEquals(now, settings.lastBackupAt.value)

        now += 3 * HOUR
        assertEquals(AutoBackupOutcome.NotDue, auto.runIfDue())
        now += 20 * HOUR // 23 hours after the first: close enough to a day
        assertTrue(auto.runIfDue() is AutoBackupOutcome.Done)
        assertEquals(listOf("drop-auto-2025-12-04-0000.json", "drop-auto-2025-12-04-2300.json"), names())

        // The file is an ordinary DROP backup.
        val other = Room.inMemoryDatabaseBuilder(context, DropDatabase::class.java).allowMainThreadQueries().build()
        val result = File(dir, names().last()).inputStream().use { BackupManager(other).import(it) }
        assertEquals(1, result.added)
        assertEquals("Keep me", other.noteDao().allNotes().single().title)
        other.close()
    }

    @Test
    fun weeklyWaitsAWeek() = runBlocking {
        settings.setAutoBackupFolder("content://tree/x", "DROP")
        settings.setAutoBackupInterval(BackupInterval.Weekly)
        assertTrue(auto.runIfDue() is AutoBackupOutcome.Done)
        now += 6 * DAY
        assertEquals(AutoBackupOutcome.NotDue, auto.runIfDue())
        now += DAY
        assertTrue(auto.runIfDue() is AutoBackupOutcome.Done)
    }

    @Test
    fun onlyTheNewestAreKeptAndOtherFilesAreNeverTouched() = runBlocking {
        settings.setAutoBackupFolder("content://tree/x", "DROP")
        settings.setAutoBackupKeep(3)
        File(dir, "my-notes.json").writeText("{}")
        File(dir, "drop-backup-2025-01-01.json").writeText("{}")
        File(dir, "drop-auto-notes.txt").writeText("x")
        repeat(5) {
            assertTrue(auto.runIfDue() is AutoBackupOutcome.Done)
            now += DAY
        }
        assertEquals(
            listOf(
                "drop-auto-2025-12-06-0000.json", "drop-auto-2025-12-07-0000.json", "drop-auto-2025-12-08-0000.json",
                "drop-auto-notes.txt", "drop-backup-2025-01-01.json", "my-notes.json",
            ),
            names(),
        )
    }

    @Test
    fun aFailureIsReportedAndRemovesNothing() = runBlocking {
        settings.setAutoBackupFolder("content://tree/x", "DROP")
        settings.setAutoBackupKeep(3)
        assertTrue(auto.runIfDue() is AutoBackupOutcome.Done)
        now += DAY
        failWrites = true
        assertEquals(AutoBackupOutcome.Failed(AutoBackupProblem.WriteFailed), auto.runIfDue())
        assertEquals(listOf("drop-auto-2025-12-04-0000.json"), names()) // the failed file is gone, the old one stays
        assertEquals(AutoBackupProblem.WriteFailed, settings.autoBackupState.problem)

        failWrites = false
        folderGone = true
        assertEquals(AutoBackupOutcome.Failed(AutoBackupProblem.FolderUnavailable), auto.runIfDue())
        assertEquals(AutoBackupProblem.FolderUnavailable, settings.autoBackupState.problem)

        // It tries again next time, and success clears the problem.
        folderGone = false
        assertTrue(auto.runIfDue() is AutoBackupOutcome.Done)
        assertNull(settings.autoBackupState.problem)
    }

    @Test
    fun turningItOffStopsScheduledRunsButBackUpNowStillWorks() = runBlocking {
        settings.setAutoBackupFolder("content://tree/x", "DROP")
        settings.setAutoBackupEnabled(false)
        assertFalse(settings.autoBackupState.enabled)
        assertEquals(AutoBackupOutcome.Off, auto.runIfDue())
        assertTrue(auto.runNow() is AutoBackupOutcome.Done)
        // Turning it back on keeps the folder.
        settings.setAutoBackupEnabled(true)
        assertEquals("content://tree/x", settings.autoBackupState.folder)
    }

    @Test
    fun ownFileNamesAreRecognised() {
        assertEquals("2025-12-04-2300", AutoBackup.stampOf("drop-auto-2025-12-04-2300.json"))
        assertEquals("2025-12-04-2300", AutoBackup.stampOf("drop-auto-2025-12-04-2300 (1).json"))
        assertNull(AutoBackup.stampOf("drop-backup-2025-12-04.json"))
        assertNull(AutoBackup.stampOf("drop-auto-2025-12-04-2300.json.bak"))
        assertTrue(AutoBackup.isDue(null, now, BackupInterval.Daily))
        assertTrue(AutoBackup.isDue(now + HOUR, now, BackupInterval.Daily)) // the clock went back
    }

    private companion object {
        const val HOUR = 60 * 60 * 1000L
        const val DAY = 24 * HOUR
    }
}
