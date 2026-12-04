package app.drop.backup

import android.net.Uri
import app.drop.data.BackupManager
import app.drop.portability.DocumentWriter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** How often an automatic backup is taken. */
enum class BackupInterval(val millis: Long) {
    Daily(DAY),
    Weekly(7 * DAY),
}

/** Why the last automatic backup didn't happen. */
enum class AutoBackupProblem {
    /** The folder was removed, or DROP no longer may write there. */
    FolderUnavailable,

    /** The folder was there, but the file couldn't be written. */
    WriteFailed,
}

/** What the person chose, and how the last run went. Kept by [app.drop.data.AppSettings]. */
data class AutoBackupState(
    val enabled: Boolean = false,
    val folder: String? = null,
    val folderName: String? = null,
    val interval: BackupInterval = BackupInterval.Daily,
    val keep: Int = DEFAULT_KEEP,
    val lastAt: Long? = null,
    val problem: AutoBackupProblem? = null,
    val problemAt: Long? = null,
)

/** A folder the person picked, as far as automatic backups need it. */
interface BackupFolder {
    /** A new, empty file called [name], or null when the folder can't be written. */
    fun create(name: String): Uri?

    /** The files in the folder. */
    fun files(): List<Pair<String, Uri>>

    fun delete(uri: Uri)
}

/** Where the settings live; [app.drop.data.AppSettings] in the app. */
interface AutoBackupSettings {
    val autoBackupState: AutoBackupState
    fun recordAutoBackup(at: Long)
    fun recordAutoBackupProblem(problem: AutoBackupProblem, at: Long)
}

sealed interface AutoBackupOutcome {
    data object Off : AutoBackupOutcome
    data object NotDue : AutoBackupOutcome
    data class Done(val notes: Int, val fileName: String, val removed: Int) : AutoBackupOutcome
    data class Failed(val problem: AutoBackupProblem) : AutoBackupOutcome
}

/**
 * Writes a DROP backup into the folder the person chose, on a schedule, and keeps only the newest
 * few. It writes the same file as Settings → Export backup, so restoring one is the usual Import.
 *
 * Only files DROP named itself (drop-auto-….json) are ever removed; anything else in the folder is
 * left alone. A failed run never removes an older backup.
 */
class AutoBackup(
    private val settings: AutoBackupSettings,
    private val backups: BackupManager,
    private val documents: DocumentWriter,
    private val openFolder: (String) -> BackupFolder?,
    private val appVersion: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val running = Mutex()

    /** Takes a backup when one is due. Safe to call often: from the scheduled job and when DROP opens. */
    suspend fun runIfDue(): AutoBackupOutcome = run(force = false)

    /** Takes a backup now, whatever the schedule says (also while automatic backups are off). */
    suspend fun runNow(): AutoBackupOutcome = run(force = true)

    private suspend fun run(force: Boolean): AutoBackupOutcome = running.withLock {
        // Read inside the lock: a run that just finished counts.
        val state = settings.autoBackupState
        val folderId = state.folder ?: return@withLock AutoBackupOutcome.Off
        if (!force && !state.enabled) return@withLock AutoBackupOutcome.Off
        val now = clock()
        if (!force && !isDue(state.lastAt, now, state.interval)) return@withLock AutoBackupOutcome.NotDue
        val folder = runCatching { openFolder(folderId) }.getOrNull()
            ?: return@withLock fail(AutoBackupProblem.FolderUnavailable, now)
        val name = fileName(now, zone())
        val uri = runCatching { folder.create(name) }.getOrNull()
            ?: return@withLock fail(AutoBackupProblem.FolderUnavailable, now)
        var count = 0
        val ok = documents.write(uri) { count = backups.export(it, now, appVersion()) }
        if (!ok) return@withLock fail(AutoBackupProblem.WriteFailed, now)
        settings.recordAutoBackup(now)
        val removed = runCatching { prune(folder, state.keep, keepName = name) }.getOrDefault(0)
        AutoBackupOutcome.Done(count, name, removed)
    }

    private fun fail(problem: AutoBackupProblem, at: Long): AutoBackupOutcome {
        settings.recordAutoBackupProblem(problem, at)
        return AutoBackupOutcome.Failed(problem)
    }

    /** Removes DROP's own automatic backups beyond the newest [keep]. Returns how many went. */
    private fun prune(folder: BackupFolder, keep: Int, keepName: String): Int {
        val ours = folder.files().mapNotNull { (name, uri) -> stampOf(name)?.let { Triple(name, uri, it) } }
            .sortedWith(compareByDescending<Triple<String, Uri, String>> { it.third }.thenByDescending { it.first })
        var removed = 0
        ours.drop(keep.coerceAtLeast(1)).forEach { (name, uri, _) ->
            if (name == keepName) return@forEach
            if (runCatching { folder.delete(uri) }.isSuccess) removed++
        }
        return removed
    }

    companion object {
        private const val PREFIX = "drop-auto-"
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
        private val OWN = Regex("""^drop-auto-(\d{4}-\d{2}-\d{2}-\d{4})(?: ?\(\d+\))?\.json$""")

        /** A little early is fine: a daily backup taken at 21:40 shouldn't wait until 22:05 tomorrow. */
        const val SLACK: Long = 2 * 60 * 60 * 1000L

        fun isDue(lastAt: Long?, now: Long, interval: BackupInterval): Boolean =
            lastAt == null || now < lastAt || now - lastAt >= interval.millis - SLACK

        fun fileName(at: Long, zone: ZoneId): String = PREFIX + LocalDateTime.ofInstant(Instant.ofEpochMilli(at), zone).format(STAMP) + ".json"

        /** The time stamp of a file DROP wrote itself, or null for any other file. */
        fun stampOf(name: String): String? = OWN.matchEntire(name)?.groupValues?.get(1)
    }
}

const val DEFAULT_KEEP = 7
val KEEP_CHOICES = listOf(3, 7, 30)
private const val DAY = 24 * 60 * 60 * 1000L
