package app.drop.portability

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Writes into a file the person just chose, and never leaves an empty one behind.
 *
 * 0.10.0 could: the system creates the file as soon as a place is chosen, but DROP's write could be
 * cancelled (the export dialog closed, taking its result callback and coroutine with it) or fail,
 * and the person was left with an empty file. Here the write can't be cancelled once started, it is
 * flushed and closed before it counts as done, a file with nothing in it counts as a failure, and a
 * failed file is deleted again where the storage allows it.
 */
class DocumentWriter(
    private val openStream: (Uri, String) -> OutputStream?,
    private val delete: (Uri) -> Unit,
) {
    constructor(resolver: ContentResolver) : this(
        openStream = { uri, mode -> resolver.openOutputStream(uri, mode) },
        delete = { uri -> DocumentsContract.deleteDocument(resolver, uri) },
    )

    /** True when [write] finished and the file holds what it wrote. */
    suspend fun write(uri: Uri, write: suspend (OutputStream) -> Unit): Boolean = withContext(NonCancellable + Dispatchers.IO) {
        val ok = try {
            open(uri).use { raw ->
                val out = Counting(raw.buffered())
                write(out)
                out.flush()
                out.count > 0
            }
        } catch (e: Exception) {
            false
        }
        if (!ok) discard(uri)
        ok
    }

    /** "wt" replaces what is there; some storage apps only understand "w", which is fine for a new file. */
    private fun open(uri: Uri): OutputStream {
        val truncating = try {
            openStream(uri, "wt")
        } catch (e: FileNotFoundException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: UnsupportedOperationException) {
            null
        }
        return truncating ?: openStream(uri, "w") ?: throw IOException("No output stream")
    }

    private fun discard(uri: Uri) {
        try {
            delete(uri)
        } catch (e: Exception) {
            // Not a deletable document (or already gone); nothing more can be done.
        }
    }

    private class Counting(out: OutputStream) : FilterOutputStream(out) {
        var count = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            count += len
        }
    }
}
