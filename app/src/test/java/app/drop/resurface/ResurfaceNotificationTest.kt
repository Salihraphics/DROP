package app.drop.resurface

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import app.drop.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** A resurfaced note's notification: the title on the phone, only a neutral line on the lock screen. */
@RunWith(RobolectricTestRunner::class)
class ResurfaceNotificationTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun theLockScreenNeverShowsTheNote() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AndroidResurfaceNotifier(context).show(7, "Passport renewal")
        val n = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("Passport renewal", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        val public = n.publicVersion
        assertEquals(context.getString(R.string.resurface_notification_title), public.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(context.getString(R.string.resurface_notification_public), public.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }
}
