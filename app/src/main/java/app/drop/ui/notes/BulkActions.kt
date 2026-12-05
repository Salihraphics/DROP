package app.drop.ui.notes

import androidx.room.withTransaction
import app.drop.data.DropDatabase
import app.drop.data.Project
import app.drop.data.ProjectItem
import app.drop.meta.Metadata
import app.drop.meta.Properties
import app.drop.meta.PropertyResult
import app.drop.meta.PropertyType

/**
 * Changes to many notes at once. Each runs in one transaction: either every selected note
 * changes or none does.
 */
class BulkActions(
    private val database: DropDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Told about each trashed note, so its reminder stops. */
    private val onTrashed: suspend (Long) -> Unit = {},
) {
    private val notes get() = database.noteDao()

    suspend fun setPinned(ids: List<Long>, pinned: Boolean) = database.withTransaction {
        ids.chunked(CHUNK).forEach { notes.setPinned(it, pinned) }
    }

    /** Moves the notes to Trash, all with the same time [at], so [untrash] can undo exactly this. */
    suspend fun trash(ids: List<Long>, at: Long) {
        database.withTransaction { ids.chunked(CHUNK).forEach { notes.trashAll(it, at) } }
        ids.forEach { runCatching { onTrashed(it) } }
    }

    suspend fun untrash(ids: List<Long>, at: Long) = database.withTransaction {
        ids.chunked(CHUNK).forEach { notes.untrashAll(it, at) }
    }

    /**
     * Sets the property on every note, replacing one with the same name. A bad name or value is
     * reported before anything changes; notes already at the property limit are skipped. Returns
     * how many notes got it, and the problem if it was refused.
     */
    suspend fun setProperty(ids: List<Long>, name: String, type: PropertyType, value: String): Pair<Int, PropertyResult?> {
        if (Properties.cleanName(name) == null) return 0 to PropertyResult.InvalidName
        if (Properties.canonical(type, value) == null) return 0 to PropertyResult.InvalidValue
        val metadata = Metadata(database)
        var done = 0
        database.withTransaction {
            ids.forEach { if (metadata.setProperty(it, name, type, value) == PropertyResult.Saved) done++ }
        }
        return done to null
    }

    /** Adds the notes to a project, or to a new one called [newName]. */
    suspend fun addToProject(ids: List<Long>, projectId: Long?, newName: String?) {
        val projects = database.projectDao()
        val now = clock()
        database.withTransaction {
            val target = projectId ?: newName?.trim()?.takeIf { it.isNotEmpty() }?.let {
                projects.insert(Project(name = it, createdAt = now, updatedAt = now))
            } ?: return@withTransaction
            projects.addItems(ids.map { ProjectItem(target, it, now) })
        }
    }

    suspend fun removeFromProject(ids: List<Long>, projectId: Long) = database.withTransaction {
        ids.forEach { database.projectDao().removeItem(projectId, it) }
    }

    private companion object {
        const val CHUNK = 500
    }
}
