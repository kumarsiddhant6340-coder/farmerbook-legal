package `in`.farmerbook.app.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import `in`.farmerbook.app.R
import `in`.farmerbook.app.domain.StockBalance
import `in`.farmerbook.app.domain.StockHealth

/**
 * Low-stock alert notification helper.
 * Strictly opt-in (default OFF in AppPreferences) and guarded by POST_NOTIFICATIONS on Android 13+.
 */
object LowStockNotifier {

    private const val CHANNEL_ID = "farmerbook_stock_alerts"
    private const val NOTIFICATION_ID = 5001

    fun hasPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannel(context: Context) {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (mgr.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_stock),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        mgr.createNotificationChannel(channel)
    }

    fun notifyIfNeeded(
        context: Context,
        enabledByUser: Boolean,
        balances: List<StockBalance>,
    ) {
        if (!enabledByUser) return
        if (!hasPermission(context)) return

        val lowItems = balances.filter { it.health == StockHealth.KHATAM || it.health == StockHealth.KAM }
        if (lowItems.isEmpty()) {
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
            return
        }

        ensureChannel(context)
        val previewNames = lowItems.take(3).joinToString(", ") { "${it.naamDisplay} (${it.farmDisplay})" }
        val suffix = if (lowItems.size > 3) " +${lowItems.size - 3}" else ""
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notif_low_stock_title))
            .setContentText(context.getString(R.string.notif_low_stock_body, lowItems.size, previewNames + suffix))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}
