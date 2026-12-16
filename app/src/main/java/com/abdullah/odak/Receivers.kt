package com.abdullah.odak

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Cihaz yöneticisi: uygulamanın şifresiz silinmesini engeller. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Odak'ı kapatmak için veli izni gerekir."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        Store.init(context)
        Store.log("Cihaz yöneticisi kapatıldı")
    }
}

/** Günlük hatırlatmalar: 16:55 program, 18:55 ilerlet dersi. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        when (intent.action) {
            ACTION_PLAN -> {
                val dow = LocalDate.now().dayOfWeek.value
                val body = when {
                    Plan.needsEntry(dow) -> "17:00'de başlıyoruz. Önce bugün işlenen konuları ve ödevleri gir."
                    dow == 6 -> "Bugün eksik kapatma günü. Haftadan kalanlar seni bekliyor."
                    else -> "Bugün hafif gün: 2 kısa blok ve yarına hazırlık."
                }
                notify(context, 1, "Çalışma saati yaklaşıyor", body)
            }
            ACTION_ILERLET -> {
                if (Plan.isIlerletDay(LocalDate.now().dayOfWeek.value)) {
                    notify(context, 2, "ilerlet.com dersi 19:00'da", "Dersi uygulamadan başlat, katılım süre kazandırır.")
                }
            }
        }
        schedule(context)
    }

    companion object {
        const val ACTION_PLAN = "com.abdullah.odak.PLAN"
        const val ACTION_ILERLET = "com.abdullah.odak.ILERLET"

        fun schedule(ctx: Context) {
            set(ctx, ACTION_PLAN, 10, LocalTime.of(16, 55))
            set(ctx, ACTION_ILERLET, 11, LocalTime.of(18, 55))
        }

        private fun set(ctx: Context, action: String, code: Int, at: LocalTime) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val i = Intent(ctx, ReminderReceiver::class.java).setAction(action)
            val pi = PendingIntent.getBroadcast(
                ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            var t = LocalDateTime.of(LocalDate.now(), at)
            if (!t.isAfter(LocalDateTime.now())) t = t.plusDays(1)
            val ms = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
        }

        fun notify(ctx: Context, id: Int, title: String, body: String) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel("odak", "Odak hatırlatmaları", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val open = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val n = Notification.Builder(ctx, "odak")
                .setSmallIcon(R.drawable.ic_odak)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                nm.notify(id, n)
            } catch (e: SecurityException) {
                // Bildirim izni verilmemiş
            }
        }
    }
}
