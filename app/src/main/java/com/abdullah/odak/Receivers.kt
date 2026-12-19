package com.abdullah.odak

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DeviceAdminReceiver
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Günlük hatırlatmalar ve açılışta görev kurulumu. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        when (intent.action) {
            ACTION_PLAN -> {
                val dow = LocalDate.now().dayOfWeek.value
                val body = when {
                    Plan.needsEntry(dow) -> "17:00'de başlıyoruz. Önce bugün işlenen konuları gir, ${Store.partnerName} ile odak odasına girin."
                    dow == 6 -> "Bugün eksik kapatma günü. Birlikte bir odak turu yapın."
                    else -> "Bugün hafif gün: kısa bir ortak odak turu yeter."
                }
                notify(context, 1, "Çalışma saati yaklaşıyor", body)
            }
            ACTION_ILERLET -> {
                if (Plan.isIlerletDay(LocalDate.now().dayOfWeek.value)) {
                    notify(context, 2, "ilerlet.com dersi 19:00'da", "Dersi uygulamadan başlatabilirsin.")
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
            CheckJob.schedule(ctx)
        }

        private fun set(ctx: Context, action: String, code: Int, at: LocalTime) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val i = Intent(ctx, ReminderReceiver::class.java).setAction(action)
            val pi = PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            var t = LocalDateTime.of(LocalDate.now(), at)
            if (!t.isAfter(LocalDateTime.now())) t = t.plusDays(1)
            val ms = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
        }

        fun notify(ctx: Context, id: Int, title: String, body: String, tab: String = "") {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel("odak", "Odak", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(
                ctx, id, Intent(ctx, MainActivity::class.java).putExtra("tab", tab),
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
            }
        }
    }
}

/** 15 dakikada bir yeni mesaj, soru ve oda daveti var mı diye bakar. */
class CheckJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Store.init(this)
        Thread {
            try {
                if (Net.syncNow()) check(this)
            } catch (e: Exception) {
            }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = true

    companion object {
        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (js.getPendingJob(7) != null) return
            val job = JobInfo.Builder(7, ComponentName(ctx, CheckJob::class.java))
                .setPeriodic(15 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
            js.schedule(job)
        }

        /** Uygulama kapalıyken gelenleri bildirir. */
        fun check(ctx: Context) {
            val msgs = Store.msgs
            var count = 0
            var last = ""
            var maxId = Store.notifiedMsgId
            for (i in 0 until msgs.length()) {
                val m = msgs.getJSONObject(i)
                val id = m.optLong("id")
                if (id <= Store.notifiedMsgId) continue
                if (id > maxId) maxId = id
                if (m.optString("from") == Store.me) continue
                count++
                last = if (m.optString("kind") == "system") Store.partnerName + " " + m.optString("text") else m.optString("text")
            }
            Store.notifiedMsgId = maxId
            if (count > 0) {
                ReminderReceiver.notify(ctx, 20, if (count == 1) Store.partnerName else "${Store.partnerName}: $count yeni mesaj", last, "chat")
            }
            val room = roomInfo()
            if (room != null && room.by != Store.me && room.end > Store.now() && room.start > Store.notifiedRoom) {
                Store.notifiedRoom = room.start
                ReminderReceiver.notify(ctx, 21, "Odak odası açıldı", "${Store.partnerName} ortak odak başlattı. Sen de katıl.", "together")
            }
        }

        class Room(val start: Long, val end: Long, val by: String, val min: Int)

        fun roomInfo(): Room? {
            val s = Store.srvStr("room")
            if (s.isBlank()) return null
            return try {
                val o = org.json.JSONObject(s)
                Room(o.optLong("start"), o.optLong("end"), o.optString("by"), o.optInt("min", 25))
            } catch (e: Exception) {
                null
            }
        }
    }
}

/** Cihaz yöneticisi: Abdullah'ın telefonunda uygulamanın şifresiz silinmesini engeller. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Odak'ı kapatmak için veli izni gerekir."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        Store.init(context)
        Store.log("Cihaz yöneticisi kapatıldı")
    }
}
