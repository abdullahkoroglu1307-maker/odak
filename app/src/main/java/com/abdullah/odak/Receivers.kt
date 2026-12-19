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
        if (intent.action == ACTION_SHARED) {
            val id = intent.getStringExtra("id") ?: ""
            val soon = intent.getBooleanExtra("soon", false)
            val p = Shared.find(id)
            if (p != null && p.status == "onay") {
                val label = Plan.short(p.subj) + (if (p.topic.isNotBlank()) " · " + p.topic else "")
                if (soon) notify(context, 26, "5 dakika sonra ortak periyot", "$label, saat ${p.time}. Hazırlan!", "together")
                else notify(context, 27, "Ortak periyot başladı", "$label. Birlikte ekranından başlat ya da katıl.", "together")
            }
            return
        }
        if (intent.action == ACTION_POLL || intent.action == ACTION_ESCAPE) {
            val pending = goAsync()
            val action = intent.action
            Thread {
                try {
                    if (action == ACTION_ESCAPE) checkEscape(context)
                    if (Net.syncNow()) CheckJob.check(context)
                } catch (e: Exception) {
                }
                if (action == ACTION_POLL) setPoll(context)
                pending.finish()
            }.start()
            return
        }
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
        const val ACTION_POLL = "com.abdullah.odak.POLL"
        const val ACTION_ESCAPE = "com.abdullah.odak.ESCAPE"
        const val ACTION_SHARED = "com.abdullah.odak.SHARED"

        /** Hatırlatmaları kurar. Biri başarısız olursa uygulama kapanmasın. */
        fun schedule(ctx: Context) {
            try { set(ctx, ACTION_PLAN, 10, LocalTime.of(16, 55)) } catch (e: Exception) {}
            try { set(ctx, ACTION_ILERLET, 11, LocalTime.of(18, 55)) } catch (e: Exception) {}
            try { CheckJob.schedule(ctx) } catch (e: Exception) {}
            try { setPoll(ctx) } catch (e: Exception) {}
        }

        /** Birkaç dakikada bir arka planda yeni mesaj ve "çalışmaya başladı" bildirimlerine bakar. */
        fun setPoll(ctx: Context) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val i = Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_POLL)
            val pi = PendingIntent.getBroadcast(ctx, 12, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 4 * 60_000L, pi)
        }

        /** Odak sırasında uygulamadan çıkılınca 1 dakika sonra kontrol. */
        fun setEscapeCheck(ctx: Context) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val i = Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_ESCAPE)
            val pi = PendingIntent.getBroadcast(ctx, 13, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 65_000L, pi)
        }

        /** Hâlâ odak dışında ve ekran açıksa karşı tarafa bildir. Telefon görüşmesi sayılmaz. */
        fun checkEscape(ctx: Context) {
            val left = Store.leftAt
            if (left == 0L || !Store.focusRunning() || Store.parentFree) return
            if (System.currentTimeMillis() - left < 55_000L) return
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            if (!pm.isInteractive) return
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            if (am.mode == android.media.AudioManager.MODE_IN_CALL || am.mode == android.media.AudioManager.MODE_IN_COMMUNICATION) return
            Net.escape("odak sırasında uygulamadan çıktı, 1 dakikadır başka bir şeyle uğraşıyor")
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
            var start = ""
            var esc = ""
            var five = false
            var maxId = Store.notifiedMsgId
            for (i in 0 until msgs.length()) {
                val m = msgs.getJSONObject(i)
                val id = m.optLong("id")
                if (id <= Store.notifiedMsgId || id == Long.MAX_VALUE) continue
                if (id > maxId) maxId = id
                if (m.optString("from") == Store.me) continue
                when (m.optString("kind")) {
                    "text" -> { count++; last = m.optString("text") }
                    "start" -> start = m.optString("text")
                    "escape" -> esc = m.optString("text")
                    "nudge" -> five = true
                    "propose" -> ReminderReceiver.notify(ctx, 24, "${Store.partnerName} ortak periyot önerdi", m.optString("text") + ". Onaylamak için dokun.", "together")
                    "plan" -> ReminderReceiver.notify(ctx, 25, "Ortak periyot", Store.partnerName + " " + m.optString("text"), "together")
                }
            }
            Store.notifiedMsgId = maxId
            val p = Store.partnerName
            if (count > 0) ReminderReceiver.notify(ctx, 20, if (count == 1) p else "$p: $count yeni mesaj", last, "chat")
            if (start.isNotBlank()) ReminderReceiver.notify(ctx, 21, "$p çalışmaya başladı", "$p $start. Sen de çalış!", "together")
            if (esc.isNotBlank()) ReminderReceiver.notify(ctx, 22, "$p odaktan kaçtı", "$p $esc. Bir mesajla geri çağır.", "chat")
            if (five) ReminderReceiver.notify(ctx, 23, "$p sana beşlik çaktı", "Hadi, birlikte devam!", "chat")
            Shared.scheduleAlarms(ctx)
        }

        class Room(val start: Long, val end: Long, val by: String, val min: Int, val subj: String, val topic: String, val plan: String)

        fun roomInfo(): Room? {
            val s = Store.srvStr("room")
            if (s.isBlank()) return null
            return try {
                val o = org.json.JSONObject(s)
                Room(o.optLong("start"), o.optLong("end"), o.optString("by"), o.optInt("min", 25),
                    o.optString("subj"), o.optString("topic"), o.optString("plan"))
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

/** Ortak periyot: biri önerir, diğeri onaylarsa o saatte aynı ders ve konuya birlikte çalışılır. */
class SharedPlan(
    val id: String, val by: String, val date: String, val time: String, val min: Int,
    val subj: String, val topic: String, val status: String
) {
    val key: String get() = "ortak_${id}_$date"

    fun startMs(): Long = try {
        java.time.LocalDateTime.of(java.time.LocalDate.parse(date), java.time.LocalTime.parse(time))
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    } catch (e: Exception) {
        0L
    }

    fun endMs(): Long = startMs() + min * 60_000L

    fun toJson(): org.json.JSONObject = org.json.JSONObject()
        .put("id", id).put("by", by).put("date", date).put("time", time).put("min", min)
        .put("subj", subj).put("topic", topic).put("status", status)

    fun with(status: String) = SharedPlan(id, by, date, time, min, subj, topic, status)
}

object Shared {
    fun all(): List<SharedPlan> {
        val out = mutableListOf<SharedPlan>()
        val srv = Store.srv
        val keys = srv.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (!k.startsWith("ortak_")) continue
            try {
                val o = org.json.JSONObject(srv.optJSONObject(k)?.optString("v") ?: continue)
                out.add(
                    SharedPlan(
                        o.optString("id"), o.optString("by"), o.optString("date"), o.optString("time"),
                        o.optInt("min", 25), o.optString("subj"), o.optString("topic"), o.optString("status", "bekliyor")
                    )
                )
            } catch (e: Exception) {
            }
        }
        return out.sortedBy { it.startMs() }
    }

    /** Henüz bitmemiş, reddedilmemiş periyotlar. */
    fun upcoming(): List<SharedPlan> {
        val now = System.currentTimeMillis()
        return all().filter { it.status != "red" && it.endMs() > now }
    }

    fun find(id: String): SharedPlan? = all().firstOrNull { it.id == id }

    /** Sunucuya yazar ve ekranda hemen görünsün diye yerel kopyayı da günceller. */
    fun save(p: SharedPlan) {
        Net.set(p.key, p.toJson().toString())
        val srv = Store.srv
        srv.put(p.key, org.json.JSONObject().put("y", "s").put("v", p.toJson().toString()))
        Store.srv = srv
    }

    /** Onaylı periyotlar için 5 dk önce ve başlangıçta hatırlatma kurar. */
    fun scheduleAlarms(ctx: android.content.Context) {
        val am = ctx.getSystemService(android.content.Context.ALARM_SERVICE) as android.app.AlarmManager
        val now = System.currentTimeMillis()
        for (p in all()) {
            if (p.status != "onay") continue
            val start = p.startMs()
            if (start <= now || start - now > 3 * 86400_000L) continue
            val base = (p.id.hashCode() and 0x0FFFFFFF) * 2
            for ((soon, at) in listOf(true to start - 5 * 60_000L, false to start)) {
                if (at <= now) continue
                val i = android.content.Intent(ctx, ReminderReceiver::class.java)
                    .setAction(ReminderReceiver.ACTION_SHARED).putExtra("id", p.id).putExtra("soon", soon)
                val pi = android.app.PendingIntent.getBroadcast(
                    ctx, base + (if (soon) 0 else 1), i,
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                )
                am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi)
            }
        }
    }
}
