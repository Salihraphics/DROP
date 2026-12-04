package app.drop.backup

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import app.drop.DropApplication
import kotlinx.coroutines.launch

/** A folder picked with the system's folder chooser (a document tree). */
class TreeFolder(private val resolver: ContentResolver, private val tree: Uri) : BackupFolder {
    private val docId = DocumentsContract.getTreeDocumentId(tree)
    private val dir = DocumentsContract.buildDocumentUriUsingTree(tree, docId)

    override fun create(name: String): Uri? = DocumentsContract.createDocument(resolver, dir, MIME, name)

    override fun files(): List<Pair<String, Uri>> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return resolver.query(children, columns, null, null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    add(name to DocumentsContract.buildDocumentUriUsingTree(tree, id))
                }
            }
        }.orEmpty()
    }

    override fun delete(uri: Uri) {
        DocumentsContract.deleteDocument(resolver, uri)
    }

    companion object {
        const val MIME = "application/json"

        /** The folder, if DROP still holds permission to write there. */
        fun open(context: Context, id: String): TreeFolder? {
            val uri = Uri.parse(id)
            val held = context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
            return if (held) TreeFolder(context.contentResolver, uri) else null
        }

        /** Keeps access to a folder the person just picked across restarts. */
        fun keep(context: Context, uri: Uri) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }

        /** Lets go of a folder DROP no longer uses. */
        fun release(context: Context, id: String) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(id),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }

        /** A name to show for the folder, e.g. "Documents/DROP" for primary:Documents/DROP. */
        fun displayName(id: String): String {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(id)) }.getOrNull() ?: return id
            return docId.substringAfter(':', docId).ifBlank { docId }
        }
    }
}

/**
 * Checks every few hours whether a backup is due. The check is cheap; [AutoBackup] decides. The
 * job survives restarts, and DROP also checks whenever it is opened, so a missed job only delays.
 */
object AutoBackupSchedule {
    const val JOB_ID = 7301
    private const val CHECK_EVERY = 6 * 60 * 60 * 1000L

    fun sync(context: Context, enabled: Boolean) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (!enabled) {
            jobs.cancel(JOB_ID)
            return
        }
        if (jobs.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, AutoBackupJob::class.java))
            .setPeriodic(CHECK_EVERY)
            .setPersisted(true)
            .setRequiresBatteryNotLow(true)
            .build()
        runCatching { jobs.schedule(job) }
    }
}

class AutoBackupJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as DropApplication
        app.appScope.launch {
            runCatching { app.autoBackup.runIfDue() }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
