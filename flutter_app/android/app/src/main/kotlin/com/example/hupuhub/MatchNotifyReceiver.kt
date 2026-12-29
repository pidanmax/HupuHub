package com.example.hupuhub

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/// 比赛提醒本地通知接收器：AlarmManager 到点触发，只显示
/// 开赛/完赛提醒，不推新闻广告。
class MatchNotifyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "比赛提醒"
        val body = intent.getStringExtra("body") ?: return
        val id = intent.getIntExtra("id", body.hashCode())
        show(context, id, title, body)
    }

    companion object {
        const val CHANNEL_ID = "match_reminder"

        fun show(context: Context, id: Int, title: String, body: String) {
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "比赛提醒",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "只推主队开赛与完赛比分，不推新闻广告"
                    }
                )
            }
            val open = PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            try {
                manager.notify(id, notification)
            } catch (_: SecurityException) {
                // 未授权通知权限时静默放弃，设置页有申请引导
            }
        }
    }
}
