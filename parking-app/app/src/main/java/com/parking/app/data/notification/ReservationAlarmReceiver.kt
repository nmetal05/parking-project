package com.parking.app.data.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReservationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val reservationId = intent.getLongExtra("reservation_id", 0)
        val lotName = intent.getStringExtra("lot_name") ?: ""
        val spotLabel = intent.getStringExtra("spot_label") ?: ""
        if (reservationId != 0L) {
            NotificationHelper.showExpiryNotification(ctx, reservationId, lotName, spotLabel)
        }
    }

    companion object {
        private const val WARNING_MINUTES = 13L // 13 min after reservation = 2 min before expiry

        fun schedule(ctx: Context, reservationId: Long, lotName: String, spotLabel: String, startTimeUtc: String) {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val startMs = try {
                sdf.parse(startTimeUtc)?.time ?: return
            } catch (_: Exception) { return }

            val triggerMs = startMs + WARNING_MINUTES * 60 * 1000
            if (triggerMs <= System.currentTimeMillis()) return

            val intent = Intent(ctx, ReservationAlarmReceiver::class.java).apply {
                putExtra("reservation_id", reservationId)
                putExtra("lot_name", lotName)
                putExtra("spot_label", spotLabel)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                ctx, reservationId.toInt(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.set(AlarmManager.RTC_WAKEUP, triggerMs, pendingIntent)
        }

        fun cancel(ctx: Context, reservationId: Long) {
            val intent = Intent(ctx, ReservationAlarmReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                ctx, reservationId.toInt(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }
}
