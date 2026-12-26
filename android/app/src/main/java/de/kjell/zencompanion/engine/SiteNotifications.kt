package de.kjell.zencompanion.engine

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import de.kjell.zencompanion.MainActivity
import de.kjell.zencompanion.R
import org.mozilla.geckoview.WebNotification
import org.mozilla.geckoview.WebNotificationDelegate

/**
 * What websites tell the reader through Android's notifications. A page has to
 * be open for it and the app running: there is no server that would wake it.
 */
class SiteNotifications(private val context: Context) : WebNotificationDelegate {
    override fun onShowNotification(notification: WebNotification) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notification.dismiss()
            return
        }
        createChannel()
        val shown = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tab_stack)
            .setContentTitle(notification.title)
            .setContentText(notification.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.text))
            .setSubText(notification.origin?.substringAfter("://"))
            .setAutoCancel(!notification.requireInteraction)
            .setSilent(notification.silent)
            .setContentIntent(opened(notification, action = null))
            .setDeleteIntent(dismissed(notification))
        // As many as Android shows.
        notification.actions.take(3).forEach { shown.addAction(0, it.title, opened(notification, it.name)) }
        NotificationManagerCompat.from(context).notify(notification.tag, ID, shown.build())
        notification.show()
    }

    override fun onCloseNotification(notification: WebNotification) =
        NotificationManagerCompat.from(context).cancel(notification.tag, ID)

    private fun opened(notification: WebNotification, action: String?): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setAction(OPEN)
            // What tells one button from another: Android does not look at the extras.
            .setData(Uri.fromParts("notification", notification.tag, action))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(NOTIFICATION, notification)
            .putExtra(BUTTON, action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun dismissed(notification: WebNotification): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, Dismissed::class.java)
            .setData(Uri.fromParts("notification", notification.tag, null))
            .putExtra(NOTIFICATION, notification),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannel() {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.site_notifications_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
    }

    /** The reader swiped one away: its page hears that it closed. */
    class Dismissed : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            notificationIn(intent)?.dismiss()
        }
    }

    companion object {
        private const val CHANNEL = "site_notifications"
        private const val ID = 120
        private const val OPEN = "de.kjell.zencompanion.action.SITE_NOTIFICATION"
        private const val NOTIFICATION = "notification"
        private const val BUTTON = "button"

        private fun notificationIn(intent: Intent): WebNotification? =
            IntentCompat.getParcelableExtra(intent, NOTIFICATION, WebNotification::class.java)

        /** The page whose notification was tapped, or its site, after it heard of it; null for any other intent. */
        fun opened(context: Context, intent: Intent?): String? {
            if (intent?.action != OPEN) return null
            val notification = notificationIn(intent) ?: return null
            // A button does not take its notification down by itself.
            NotificationManagerCompat.from(context).cancel(notification.tag, ID)
            val button = intent.getStringExtra(BUTTON)
            if (button == null) notification.click() else notification.click(button)
            // The page hears that it is gone, too.
            notification.dismiss()
            return notification.source ?: notification.origin
        }
    }
}
