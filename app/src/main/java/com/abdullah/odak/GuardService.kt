package com.abdullah.odak

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import java.time.LocalDate

/**
 * Odak bekçisi: odak sırasında izinli olmayan uygulamaları kapatır,
 * eğlence uygulamalarında kazanılmış süreyi düşer, ayarları veli şifresiyle korur.
 */
class GuardService : AccessibilityService() {

    private val h = Handler(Looper.getMainLooper())
    private var funPkg: String? = null
    private var funLast = 0L
    private var lastBlock = 0L
    private var lastPenalty = 0L
    private var homes: Set<String> = emptySet()

    private val tick = object : Runnable {
        override fun run() {
            charge()
            if (funPkg != null) h.postDelayed(this, 15000)
        }
    }

    private val syncTick = object : Runnable {
        override fun run() {
            val ctx = this@GuardService
            Thread {
                try {
                    if (Net.syncNow()) CheckJob.check(ctx)
                } catch (e: Exception) {
                }
            }.start()
            h.postDelayed(this, 60_000L)
        }
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            Store.init(c)
            if (Store.parentFree) {
                Store.parentFree = false
                Store.log("Ekran kapandı, veli serbest modu bitti")
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Store.init(this)
        try {
            val f = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenOff, f, Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(screenOff, f)
        } catch (e: Exception) {
        }
        h.removeCallbacks(syncTick)
        h.post(syncTick)
        homes = launchers()
        if (Store.guardOffAt > 0L) {
            Store.log("Koruma yeniden açıldı")
            Store.guardOffAt = 0L
        }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        Store.init(this)
        // Kilit sadece Abdullah'ın telefonunda ve kurulum bittiyse çalışır
        if (!Store.lockEnabled()) {
            stopFun()
            return
        }

        if (pkg == packageName) {
            stopFun()
            return
        }
        if (pkg in IGNORE || pkg.contains("inputmethod") || pkg.contains("honeyboard") || pkg.contains("keyboard")) return
        if (pkg != funPkg) stopFun()

        // Veli serbest modu: ekran kapanana kadar hiçbir şey engellenmez, süre düşülmez
        if (Store.parentFree) {
            stopFun()
            return
        }

        val now = System.currentTimeMillis()

        if (pkg in PROTECTED && now > Store.settingsUntil) {
            block("ayar")
            return
        }

        if (Store.lockActive()) {
            if (allowedInFocus(pkg)) return
            if (now - lastPenalty > 60000L) {
                lastPenalty = now
                Store.balanceSec = Store.balanceSec - 300L
                Store.addEscape(LocalDate.now())
                Store.log("Odak sırasında " + appName(pkg) + " açılmaya çalışıldı")
                Net.escape("odak sırasında " + appName(pkg) + " açmaya çalıştı")
                Net.sync()
            }
            block("odak")
            return
        }

        if (pkg in Store.funApps) {
            if (Store.balanceSec > 0L) Store.graceUsed = false
            if (Store.balanceSec <= 0L && !graceOk(pkg, now)) {
                block("bakiye")
                return
            }
            if (funPkg == null) {
                funPkg = pkg
                funLast = now
                h.postDelayed(tick, 15000)
            }
        }
    }

    private fun allowedInFocus(pkg: String): Boolean {
        if (pkg in PHONE || pkg in CALC) return true
        if (pkg in Store.extraAllowed) return true
        if (Store.focusKind == "ilerlet" && pkg in BROWSERS) return true
        return false
    }

    private fun charge() {
        val pkg = funPkg ?: return
        val now = System.currentTimeMillis()
        Store.balanceSec = Store.balanceSec - (now - funLast) / 1000L
        funLast = now
        if (Store.balanceSec <= 0L) {
            if (graceOk(pkg, now)) {
                val left = Store.graceUntil - now
                if (left in 1L..120_000L && !warned) {
                    warned = true
                    ReminderReceiver.notify(this, 3, "Ek süren bitmek üzere", "2 dakika içinde maçı bitir, sonra eFootball kapanacak.")
                }
                return
            }
            funPkg = null
            h.removeCallbacks(tick)
            Store.log(if (Store.balanceSec < 0L) "Ek süre bitti, eFootball kapatıldı (borç ${Store.balanceText()})" else "Kazanılmış telefon süresi bitti")
            block("bakiye")
        }
    }

    private var warned = false

    /** Süre bitince sadece eFootball için 10 dakikalık ek süre. Oynanan dakikalar eksiye yazılır. */
    private fun graceOk(pkg: String, now: Long): Boolean {
        if (!isGraceApp(pkg)) return false
        if (Store.graceUntil > now) return true
        if (Store.graceUsed) return false
        Store.graceUsed = true
        Store.graceUntil = now + 10 * 60_000L
        warned = false
        Store.log("Süre bitti, eFootball için 10 dk ek süre başladı")
        ReminderReceiver.notify(this, 3, "Telefon süren bitti", "eFootball için 10 dakika ek süren var. Bu süre eksiye yazılır, sonraki kazancından düşülür.")
        return true
    }

    private fun isGraceApp(pkg: String): Boolean {
        if (pkg in GRACE) return true
        return appName(pkg).lowercase().replace(" ", "").contains("efootball")
    }

    private fun stopFun() {
        if (funPkg != null) {
            charge()
            funPkg = null
            h.removeCallbacks(tick)
        }
    }

    private fun block(mode: String) {
        val now = System.currentTimeMillis()
        if (now - lastBlock < 700L) return
        lastBlock = now
        val i = Intent(this, BlockActivity::class.java)
        i.putExtra("mode", mode)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(i)
    }

    private fun appName(pkg: String): String = try {
        val ai = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(ai).toString()
    } catch (e: Exception) {
        pkg
    }

    private fun launchers(): Set<String> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }.toSet()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        try { unregisterReceiver(screenOff) } catch (e: Exception) {}
        super.onDestroy()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Store.init(this)
        Store.guardOffAt = System.currentTimeMillis()
        Store.log("Koruma kapatıldı")
        return super.onUnbind(intent)
    }

    companion object {
        val IGNORE = setOf("com.android.systemui", "android")

        /** eFootball paket adları. */
        val GRACE = setOf("jp.konami.pesam", "jp.konami.pes2019", "jp.konami.efootball")

        val PHONE = setOf(
            "com.samsung.android.dialer", "com.samsung.android.incallui",
            "com.android.server.telecom", "com.android.phone", "com.google.android.dialer",
            "com.android.dialer", "com.android.incallui", "com.samsung.android.app.telephonyui",
            "com.android.emergency", "com.samsung.android.emergency", "com.google.android.apps.safetyhub"
        )

        val CALC = setOf(
            "com.sec.android.app.popupcalculator", "com.google.android.calculator", "com.android.calculator2"
        )

        val BROWSERS = setOf(
            "com.android.chrome", "com.sec.android.app.sbrowser", "org.mozilla.firefox",
            "com.microsoft.emmx", "com.opera.browser"
        )

        val PROTECTED = setOf(
            "com.android.settings", "com.samsung.android.settings",
            "com.google.android.packageinstaller", "com.android.packageinstaller",
            "com.samsung.android.packageinstaller", "com.samsung.android.lool",
            "com.samsung.android.forest", "com.google.android.apps.wellbeing"
        )

        fun isOn(ctx: Context): Boolean {
            val list = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val cn = ComponentName(ctx, GuardService::class.java)
            return list.split(":").any {
                it.equals(cn.flattenToString(), true) || it.equals(cn.flattenToShortString(), true)
            }
        }
    }
}
