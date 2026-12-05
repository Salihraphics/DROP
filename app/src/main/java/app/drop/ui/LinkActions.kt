package app.drop.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.drop.data.Links

/** Opening and copying a note's web link, as in 0.10.0. */
object LinkActions {
    /** Opens [url] in the browser; false when it isn't a web link or no app can open it. */
    fun open(context: Context, url: String): Boolean {
        if (Links.host(url) == null) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Links.openable(url)))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun copy(context: Context, url: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Link", url))
    }
}
