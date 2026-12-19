package com.abdullah.odak

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.net.Uri
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity : Activity() {

    private lateinit var u: Ui
    private lateinit var root: FrameLayout
    private var screen = "home"
    private val h = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null
    private var chatList: LinearLayout? = null
    private var chatScroll: ScrollView? = null
    private var pickedImage: String = ""
    private var askSubj = 0
    private var askText = ""
    private var askCorrect = "A"
    private var lastContent: LinearLayout? = null
    private var shownMsgId = 0L
    private var partnerLabel: TextView? = null
    private var pickerMode = "fun"
    private var parentOk = false

    private fun askPin(onOk: () -> Unit) = Auth.parent(this, u, onOk)

    private val today: LocalDate get() = LocalDate.now()

    private val poll = object : Runnable {
        override fun run() {
            Net.sync()
            h.postDelayed(this, if (screen == "chat" || screen == "together" || screen == "focus") 4000L else 15000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installCrashReporter()
        super.onCreate(savedInstanceState)
        Store.init(this)
        if (showLastCrash()) return
        u = Ui(this)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG
        root = FrameLayout(this)
        root.setBackgroundColor(C.BG)
        setContentView(root)
        ReminderReceiver.schedule(this)
        openTab(intent)
    }

    /** Çökme olursa ayrıntıyı dosyaya yazar; bir sonraki açılışta gösterilir. */
    private fun installCrashReporter() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        val file = java.io.File(filesDir, "son_hata.txt")
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = java.io.StringWriter()
                e.printStackTrace(java.io.PrintWriter(sw))
                file.writeText("Sürüm ${packageManager.getPackageInfo(packageName, 0).versionName}\n" + sw.toString().take(6000))
            } catch (x: Exception) {
            }
            prev?.uncaughtException(t, e)
        }
    }

    private fun showLastCrash(): Boolean {
        val file = java.io.File(filesDir, "son_hata.txt")
        if (!file.exists()) return false
        val text = try { file.readText() } catch (e: Exception) { "" }
        file.delete()
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(40, 60, 40, 40)
        val title = TextView(this)
        title.text = "Odak son açılışta kapandı. Bu ekranın görüntüsünü gönder, düzelteyim."
        title.textSize = 18f
        title.setTextColor(android.graphics.Color.WHITE)
        col.addView(title)
        val body = TextView(this)
        body.text = text
        body.textSize = 11f
        body.setTextIsSelectable(true)
        body.setTextColor(android.graphics.Color.LTGRAY)
        body.setPadding(0, 30, 0, 30)
        col.addView(body)
        val copy = android.widget.Button(this)
        copy.text = "Hatayı kopyala"
        copy.setOnClickListener {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Odak hata", text))
            Toast.makeText(this, "Kopyalandı", Toast.LENGTH_SHORT).show()
        }
        col.addView(copy)
        val go = android.widget.Button(this)
        go.text = "Uygulamayı yine de aç"
        go.setOnClickListener { recreate() }
        col.addView(go)
        sv.addView(col)
        sv.setBackgroundColor(android.graphics.Color.parseColor("#15131E"))
        setContentView(sv)
        crashShown = true
        return true
    }

    private var crashShown = false

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        openTab(intent)
        route()
    }

    private fun openTab(i: Intent?) {
        val t = i?.getStringExtra("tab") ?: ""
        if (t.isNotBlank()) screen = t
    }

    override fun onResume() {
        super.onResume()
        if (crashShown) return
        Net.onUpdate = { onSynced() }
        route()
        h.removeCallbacks(poll)
        h.post(poll)
    }

    override fun onStart() {
        super.onStart()
        if (crashShown) return
        val left = Store.leftAt
        if (left > 0L) {
            Store.leftAt = 0L
            val away = System.currentTimeMillis() - left
            if (Store.focusRunning() && away > 60_000L && Store.lastEscapeMsg < left) {
                Net.escape("odak sırasında ${away / 60_000L} dakika uygulamadan çıktı")
                Net.sync()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (Store.focusRunning() && !isChangingConfigurations && !Store.parentFree) {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            // Ekran kapatıldıysa (telefon ters çevrildi) kaçış sayılmaz
            if (pm.isInteractive) {
                Store.leftAt = System.currentTimeMillis()
                ReminderReceiver.setEscapeCheck(this)
            }
        }
    }

    override fun onPause() {
        stopTicker()
        h.removeCallbacks(poll)
        Net.onUpdate = null
        super.onPause()
    }

    private fun onSynced() {
        checkNudge()
        Shared.scheduleAlarms(this)
        when (screen) {
            "chat" -> fillChat()
            "focus" -> {
                fillChat(limit = 8)
                partnerLabel?.let { it.text = partnerFocusText() }
            }
            "home", "together", "questions", "program" -> if (!Store.inFocus) show(screen, false)
        }
    }

    /** Karşı taraf beşlik çaktıysa konfeti ve titreşim. */
    private fun checkNudge() {
        val m = Store.msgs
        var newest = Store.lastNudge
        var hit = false
        for (i in 0 until m.length()) {
            val o = m.getJSONObject(i)
            val id = o.optLong("id")
            if (o.optString("kind") == "nudge" && id > Store.lastNudge && id != Long.MAX_VALUE) {
                if (id > newest) newest = id
                if (o.optString("from") == Store.partner) hit = true
            }
        }
        if (newest > Store.lastNudge) Store.lastNudge = newest
        // Uygulama açıkken "çalışmaya başladı" ve "kaçtı" haberleri
        var maxId = Store.notifiedMsgId
        for (i in 0 until m.length()) {
            val o = m.getJSONObject(i)
            val id = o.optLong("id")
            if (id <= Store.notifiedMsgId || id == Long.MAX_VALUE) continue
            if (id > maxId) maxId = id
            if (o.optString("from") != Store.partner) continue
            when (o.optString("kind")) {
                "start" -> liveBanner("${Store.partnerName} ${o.optString("text")}. Sen de çalış!", C.of(Store.partner))
                "escape" -> liveBanner("${Store.partnerName} ${o.optString("text")}.", C.ORANGE)
                "propose", "plan" -> liveBanner("${Store.partnerName} ${o.optString("text")}", C.LILAC)
            }
        }
        Store.notifiedMsgId = maxId
        if (hit) {
            confetti()
            vibrate()
            toast("${Store.partnerName} sana beşlik çaktı")
        }
    }

    /** Ekranın üstünde kayarak gelen kısa haber şeridi. */
    private fun liveBanner(text: String, color: Int) {
        val t = u.text(text, 14, C.BG, true)
        t.background = u.shape(color, 14)
        t.setPadding(u.dp(16), u.dp(12), u.dp(16), u.dp(12))
        t.gravity = Gravity.CENTER
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = u.dp(16)
        lp.rightMargin = u.dp(16)
        lp.topMargin = u.dp(16)
        root.addView(t, lp)
        t.translationY = -u.dp(120).toFloat()
        t.animate().translationY(0f).setDuration(380).setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).start()
        h.postDelayed({
            t.animate().translationY(-u.dp(140).toFloat()).alpha(0f).setDuration(300).withEndAction { root.removeView(t) }.start()
        }, 4200)
        vibrate()
    }

    private fun confetti() {
        val cv = ConfettiView(this)
        root.addView(cv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        cv.burst { root.removeView(cv) }
    }

    private fun vibrate() {
        try {
            val v = getSystemService(VIBRATOR_SERVICE) as android.os.Vibrator
            v.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 60, 80, 90), -1))
        } catch (e: Exception) {
        }
    }

    private fun sendNudge() {
        Net.message("beşlik çaktı", "nudge")
        confetti()
        Net.sync()
    }

    private fun route() {
        if (!Store.setupDone) { show("setup"); return }
        if (Store.lockEnabled() && !GuardService.isOn(this)) { show("guardoff"); return }
        if (screen == "guardoff") screen = "home"
        if ((screen == "parent" || screen == "picker") && !parentOk) screen = "home"
        if (Store.inFocus) { show(if (Store.focusRunning()) "focus" else "finished"); return }
        if (screen in setOf("setup", "focus", "finished")) screen = "home"
        show(screen)
    }

    private fun show(name: String, anim: Boolean = true) {
        stopTicker()
        screen = name
        chatList = null
        chatScroll = null
        partnerLabel = null
        lastContent = null
        if (anim) shownMsgId = Long.MAX_VALUE
        root.removeAllViews()
        val v: View = when (name) {
            "setup" -> setupScreen()
            "entry" -> entryScreen()
            "plan" -> planScreen()
            "focus" -> focusScreen()
            "finished" -> finishedScreen()
            "together" -> togetherScreen()
            "chat" -> chatScreen()
            "questions" -> questionsScreen()
            "askq" -> askScreen()
            "program" -> programScreen()
            "lock" -> lockSetupScreen()
            "parent" -> parentScreen()
            "picker" -> pickerScreen()
            "guardoff" -> guardOffScreen()
            "robot" -> robotScreen()
            "propose" -> proposeScreen()
            else -> homeScreen()
        }
        root.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val content = lastContent
        if (anim && content != null) {
            for (i in 0 until content.childCount) u.popIn(content.getChildAt(i), minOf(i, 10) * 45L)
        }
    }

    // ---------- Ortak yerleşim ----------

    private fun page(content: LinearLayout, nav: String? = null, bottom: View? = null): View {
        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(this)
        sv.isFillViewport = true
        content.setPadding(u.dp(20), u.dp(24), u.dp(20), u.dp(28))
        sv.addView(content)
        outer.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (bottom != null) outer.addView(bottom)
        if (nav != null) outer.addView(navBar(nav))
        if (content.tag == "chat") chatScroll = sv
        lastContent = content
        return outer
    }

    private fun unread(): Int {
        val m = Store.msgs
        var n = 0
        for (i in 0 until m.length()) {
            val o = m.getJSONObject(i)
            if (o.optLong("id") > Store.readMsgId && o.optString("from") != Store.me && o.optString("kind") == "text") n++
        }
        return n
    }

    private fun pendingQuestions(): Int {
        val q = Store.qs
        var n = 0
        for (i in 0 until q.length()) {
            val o = q.getJSONObject(i)
            if (o.optString("from") == Store.partner && o.optString("answer").isBlank()) n++
        }
        return n
    }

    private fun navBar(active: String): View {
        val bar = u.row()
        bar.setBackgroundColor(C.BG)
        bar.setPadding(u.dp(4), u.dp(4), u.dp(4), u.dp(8))
        val un = unread()
        val pq = pendingQuestions()
        val items = listOf(
            "home" to "Bugün",
            "together" to "Birlikte",
            "chat" to (if (un > 0) "Sohbet ($un)" else "Sohbet"),
            "questions" to (if (pq > 0) "Sorular ($pq)" else "Sorular"),
            "program" to "Program"
        )
        for ((key, label) in items) {
            val t = u.text(label, 12, if (key == active) C.LIME else C.MUTED, key == active)
            t.gravity = Gravity.CENTER
            t.minHeight = u.dp(48)
            t.setOnClickListener { show(key) }
            bar.side(t)
        }
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        val line = View(this)
        line.setBackgroundColor(C.TRACK)
        wrap.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        wrap.addView(bar)
        return wrap
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun mmss(ms: Long): String {
        val s = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Plan.TR, "%02d:%02d", s / 60, s % 60)
    }

    private fun partnerToday(): JSONObject? {
        val s = Store.srvStr("u_${Store.partner}_today")
        if (s.isBlank()) return null
        return try {
            val o = JSONObject(s)
            if (o.optString("date") == Store.key(today)) o else null
        } catch (e: Exception) {
            null
        }
    }

    /** Partnerin odak durumu: bilgisayarda odaktaysa onu, değilse telefondakini döner. */
    private fun partnerFocusObj(p: JSONObject?): JSONObject? {
        val pcs = Store.srvStr("u_${Store.partner}_pcfocus")
        if (pcs.isNotBlank()) {
            try {
                val o = JSONObject(pcs)
                if (o.optBoolean("on") && o.optLong("end") > Store.now()) return o
            } catch (e: Exception) {
            }
        }
        return p?.optJSONObject("focus")
    }

    private fun minutesOn(who: String, d: LocalDate): Long = Store.srvLong("u_${who}_min_" + Store.key(d))

    private fun togetherStreak(): Int {
        var d = today
        if (minutesOn("abdullah", d) <= 0L || minutesOn("cemre", d) <= 0L) d = d.minusDays(1)
        var n = 0
        while (n < 30 && minutesOn("abdullah", d) > 0L && minutesOn("cemre", d) > 0L) {
            n++
            d = d.minusDays(1)
        }
        return n
    }

    private fun choiceRow(options: List<Pair<String, String>>, selected: () -> String, onPick: (String) -> Unit, accent: Int = C.LIME, size: Int = 13): LinearLayout {
        val r = u.row()
        val views = mutableListOf<Pair<String, TextView>>()
        fun paint() {
            for ((k, t) in views) {
                val sel = k == selected()
                t.background = if (sel) u.shape(accent, 10) else u.shape(C.BG, 10, C.LINE, 1)
                t.setTextColor(if (sel) C.BG else C.TEXT)
            }
        }
        options.forEachIndexed { i, (k, label) ->
            val t = u.text(label, size, C.TEXT, true)
            t.gravity = Gravity.CENTER
            t.minHeight = u.dp(46)
            t.setOnClickListener { onPick(k); paint() }
            views.add(Pair(k, t))
            r.side(t, 1f, if (i == 0) 0 else 6, u)
        }
        paint()
        return r
    }

    // ---------- Bugün ----------

    private fun homeScreen(): View {
        val c = u.col()
        val dow = today.dayOfWeek.value
        var day = Store.day(today)
        if (!Plan.needsEntry(dow) && !day.entered) {
            day.entered = true
            Store.saveDay(today, day)
            Plan.build(today)
            day = Store.day(today)
        }

        val head = u.row()
        val left = u.col()
        left.put(u.text(Plan.dateTitle(today), 13, C.MUTED), 0, u)
        left.put(u.title("Selam ${Store.myName}", 28), 2, u)
        head.side(left)
        val avs = FrameLayout(this)
        avs.addView(AvatarView(this, Store.myName.take(1), C.of(Store.me), true), FrameLayout.LayoutParams(u.dp(44), u.dp(44)))
        val pa = AvatarView(this, Store.partnerName.take(1), C.of(Store.partner), isOnline())
        val plp = FrameLayout.LayoutParams(u.dp(44), u.dp(44))
        plp.leftMargin = u.dp(30)
        avs.addView(pa, plp)
        head.addView(avs, LinearLayout.LayoutParams(u.dp(76), u.dp(44)))
        c.put(head, 0, u)
        val st = togetherStreak()
        if (st > 0) {
            val chip = u.chip("$st gün birlikte çalıştınız", C.darkOf(Store.partner), C.of(Store.partner))
            c.put(chip, 10, u, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        c.put(partnerStrip(), 16, u)
        if (Store.me == "abdullah") c.put(lockCard(), 12, u)
        val todayPlans = Shared.upcoming().filter { it.date == Store.key(today) && it.status != "red" }
        for (p in todayPlans) {
            val pc = u.card(C.CARD, C.LILAC)
            pc.put(u.text(if (p.status == "onay") "Bugün ${p.time} ortak periyot" else "Bugün ${p.time} ortak periyot önerisi", 14, C.LILAC, true), 0, u)
            pc.put(u.text(planWhat(p) + " · ${p.min} dk", 14, C.TEXT), 4, u)
            pc.setOnClickListener { show("together") }
            c.put(pc, 10, u)
        }

        if (Plan.needsEntry(dow) && !day.entered) {
            val card = u.card(C.CARD, C.LIME)
            card.put(u.title("Bugün okulda ne işlendi?", 20), 0, u)
            card.put(u.text("Konuları ve ödevleri gir, programın hazırlansın. ${Store.partnerName} de ne çalıştığını görecek.", 14, C.SOFT), 6, u)
            card.put(u.button("Konuları ve ödevleri gir", C.LIME, C.BG) { show("entry") }, 14, u)
            c.put(card, 16, u)
            return page(c, "home")
        }

        val blocks = day.blocks
        val doneCount = blocks.count { it.done }
        val hr = u.row()
        hr.side(u.title("Bugünkü program", 18))
        hr.addView(u.text("$doneCount / ${blocks.size} tamam", 13, C.MUTED))
        c.put(hr, 22, u)
        if (blocks.isEmpty()) {
            c.put(u.text("Bugün için blok yok. Programına periyot ya da ödev ekleyebilirsin.", 14, C.SOFT), 8, u)
        }
        val times = Plan.times(today, blocks)
        val nextIdx = blocks.indexOfFirst { !it.done }
        blocks.forEachIndexed { i, b ->
            c.put(blockRow(times[i], Plan.title(b, day), Plan.subtitle(b, day), b.done, i == nextIdx), 8, u)
        }
        if (Plan.isIlerletDay(dow)) {
            val done = Store.ilerletDone(today)
            c.put(blockRow("19:00", "ilerlet.com dersi", if (done) "Katıldın" else "19:00–21:20", done, false, C.BLUE_DARK, C.BLUE), 8, u)
        }

        if (nextIdx >= 0) {
            val b = blocks[nextIdx]
            c.put(u.button("${Plan.short(b.subj)} odağını başlat", C.TEXT, C.BG) { startSolo(nextIdx) }, 18, u)
            c.put(u.button("${Store.partnerName} ile birlikte başlat", C.LIME, C.BG) { show("together") }, 10, u)
        } else if (blocks.isNotEmpty()) {
            val done = u.card(C.LIME_DARK)
            done.put(u.text("Bugünün tüm blokları bitti.", 15, C.LIME, true), 0, u)
            c.put(done, 18, u)
        }
        val now = LocalTime.now()
        if (Plan.isIlerletDay(dow) && !Store.ilerletDone(today) && now.isAfter(LocalTime.of(18, 30)) && now.isBefore(LocalTime.of(21, 20))) {
            c.put(u.button("ilerlet.com dersini başlat", C.BLUE, C.BG) { startIlerlet() }, 10, u)
        }
        c.put(robotBanner(), 14, u)
        c.put(u.link("Ödev ekle veya konuları düzenle", C.LIME) { show("entry") }, 6, u)
        c.put(u.link("Programımı düzenle") { show("plan") }, 0, u)
        if (Store.me == "abdullah") {
            c.put(u.link("Veli paneli") {
                if (Store.pin.isEmpty()) show("lock") else askPin { parentOk = true; show("parent") }
            }, 0, u)
        }
        c.put(u.link("Ayarlar") { show("setup") }, 0, u)
        return page(c, "home")
    }

    private fun robotBanner(): View {
        val r = u.row()
        r.background = u.shape(C.CARD, 16, C.LILAC, 1)
        r.setPadding(u.dp(12), u.dp(10), u.dp(14), u.dp(10))
        r.addView(RobotFace(this), LinearLayout.LayoutParams(u.dp(46), u.dp(46)))
        val col = u.col()
        col.setPadding(u.dp(12), 0, 0, 0)
        col.addView(u.text("Program robotu", 15, C.TEXT, true))
        col.addView(u.text("Sınavın mı var? Birlikte plan yapalım.", 12, C.LILAC))
        r.side(col)
        r.setOnClickListener { show("robot") }
        u.bouncy(r)
        return r
    }

    /** Abdullah için: kazanılmış telefon süresi ya da kilit kurulumu daveti. */
    private fun lockCard(): View {
        if (!Store.lockReady) {
            val c = u.card(C.CARD, C.LINE)
            c.put(u.text("Kilit sistemi kurulmadı", 15, C.TEXT, true), 0, u)
            c.put(u.text("Odak sırasında diğer uygulamaları kapatır, çalıştıkça telefon süresi kazandırır. Veli kurar.", 13, C.SOFT), 4, u)
            c.put(u.ghost("Kilit kurulumu (veli)") { show("lock") }, 10, u)
            return c
        }
        val c = u.card(C.LIME, pad = 18)
        c.put(u.text("Kazanılmış telefon süren", 13, C.BG, true), 0, u)
        c.put(u.title(Store.balanceText(), 34).also { it.setTextColor(C.BG) }, 2, u)
        val gu = Store.graceUntil
        if (Store.balanceSec < 0L) {
            c.put(u.text("eFootball ek süresinden borç. Sonraki kazancından düşülür.", 12, C.BG), 4, u)
        } else if (gu > System.currentTimeMillis()) {
            c.put(u.text("eFootball ek süresi: ${(gu - System.currentTimeMillis()) / 60_000L + 1} dk kaldı", 12, C.BG, true), 4, u)
        } else {
            c.put(u.text("Her 25 dakikalık odak ${Store.rewardPerBlock} dakika kazandırır.", 12, C.BG), 4, u)
        }
        return c
    }

    private fun partnerStrip(): View {
        val card = u.card(C.darkOf(Store.partner))
        val p = partnerToday()
        val seen = Store.srvLong("u_${Store.partner}_seen")
        val online = seen > 0L && System.currentTimeMillis() - seen < 3 * 60_000L
        val name = Store.partnerName
        val f = partnerFocusObj(p)
        val line1 = if (f != null && f.optBoolean("on") && f.optLong("end") > Store.now()) {
            "$name şu an odakta: ${f.optString("subj")} · ${mmss(f.optLong("end") - Store.now())} kaldı"
        } else if (online) "$name çevrimiçi" else "$name şu an çevrimdışı"
        card.put(u.text(line1, 14, if (online) C.of(Store.partner) else C.SOFT, true), 0, u)
        if (p != null) {
            val bl = p.optJSONArray("blocks")
            val total = bl?.length() ?: 0
            var done = 0
            if (bl != null) for (i in 0 until total) if (bl.getJSONObject(i).optBoolean("d")) done++
            card.put(u.text("Bugün $done / $total blok", 13, C.MUTED), 4, u)
        }
        card.setOnClickListener { show("together") }
        return card
    }

    private fun blockRow(time: String, title: String, sub: String, done: Boolean, next: Boolean, bg: Int = C.CARD, timeColor: Int = C.MUTED): View {
        val r = u.row()
        r.background = if (next) u.shape(bg, 14, C.LIME, 2) else u.shape(bg, 14)
        r.setPadding(u.dp(14), u.dp(12), u.dp(14), u.dp(12))
        if (time.isNotBlank()) {
            val tt = u.text(time, 13, if (next) C.LIME else timeColor, next)
            r.addView(tt, LinearLayout.LayoutParams(u.dp(52), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val mid = u.col()
        val t1 = u.text(title, 15, C.TEXT, true)
        if (done) t1.paintFlags = t1.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
        mid.addView(t1)
        mid.put(u.text(sub, 12, C.MUTED), 2, u)
        r.side(mid)
        if (done) {
            r.addView(u.text("Tamam", 12, C.LIME, true))
            r.alpha = 0.7f
        }
        return r
    }

    // ---------- Birlikte ----------

    private fun togetherScreen(): View {
        val c = u.col()
        c.put(u.title("Birlikte", 28), 0, u)
        if (Store.syncErr.isNotBlank()) c.put(u.text("Bağlantı sorunu: " + Store.syncErr, 13, C.ORANGE), 6, u)

        // Odak odası
        val room = CheckJob.roomInfo()
        val now = Store.now()
        val card = u.card(C.CARD, C.LIME)
        card.put(u.text("Odak odası", 13, C.MUTED), 0, u)
        if (room != null && room.end > now) {
            card.put(u.title("Birlikte odaktasınız", 20), 4, u)
            card.put(u.text("${mmss(room.end - now)} kaldı · ${Store.nameOf(room.by)} başlattı", 14, C.SOFT), 4, u)
            if (room.subj.isNotBlank()) card.put(u.text("Ortak konu: ${Plan.short(room.subj)}" + (if (room.topic.isNotBlank()) " · ${room.topic}" else ""), 14, C.LILAC, true), 4, u)
            if (!Store.focusRunning()) card.put(u.button("Odağa katıl", C.LIME, C.BG) { joinRoom(room.end) }, 12, u)
            else card.put(u.button("Odak ekranına dön", C.TEXT, C.BG) { show("focus") }, 12, u)
        } else if (room != null && room.end + 5 * 60_000L > now) {
            card.put(u.title("Mola", 20), 4, u)
            card.put(u.text("Molanın bitmesine ${mmss(room.end + 5 * 60_000L - now)} var. Sohbet açık.", 14, C.SOFT), 4, u)
            card.put(u.button("Sohbete git", C.TEXT, C.BG) { show("chat") }, 12, u)
            card.put(u.button("Yeni tur başlat (25 dk)", C.LIME, C.BG) { startRoom(25) }, 8, u)
        } else {
            card.put(u.title("İkiniz aynı anda başlayın", 20), 4, u)
            card.put(u.text("Sayaç iki telefonda aynı çalışır. Odak boyunca sohbet kapalı, molada açılır. Herkes kendi programındaki sıradaki bloğu çalışır.", 14, C.SOFT), 4, u)
            val r = u.row()
            r.side(u.button("25 dk başlat", C.LIME, C.BG) { startRoom(25) })
            r.side(u.button("50 dk başlat", C.TEXT, C.BG) { startRoom(50) }, 1f, 8, u)
            card.put(r, 12, u)
        }
        c.put(card, 16, u)
        c.put(sharedPlansCard(room), 12, u)

        // Ortak hedef
        val goalRaw = Store.srvLong("goal_week")
        val goal = if (goalRaw <= 0L) 600L else goalRaw
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        var mineW = 0L
        var partW = 0L
        var d = monday
        while (!d.isAfter(today)) {
            mineW += minutesOn(Store.me, d)
            partW += minutesOn(Store.partner, d)
            d = d.plusDays(1)
        }
        val total = mineW + partW
        val g = u.card()
        val gr = u.row()
        gr.side(u.text("Haftalık ortak hedef", 15, C.TEXT, true))
        gr.addView(u.text("${total / 60} / ${goal / 60} saat", 13, C.MUTED))
        g.addView(gr)
        g.put(u.bar(total.toFloat() / goal.toFloat()), 10, u)
        g.put(u.text("${Store.myName}: ${mineW / 60} sa ${mineW % 60} dk  ·  ${Store.partnerName}: ${partW / 60} sa ${partW % 60} dk", 13, C.SOFT), 8, u)
        val goalOpts = listOf(5, 10, 15, 20).map { (it * 60).toString() to "$it saat" }
        g.put(choiceRow(goalOpts, { goal.toString() }, { v ->
            Net.set("goal_week", v)
            Net.message("haftalık ortak hedefi ${v.toInt() / 60} saat yaptı", "system")
            Net.sync()
        }, size = 12), 10, u)
        c.put(g, 12, u)

        // Seri ve rozetler
        val streak = togetherStreak()
        val s = u.card()
        s.put(u.text("Birlikte seri: $streak gün", 15, C.TEXT, true), 0, u)
        s.put(u.text("İkiniz de aynı gün en az bir blok bitirince seri büyür.", 12, C.MUTED), 4, u)
        val badges = u.row()
        badges.side(badge("İlk ortak gün", streak >= 1))
        badges.side(badge("3 gün", streak >= 3), 1f, 6, u)
        badges.side(badge("7 gün", streak >= 7), 1f, 6, u)
        badges.side(badge("Hedef tamam", total >= goal), 1f, 6, u)
        s.put(badges, 10, u)
        c.put(s, 12, u)

        // Partnerin günü
        val p = partnerToday()
        val pc = u.card()
        pc.put(u.text("${Store.partnerName} bugün", 15, C.TEXT, true), 0, u)
        if (p == null) {
            pc.put(u.text("Henüz bir şey paylaşılmadı.", 13, C.MUTED), 6, u)
        } else {
            val topics = p.optJSONObject("topics")
            if (topics != null && topics.length() > 0) {
                pc.put(u.text("İşlenen konular", 12, C.MUTED), 8, u)
                val keys = topics.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    pc.put(u.text("· $k: ${topics.optString(k)}", 13, C.SOFT), 2, u)
                }
            }
            val bl = p.optJSONArray("blocks")
            if (bl != null && bl.length() > 0) {
                pc.put(u.text("Program", 12, C.MUTED), 8, u)
                for (i in 0 until bl.length()) {
                    val o = bl.getJSONObject(i)
                    val dn = o.optBoolean("d")
                    pc.put(u.text((if (dn) "Tamam · " else "· ") + o.optString("t"), 13, if (dn) C.LIME else C.SOFT), 2, u)
                }
            }
            val hw = p.optJSONArray("hw")
            if (hw != null && hw.length() > 0) {
                pc.put(u.text("Ödevleri", 12, C.MUTED), 8, u)
                for (i in 0 until hw.length()) {
                    val o = hw.getJSONObject(i)
                    val r = u.row()
                    val due = try { Plan.dayName(Store.parse(o.optString("due"))) } catch (e: Exception) { "" }
                    r.side(u.text("${Plan.short(o.optString("s"))}: ${o.optString("d").ifBlank { "ödev" }} · $due", 13, C.SOFT))
                    val add = u.text("Bana da ekle", 12, C.LIME, true)
                    add.setPadding(u.dp(8), u.dp(10), 0, u.dp(10))
                    add.setOnClickListener {
                        val list = Store.homeworks()
                        list.add(Homework(Store.newId(), o.optString("s"), o.optString("d"), o.optString("due"), maxOf(1, o.optInt("b", 2))))
                        Store.saveHomeworks(list)
                        if (Store.day(today).entered || !Plan.needsEntry(today.dayOfWeek.value)) Plan.build(today)
                        toast("Ödev programına eklendi")
                    }
                    r.addView(add)
                    pc.put(r, 2, u)
                }
            }
        }
        c.put(pc, 12, u)
        return page(c, "together")
    }

    private fun badge(s: String, on: Boolean): View {
        val t = u.text(s, 11, if (on) C.LIME else C.MUTED, on)
        t.gravity = Gravity.CENTER
        t.setPadding(u.dp(4), u.dp(10), u.dp(4), u.dp(10))
        t.background = u.shape(C.BG, 12, if (on) C.LIME else C.LINE, 1)
        return t
    }

    // ---------- Ortak periyotlar ----------

    private fun planLabel(p: SharedPlan): String {
        val d = try { LocalDate.parse(p.date) } catch (e: Exception) { today }
        val dayTxt = when (d) {
            today -> "Bugün"
            today.plusDays(1) -> "Yarın"
            else -> Plan.dayName(d)
        }
        return "$dayTxt ${p.time} · ${p.min} dk"
    }

    private fun planWhat(p: SharedPlan): String = Plan.short(p.subj) + if (p.topic.isNotBlank()) " · ${p.topic}" else ""

    private fun sharedPlansCard(room: CheckJob.Companion.Room?): View {
        val card = u.card(C.CARD, C.LILAC)
        val top = u.row()
        top.side(u.text("Ortak periyotlar", 15, C.TEXT, true))
        card.addView(top)
        val plans = Shared.upcoming().filter { it.status == "bekliyor" || it.status == "onay" }
        if (plans.isEmpty()) {
            card.put(u.text("Bir gün ve saat öner. ${Store.partnerName} onaylarsa o saatte aynı ders ve konuya birlikte çalışırsınız.", 13, C.SOFT), 6, u)
        }
        val now = System.currentTimeMillis()
        for (p in plans) {
            val box = u.card(C.BG, if (p.status == "onay") C.LILAC else C.LINE, 12)
            val r = u.row()
            r.side(u.text(planLabel(p), 14, C.TEXT, true))
            val st = when {
                p.status == "onay" -> "onaylandı"
                p.by == Store.me -> "${Store.partnerName} onayı bekleniyor"
                else -> "onayın bekleniyor"
            }
            r.addView(u.text(st, 11, if (p.status == "onay") C.LILAC else C.MUTED, true))
            box.addView(r)
            box.put(u.text(planWhat(p) + "  ·  öneren: ${Store.nameOf(p.by)}", 13, C.SOFT), 4, u)
            if (p.status == "bekliyor" && p.by == Store.partner) {
                val br = u.row()
                br.side(u.button("Onayla", C.LILAC, C.BG, 44) {
                    Shared.save(p.with("onay"))
                    Net.message("ortak periyodu onayladı: ${planLabel(p)}, ${planWhat(p)}", "plan")
                    Net.sync()
                    Shared.scheduleAlarms(this)
                    confetti()
                    show("together", false)
                })
                br.side(u.ghost("Reddet") {
                    Shared.save(p.with("red"))
                    Net.message("ortak periyodu reddetti: ${planLabel(p)}", "plan")
                    Net.sync()
                    show("together", false)
                }, 1f, 8, u)
                box.put(br, 10, u)
            } else if (p.status == "bekliyor" && p.by == Store.me) {
                box.put(u.link("Öneriyi geri çek", C.MUTED) {
                    Shared.save(p.with("red"))
                    Net.sync()
                    show("together", false)
                }, 2, u)
            } else if (p.status == "onay" && now >= p.startMs() - 10 * 60_000L) {
                val r0 = room
                val roomActive = r0 != null && r0.end > Store.now()
                if (r0 != null && roomActive && r0.plan == p.id) {
                    val endAt = r0.end
                    if (!Store.focusRunning()) box.put(u.button("Katıl", C.LILAC, C.BG, 46) { joinRoom(endAt) }, 10, u)
                } else if (!roomActive) {
                    box.put(u.button("Ortak periyodu başlat", C.LILAC, C.BG, 46) { startPlanRoom(p) }, 10, u)
                }
            } else if (p.status == "onay") {
                val mins = (p.startMs() - now) / 60_000L
                box.put(u.text(if (mins < 120) "Başlamasına $mins dk var" else "Zamanı gelince ikinize de hatırlatma gelecek", 12, C.MUTED), 6, u)
            }
            card.put(box, 8, u)
        }
        card.put(u.button("Ortak periyot öner", C.LILAC, C.BG) {
            pDay = 0; pTopic = ""; pSubj = 0; pMin = "25"; pTime = defaultTime()
            show("propose")
        }, 10, u)
        return card
    }

    private var pDay = 0
    private var pTime = "19:00"
    private var pMin = "25"
    private var pSubj = 0
    private var pTopic = ""

    private fun defaultTime(): String {
        val t = LocalTime.now().plusMinutes(30)
        val m = if (t.minute < 30) 30 else 0
        val hh = if (t.minute < 30) t.hour else (t.hour + 1) % 24
        return String.format(Plan.TR, "%02d:%02d", hh, m)
    }

    private fun proposeScreen(): View {
        val c = u.col()
        val head = u.row()
        head.addView(RobotFace(this), LinearLayout.LayoutParams(u.dp(48), u.dp(48)))
        val hc = u.col()
        hc.setPadding(u.dp(12), 0, 0, 0)
        hc.addView(u.title("Ortak periyot öner", 22))
        hc.addView(u.text("${Store.partnerName} onaylarsa o saatte birlikte aynı konuya çalışırsınız.", 12, C.LILAC))
        head.side(hc)
        c.addView(head)

        val subj = Spinner(this)
        subj.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Plan.DERSLER.map { Plan.short(it) })
        subj.setSelection(pSubj)
        val topic = u.input("Konu (ör. Newton'un hareket yasaları)", pTopic)
        fun keep() {
            pSubj = subj.selectedItemPosition
            pTopic = topic.text.toString()
        }

        c.put(u.text("Gün", 13, C.MUTED, true), 18, u)
        val days = (0 until 7).map { today.plusDays(it.toLong()) }
        val dayOpts = days.mapIndexed { i, d -> i.toString() to (when (i) { 0 -> "Bugün"; 1 -> "Yarın"; else -> Plan.dayName(d).take(3) }) }
        c.put(choiceRow(dayOpts.subList(0, 4), { pDay.toString() }, { keep(); pDay = it.toInt(); show("propose", false) }, C.LILAC, 12), 6, u)
        c.put(choiceRow(dayOpts.subList(4, 7), { pDay.toString() }, { keep(); pDay = it.toInt(); show("propose", false) }, C.LILAC, 12), 6, u)

        c.put(u.text("Saat", 13, C.MUTED, true), 16, u)
        c.put(u.button(pTime + "  ·  değiştir", C.CARD, C.TEXT) {
            keep()
            val parts = pTime.split(":")
            android.app.TimePickerDialog(this, { _, hh, mm ->
                pTime = String.format(Plan.TR, "%02d:%02d", hh, mm)
                show("propose", false)
            }, parts[0].toIntOrNull() ?: 19, parts.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
        }, 6, u)

        c.put(u.text("Süre", 13, C.MUTED, true), 16, u)
        c.put(choiceRow(listOf("25", "40", "50").map { it to "$it dk" }, { pMin }, { pMin = it }, C.LILAC), 6, u)

        c.put(u.text("Ders ve konu", 13, C.MUTED, true), 16, u)
        subj.background = u.shape(C.CARD, 10, C.LINE, 1)
        c.put(subj, 6, u)
        c.put(topic, 8, u)

        c.put(u.button("Öneriyi gönder", C.LILAC, C.BG) {
            keep()
            val p = SharedPlan(Store.newId(), Store.me, Store.key(days[pDay]), pTime, pMin.toInt(), Plan.DERSLER[pSubj], pTopic.trim(), "bekliyor")
            if (p.endMs() <= System.currentTimeMillis()) {
                toast("Bu saat geçti, daha ileri bir saat seç")
            } else {
                Shared.save(p)
                Net.message("ortak periyot önerdi: ${planLabel(p)}, ${planWhat(p)}", "propose")
                Net.sync()
                toast("Öneri gönderildi")
                show("together")
            }
        }, 22, u)
        c.put(u.link("Vazgeç") { show("together") }, 4, u)
        return page(c)
    }

    /** Odayı sunucuya yazar ve yerel kopyayı hemen günceller. */
    private fun setRoom(o: JSONObject) {
        Net.set("room", o.toString())
        val srv = Store.srv
        srv.put("room", JSONObject().put("y", "s").put("v", o.toString()))
        Store.srv = srv
    }

    private fun startPlanRoom(p: SharedPlan) {
        val now = Store.now()
        val end = now + p.min * 60_000L
        setRoom(JSONObject().put("start", now).put("end", end).put("by", Store.me).put("min", p.min)
            .put("subj", p.subj).put("topic", p.topic).put("plan", p.id))
        Net.message("ortak periyodu başlattı: ${Plan.short(p.subj)}" + (if (p.topic.isNotBlank()) " · ${p.topic}" else "") + ", katıl", "start")
        joinRoom(end, false)
    }

    private fun startRoom(min: Int) {
        val now = Store.now()
        val end = now + min * 60_000L
        setRoom(JSONObject().put("start", now).put("end", end).put("by", Store.me).put("min", min))
        Net.message("ortak odak başlattı ($min dk), seni bekliyor", "start")
        joinRoom(end, false)
    }

    private fun joinRoom(end: Long, announce: Boolean = true) {
        if (announce) Net.message("ortak odağa katıldı", "start")
        val day = Store.day(today)
        val room = CheckJob.roomInfo()
        var idx = day.blocks.indexOfFirst { !it.done }
        if (room != null && room.subj.isNotBlank()) {
            // Ortak periyot: ikisi de aynı ders ve konuya çalışır
            val tag = "veli-ortak-" + room.plan.ifBlank { room.start.toString() }
            idx = day.blocks.indexOfFirst { it.hw == tag }
            if (idx < 0) {
                val at = day.blocks.indexOfFirst { !it.done }.let { if (it < 0) day.blocks.size else it }
                day.blocks.add(at, Block(room.subj, "ortak", room.min, hw = tag, note = room.topic))
                Store.saveDay(today, day)
                idx = at
            }
        }
        Store.focusIdx = idx
        Store.focusDate = Store.key(today)
        Store.focusKind = "oda"
        Store.pausedRemain = 0L
        Store.focusStart = Store.now()
        Store.focusEnd = end
        Store.inFocus = true
        Net.sync()
        show("focus")
    }

    // ---------- Sohbet ----------

    private fun chatScreen(): View {
        val c = u.col()
        c.tag = "chat"
        val head = u.row()
        val av = AvatarView(this, Store.partnerName.take(1), C.of(Store.partner), isOnline())
        head.addView(av, LinearLayout.LayoutParams(u.dp(46), u.dp(46)))
        val hc = u.col()
        hc.setPadding(u.dp(12), 0, 0, 0)
        hc.addView(u.title(Store.partnerName, 22))
        hc.addView(u.text(if (isOnline()) "çevrimiçi" else "çevrimdışı", 12, if (isOnline()) C.of(Store.partner) else C.MUTED))
        head.side(hc)
        c.addView(head)
        val list = u.col()
        c.put(list, 12, u)
        val v = page(c, "chat", chatInputBar(true))
        chatList = list
        fillChat()
        return v
    }

    /** Mesaj yazma çubuğu; odak ekranında da kullanılır. */
    private fun chatInputBar(withQuick: Boolean): View {
        val bottom = u.col()
        bottom.setPadding(u.dp(12), u.dp(8), u.dp(12), u.dp(8))
        bottom.setBackgroundColor(C.BG)
        if (withQuick) {
            val quick = u.row()
            val five = u.chip("Beşlik çak", C.darkOf(Store.me), C.of(Store.me))
            five.textSize = 12f
            five.gravity = Gravity.CENTER
            five.setOnClickListener { sendNudge() }
            u.bouncy(five)
            quick.side(five, 1f)
            listOf("Odağa gel", "Mola bitti").forEach { q ->
                val t = u.chip(q, C.CARD, C.SOFT)
                t.textSize = 12f
                t.gravity = Gravity.CENTER
                t.setOnClickListener { send(q) }
                u.bouncy(t)
                quick.side(t, 1f, 6, u)
            }
            bottom.addView(quick)
        }
        val r = u.row()
        val input = u.input("Mesaj yaz")
        input.maxLines = 4
        r.side(input)
        val sendBtn = u.button("Gönder", C.of(Store.me), C.BG, 46) {
            val tx = input.text.toString().trim()
            if (tx.isNotEmpty()) {
                input.setText("")
                send(tx)
            }
        }
        val lp = LinearLayout.LayoutParams(u.dp(96), ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = u.dp(8)
        r.addView(sendBtn, lp)
        bottom.put(r, if (withQuick) 8 else 0, u)
        return bottom
    }

    private fun isOnline(): Boolean {
        val seen = Store.srvLong("u_${Store.partner}_seen")
        return seen > 0L && System.currentTimeMillis() - seen < 3 * 60_000L
    }

    private fun send(text: String) {
        Net.message(text)
        val m = Store.msgs
        m.put(JSONObject().put("id", Long.MAX_VALUE).put("ts", System.currentTimeMillis()).put("from", Store.me).put("kind", "pending").put("text", text))
        fillChat(m, if (screen == "focus") 8 else 120)
        Net.sync()
    }

    private fun fillChat(arr: JSONArray = Store.msgs, limit: Int = if (screen == "focus") 8 else 120) {
        val list = chatList ?: return
        list.removeAllViews()
        val fmt = DateTimeFormatter.ofPattern("HH:mm")
        val start = maxOf(0, arr.length() - limit)
        if (arr.length() == 0) list.put(u.text("Henüz mesaj yok. İlk mesajı sen yaz.", 14, C.MUTED), 8, u)
        var maxId = 0L
        for (i in start until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.optLong("id")
            val from = o.optString("from")
            val kind = o.optString("kind")
            val time = Instant.ofEpochMilli(o.optLong("ts")).atZone(ZoneId.systemDefault()).format(fmt)
            val fresh = id > shownMsgId && shownMsgId != Long.MAX_VALUE
            if (id != Long.MAX_VALUE && id > maxId) maxId = id
            if (kind == "system" || kind == "nudge" || kind == "start" || kind == "escape" || kind == "propose" || kind == "plan") {
                val col = when (kind) {
                    "nudge", "start" -> C.of(from)
                    "escape" -> C.ORANGE
                    "propose", "plan" -> C.LILAC
                    else -> C.MUTED
                }
                val t = u.text("${Store.nameOf(from)} ${o.optString("text")} · $time", 12, col, kind != "system")
                t.gravity = Gravity.CENTER
                if (kind == "nudge") {
                    t.background = u.shape(C.darkOf(from), 99)
                    t.setPadding(u.dp(14), u.dp(6), u.dp(14), u.dp(6))
                    val wrap = LinearLayout(this)
                    wrap.gravity = Gravity.CENTER
                    wrap.addView(t)
                    list.put(wrap, 8, u)
                    if (fresh) u.bounceIn(t)
                } else {
                    list.put(t, 8, u)
                }
                continue
            }
            val mine = from == Store.me
            val bubble = u.col(0)
            bubble.setPadding(u.dp(14), u.dp(9), u.dp(14), u.dp(8))
            bubble.background = u.shape(C.darkOf(from), 18)
            bubble.addView(u.text(o.optString("text"), 15, C.TEXT))
            bubble.put(u.text(if (kind == "pending") "gönderiliyor" else time, 11, C.of(from)), 3, u)
            val row = LinearLayout(this)
            row.gravity = if (mine) Gravity.END else Gravity.START
            row.addView(bubble, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            list.put(row, 6, u)
            if (fresh || kind == "pending") {
                bubble.pivotX = if (mine) 400f else 0f
                u.bounceIn(bubble)
            }
        }
        if (maxId > 0L) shownMsgId = maxId else if (shownMsgId == Long.MAX_VALUE) shownMsgId = 0L
        if (screen == "chat") Store.readMsgId = Store.lastMsgId
        val sv = chatScroll
        sv?.post { sv.fullScroll(View.FOCUS_DOWN) }
    }

    // ---------- Sorular ----------

    private fun questionsScreen(): View {
        val c = u.col()
        c.put(u.title("Sorular", 28), 0, u)
        c.put(u.text("Birbirinize kitaptan, testten soru gönderin. Doğru cevap puan kazandırır.", 13, C.MUTED), 6, u)

        val qs = Store.qs
        var myOk = 0
        var partOk = 0
        for (i in 0 until qs.length()) {
            val o = qs.getJSONObject(i)
            val ans = o.optString("answer")
            if (ans.isBlank()) continue
            val ok = ans == o.optString("correct")
            if (o.optString("from") == Store.partner && ok) myOk++
            if (o.optString("from") == Store.me && ok) partOk++
        }
        val score = u.row()
        score.side(statCard(Store.myName, "$myOk doğru"))
        score.side(statCard(Store.partnerName, "$partOk doğru"), 1f, 10, u)
        c.put(score, 14, u)
        c.put(u.button("Soru gönder", C.LIME, C.BG) {
            pickedImage = ""
            askText = ""
            askCorrect = "A"
            show("askq")
        }, 12, u)

        val all = (0 until qs.length()).map { qs.getJSONObject(it) }
        val incoming = all.filter { it.optString("from") == Store.partner && it.optString("answer").isBlank() }
        if (incoming.isNotEmpty()) {
            c.put(u.title("Cevap bekleyenler", 18), 20, u)
            for (o in incoming) c.put(questionCard(o, true), 10, u)
        }
        val history = all.filter { it.optString("answer").isNotBlank() || it.optString("from") == Store.me }.reversed().take(20)
        if (history.isNotEmpty()) {
            c.put(u.title("Geçmiş", 18), 20, u)
            for (o in history) c.put(questionCard(o, false), 8, u)
        }
        return page(c, "questions")
    }

    private fun statCard(label: String, value: String): View {
        val c = u.card()
        c.put(u.text(label, 12, C.MUTED), 0, u)
        c.put(u.text(value, 20, C.TEXT, true), 4, u)
        return c
    }

    private fun questionCard(o: JSONObject, answerable: Boolean): View {
        val card = u.card(C.CARD, if (answerable) C.BLUE else 0)
        val from = o.optString("from")
        val top = u.row()
        top.side(u.text(Plan.short(o.optString("subj")), 15, C.TEXT, true))
        top.addView(u.text(if (from == Store.me) "Senin sorun" else Store.nameOf(from), 12, C.MUTED))
        card.addView(top)
        if (o.optString("text").isNotBlank()) card.put(u.text(o.optString("text"), 14, C.SOFT), 6, u)
        if (o.optBoolean("img")) {
            val holder = u.col()
            val load = u.link("Soru resmini göster", C.LIME) {}
            load.setOnClickListener {
                load.text = "Yükleniyor..."
                Net.image(o.optLong("id")) { b64 ->
                    holder.removeAllViews()
                    val bmp = try {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } catch (e: Exception) {
                        null
                    }
                    if (bmp == null) {
                        holder.addView(u.text("Resim yüklenemedi", 13, C.ORANGE))
                    } else {
                        val iv = ImageView(this)
                        iv.setImageBitmap(bmp)
                        iv.adjustViewBounds = true
                        holder.addView(iv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    }
                }
            }
            holder.addView(load)
            card.put(holder, 6, u)
        }
        val ans = o.optString("answer")
        val correct = o.optString("correct")
        if (answerable) {
            card.put(u.text("Cevabın:", 12, C.MUTED), 10, u)
            val letters = listOf("A", "B", "C", "D", "E").map { it to it }
            card.put(choiceRow(letters, { "" }, { l -> answer(o, l) }, size = 16), 4, u)
        } else if (ans.isNotBlank()) {
            val ok = ans == correct
            card.put(u.text(if (ok) "Cevap $ans · doğru" else "Cevap $ans · yanlış, doğrusu $correct", 13, if (ok) C.LIME else C.ORANGE, true), 8, u)
        } else {
            card.put(u.text("Cevap bekleniyor · doğru şık $correct", 12, C.MUTED), 8, u)
        }
        return card
    }

    private fun answer(o: JSONObject, letter: String) {
        Net.enqueue(JSONObject().put("t", "q_ans").put("id", o.optLong("id")).put("answer", letter))
        val qs = Store.qs
        for (i in 0 until qs.length()) {
            val q = qs.getJSONObject(i)
            if (q.optLong("id") == o.optLong("id")) q.put("answer", letter)
        }
        Store.qs = qs
        val ok = letter == o.optString("correct")
        AlertDialog.Builder(this)
            .setTitle(if (ok) "Doğru" else "Yanlış")
            .setMessage(if (ok) "Cevap $letter, tebrikler." else "Doğru cevap ${o.optString("correct")}. Anlamadıysan ${Store.partnerName}'e sohbetten sor.")
            .setPositiveButton("Tamam", null)
            .show()
        Net.sync()
        show("questions")
    }

    private fun askScreen(): View {
        val c = u.col()
        c.put(u.title("Soru gönder", 26), 0, u)
        c.put(u.text("Kitaptaki ya da testteki sorunun fotoğrafını seç, doğru şıkkı işaretle. ${Store.partnerName} çözsün.", 13, C.MUTED), 6, u)
        val subj = Spinner(this)
        subj.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Plan.DERSLER.map { Plan.short(it) })
        subj.background = u.shape(C.CARD, 10, C.LINE, 1)
        subj.setSelection(askSubj)
        c.put(subj, 14, u)
        val text = u.input("Soru metni (fotoğraf varsa isteğe bağlı)", askText)
        text.minLines = 3
        text.gravity = Gravity.TOP
        c.put(text, 10, u)

        if (pickedImage.isNotBlank()) {
            val bytes = Base64.decode(pickedImage, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bmp != null) {
                val iv = ImageView(this)
                iv.setImageBitmap(bmp)
                iv.adjustViewBounds = true
                c.put(iv, 10, u)
            }
        }
        c.put(u.ghost(if (pickedImage.isBlank()) "Fotoğraf seç" else "Fotoğrafı değiştir") {
            askSubj = subj.selectedItemPosition
            askText = text.text.toString()
            val i = Intent(Intent.ACTION_GET_CONTENT)
            i.type = "image/*"
            startActivityForResult(Intent.createChooser(i, "Soru fotoğrafı"), 42)
        }, 10, u)

        c.put(u.text("Doğru şık", 12, C.MUTED), 14, u)
        val letters = listOf("A", "B", "C", "D", "E").map { it to it }
        c.put(choiceRow(letters, { askCorrect }, { l -> askCorrect = l }, size = 16), 4, u)

        c.put(u.button("Gönder", C.LIME, C.BG) {
            val tx = text.text.toString().trim()
            if (tx.isEmpty() && pickedImage.isBlank()) {
                toast("Soru metni yaz ya da fotoğraf seç")
            } else {
                Net.enqueue(
                    JSONObject().put("t", "q_add").put("subj", Plan.DERSLER[subj.selectedItemPosition])
                        .put("text", tx).put("img", pickedImage).put("correct", askCorrect)
                )
                pickedImage = ""
                askText = ""
                toast("Soru gönderiliyor")
                Net.sync()
                show("questions")
            }
        }, 18, u)
        c.put(u.link("Vazgeç") { show("questions") }, 4, u)
        return page(c)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 42 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val opts = BitmapFactory.Options()
            opts.inJustDecodeBounds = true
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            var sample = 1
            while (opts.outWidth / sample > 1600 || opts.outHeight / sample > 1600) sample *= 2
            val o2 = BitmapFactory.Options()
            o2.inSampleSize = sample
            val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
            if (bmp == null) {
                toast("Fotoğraf açılamadı")
            } else {
                var maxSide = 900
                var quality = 70
                var b64: String
                while (true) {
                    val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height).toFloat())
                    val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    if (b64.length < 45000 || maxSide < 300) break
                    if (quality > 45) quality -= 10 else maxSide = (maxSide * 0.8f).toInt()
                }
                if (b64.length >= 45000) toast("Fotoğraf çok büyük, başka bir fotoğraf dene") else pickedImage = b64
            }
        } catch (e: Exception) {
            toast("Fotoğraf açılamadı")
        }
        show("askq")
    }

    // ---------- Konu ve ödev girişi ----------

    private fun entryScreen(): View {
        val c = u.col()
        val dow = today.dayOfWeek.value
        val day = Store.day(today)
        val lessons = Plan.school(dow)
        c.put(u.text(Plan.dateTitle(today), 13, C.MUTED), 0, u)
        c.put(u.title(if (lessons.isNotEmpty()) "Bugün okulda ne işlendi?" else "Ödevler"), 4, u)

        val inputs = mutableMapOf<String, EditText>()
        val modes = mutableMapOf<String, String>()
        if (lessons.isNotEmpty()) {
            val card = u.card()
            for ((i, s) in lessons.withIndex()) {
                card.put(u.text(s, 13, C.TEXT, true), if (i == 0) 0 else 16, u)
                val raw = day.topic(s)
                modes[s] = when (raw) {
                    Plan.BOS -> Plan.BOS
                    Plan.SORU -> Plan.SORU
                    else -> "konu"
                }
                val e = u.input("İşlenen konuyu yaz", if (raw.startsWith("#")) "" else raw)
                inputs[s] = e
                e.visibility = if (modes[s] == "konu") View.VISIBLE else View.GONE
                val opts = listOf("konu" to "Konu işlendi", Plan.SORU to "Soru çözüldü", Plan.BOS to "Ders boş")
                card.put(choiceRow(opts, { modes[s] ?: "konu" }, { k ->
                    modes[s] = k
                    e.visibility = if (k == "konu") View.VISIBLE else View.GONE
                }, size = 12), 6, u)
                card.put(e, 6, u)
            }
            card.put(u.text("Ders boş geçtiyse son konudan soru çözümü gelir.", 12, C.MUTED), 10, u)
            c.put(card, 16, u)
        }

        if (lessons.isNotEmpty()) c.put(u.title("Ödevler", 18), 22, u)
        val hws = Store.homeworks()
        if (hws.isEmpty()) c.put(u.text("Kayıtlı ödev yok.", 14, C.MUTED), 8, u)
        for (hw in hws) {
            val due = Store.parse(hw.due)
            val card = u.card(C.CARD, C.BLUE)
            val top = u.row()
            top.side(u.text(Plan.short(hw.subj), 15, C.TEXT, true))
            top.addView(u.text("Teslim: " + Plan.dayName(due), 12, C.BLUE, true))
            card.addView(top)
            if (hw.desc.isNotBlank()) card.put(u.text(hw.desc, 14, C.SOFT), 6, u)
            val bottom = u.row()
            bottom.side(u.text("${hw.blocksLeft} ödev bloğu kaldı", 12, C.MUTED))
            val del = u.text("Sil", 12, C.ORANGE, true)
            del.setPadding(u.dp(12), u.dp(8), 0, u.dp(8))
            del.setOnClickListener {
                Store.saveHomeworks(Store.homeworks().filter { it.id != hw.id })
                saveTopics(inputs, modes, false)
                show("entry")
            }
            bottom.addView(del)
            card.put(bottom, 6, u)
            c.put(card, 8, u)
        }

        val form = u.card(C.BG, C.LINE)
        form.put(u.text("Yeni ödev", 14, C.TEXT, true), 0, u)
        val subj = Spinner(this)
        subj.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Plan.DERSLER.map { Plan.short(it) })
        subj.background = u.shape(C.CARD, 10, C.LINE, 1)
        form.put(subj, 8, u)
        val desc = u.input("Ödev ne? (ör. kitap s. 48–50)")
        form.put(desc, 8, u)
        val dueDays = (1..7).map { today.plusDays(it.toLong()) }
        val dueLabels = dueDays.mapIndexed { i, d -> if (i == 0) "Yarın (" + Plan.dayName(d) + ")" else Plan.dayName(d) }
        val due = Spinner(this)
        due.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, dueLabels)
        due.background = u.shape(C.CARD, 10, C.LINE, 1)
        form.put(u.text("Teslim günü", 12, C.MUTED), 10, u)
        form.put(due, 4, u)
        form.put(u.text("Sence ne kadar sürer?", 12, C.MUTED), 10, u)
        var minutes = "50"
        form.put(choiceRow(listOf("25", "50", "75", "100").map { it to "$it dk" }, { minutes }, { minutes = it }, C.BLUE), 4, u)
        form.put(u.ghost("Ödevi ekle") {
            val list = Store.homeworks()
            val m = minutes.toInt()
            val blocks = (m + 24) / 25
            list.add(Homework(Store.newId(), Plan.DERSLER[subj.selectedItemPosition], desc.text.toString().trim(), Store.key(dueDays[due.selectedItemPosition]), blocks))
            Store.saveHomeworks(list)
            saveTopics(inputs, modes, false)
            toast("$blocks ödev bloğu programa eklenecek")
            show("entry")
        }, 12, u)
        c.put(form, 12, u)

        c.put(u.button("Kaydet", C.LIME, C.BG) {
            saveTopics(inputs, modes, true)
            Net.sync()
            show("home")
        }, 20, u)
        c.put(u.link("Geri") { show("home") }, 4, u)
        return page(c)
    }

    private fun saveTopics(inputs: Map<String, EditText>, modes: Map<String, String>, finalize: Boolean) {
        val day = Store.day(today)
        for ((s, e) in inputs) {
            val mode = modes[s] ?: "konu"
            if (mode == "konu") {
                val t = e.text.toString().trim()
                day.topics.put(s, t)
                if (t.isNotBlank()) Store.setLastTopic(s, t)
            } else {
                day.topics.put(s, mode)
            }
        }
        if (finalize) day.entered = true
        Store.saveDay(today, day)
        if (day.entered || !Plan.needsEntry(today.dayOfWeek.value)) Plan.build(today)
    }

    // ---------- Programımı düzenle ----------

    private fun planScreen(): View {
        val c = u.col()
        val dow = today.dayOfWeek.value
        var day = Store.day(today)
        if (!day.exists) {
            if (Plan.needsEntry(dow)) Store.saveDay(today, day) else Plan.build(today)
            day = Store.day(today)
        }
        c.put(u.title("Programımı düzenle", 26), 0, u)
        c.put(u.text("Bir dersi değiştirebilir, silebilir ya da yeni periyot ekleyebilirsin.", 13, C.MUTED), 6, u)
        day.blocks.forEachIndexed { i, b ->
            val card = u.card()
            card.put(u.text(Plan.title(b, day), 15, if (b.done) C.MUTED else C.TEXT, true), 0, u)
            val active = Store.inFocus && Store.focusIdx == i && Store.focusDate == Store.key(today)
            card.put(u.text("${b.min} dk" + (if (b.done) " · tamamlandı" else "") + (if (active) " · şu an çalışılıyor" else ""), 12, C.MUTED), 4, u)
            if (!b.done) {
                val r = u.row()
                r.side(u.ghost("Dersi değiştir") { changeBlock(i) })
                if (!active) r.side(u.ghost("Sil") { deleteBlock(i) }, 1f, 8, u)
                card.put(r, 10, u)
            }
            c.put(card, 10, u)
        }

        val form = u.card(C.BG, C.LINE)
        form.put(u.text("Periyot ekle", 15, C.TEXT, true), 0, u)
        val subj = Spinner(this)
        subj.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Plan.DERSLER.map { Plan.short(it) })
        subj.background = u.shape(C.CARD, 10, C.LINE, 1)
        form.put(subj, 8, u)
        val kind = Spinner(this)
        kind.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Plan.KINDS.map { it.second })
        kind.background = u.shape(C.CARD, 10, C.LINE, 1)
        form.put(kind, 8, u)
        form.put(u.text("Süre", 12, C.MUTED), 10, u)
        var minutes = "25"
        form.put(choiceRow(listOf("10", "25", "40", "50").map { it to "$it dk" }, { minutes }, { minutes = it }), 4, u)
        form.put(u.button("Periyodu ekle", C.LIME, C.BG) {
            val d = Store.day(today)
            val s = Plan.DERSLER[subj.selectedItemPosition]
            val k = Plan.KINDS[kind.selectedItemPosition].first
            val nb = Block(s, k, minutes.toInt(), hw = "veli", note = "Sonradan eklendi")
            val firstMini = d.blocks.indexOfFirst { it.kind == "mini" && !it.done }
            if (firstMini >= 0) d.blocks.add(firstMini, nb) else d.blocks.add(nb)
            if (Store.inFocus && Store.focusDate == Store.key(today) && firstMini in 0..Store.focusIdx) Store.focusIdx = Store.focusIdx + 1
            Store.saveDay(today, d)
            show("plan")
        }, 12, u)
        c.put(form, 16, u)
        c.put(u.link("Bitti") { show("home") }, 8, u)
        return page(c)
    }

    private fun changeBlock(i: Int) {
        val names = Plan.DERSLER.map { Plan.short(it) }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Hangi ders çalışılsın?").setItems(names) { _, si ->
            val kinds = Plan.KINDS.map { it.second }.toTypedArray()
            AlertDialog.Builder(this).setTitle("Ne yapılsın?").setItems(kinds) { _, ki ->
                val d = Store.day(today)
                val b = d.blocks.getOrNull(i)
                if (b != null) {
                    if (!b.hw.startsWith("veli")) b.hw = "veli:" + b.subj + "|" + b.kind
                    b.subj = Plan.DERSLER[si]
                    b.kind = Plan.KINDS[ki].first
                    b.note = "Değiştirildi"
                    Store.saveDay(today, d)
                }
                show(screen)
            }.show()
        }.show()
    }

    private fun deleteBlock(i: Int) {
        AlertDialog.Builder(this).setTitle("Bu periyot silinsin mi?")
            .setPositiveButton("Sil") { _, _ ->
                val d = Store.day(today)
                val b = d.blocks.getOrNull(i)
                if (b != null) {
                    if (!b.hw.startsWith("veli")) {
                        val skip = d.topics.optString("#skip", "")
                        d.topics.put("#skip", skip + "," + b.subj + "|" + b.kind)
                    }
                    d.blocks.removeAt(i)
                    if (Store.inFocus && Store.focusDate == Store.key(today) && Store.focusIdx > i) Store.focusIdx = Store.focusIdx - 1
                    Store.saveDay(today, d)
                }
                show("plan")
            }
            .setNegativeButton("Vazgeç", null).show()
    }

    // ---------- Odak ----------

    private fun startSolo(idx: Int) {
        val day = Store.day(today)
        val b = day.blocks.getOrNull(idx) ?: return
        Store.focusIdx = idx
        Store.focusDate = Store.key(today)
        Store.focusKind = "blok"
        Store.pausedRemain = 0L
        Store.focusStart = Store.now()
        Store.focusEnd = Store.now() + b.min * 60_000L
        Store.inFocus = true
        Net.message("çalışmaya başladı: ${Plan.short(b.subj)} (${b.min} dk)", "start")
        Net.sync()
        show("focus")
    }

    private fun startIlerlet() {
        val mins = java.time.Duration.between(LocalTime.now(), LocalTime.of(21, 20)).toMinutes().coerceIn(30L, 140L)
        Store.focusIdx = -1
        Store.focusDate = Store.key(today)
        Store.focusKind = "ilerlet"
        Store.pausedRemain = 0L
        Store.focusStart = Store.now()
        Store.focusEnd = Store.now() + mins * 60_000L
        Store.inFocus = true
        Net.message("ilerlet.com dersine başladı", "start")
        Net.sync()
        show("focus")
    }

    private fun focusBlock(): Block? =
        if (Store.focusKind == "ilerlet") null
        else Store.day(Store.parse(Store.focusDate)).blocks.getOrNull(Store.focusIdx)

    private fun partnerFocusText(): String {
        val p = partnerToday()
        val f = partnerFocusObj(p)
        return if (f != null && f.optBoolean("on") && f.optLong("end") > Store.now()) "${Store.partnerName}: ${f.optString("subj")} çalışıyor"
        else if (isOnline()) "${Store.partnerName} çevrimiçi" else "${Store.partnerName} şu an çevrimdışı"
    }

    private fun focusScreen(): View {
        val c = u.col()
        c.gravity = Gravity.CENTER_HORIZONTAL
        val b = focusBlock()
        val day = Store.day(Store.parse(Store.focusDate))
        val subject = when {
            Store.focusKind == "ilerlet" -> "ilerlet.com dersi"
            b != null -> Plan.short(b.subj)
            else -> "Serbest çalışma"
        }
        val sub = if (b != null) Plan.title(b, day).substringAfter(" · ", "") else ""
        val total = (Store.focusEnd - Store.focusStart).coerceAtLeast(60_000L)
        val together = Store.focusKind == "oda"

        // İki avatar ve durum
        val pair = u.row()
        pair.gravity = Gravity.CENTER
        pair.addView(AvatarView(this, Store.myName.take(1), C.of(Store.me), true), LinearLayout.LayoutParams(u.dp(40), u.dp(40)))
        val mid = u.text(if (together) "birlikte" else "odak", 12, C.MUTED, true)
        mid.setPadding(u.dp(10), 0, u.dp(10), 0)
        pair.addView(mid)
        pair.addView(AvatarView(this, Store.partnerName.take(1), C.of(Store.partner), isOnline()), LinearLayout.LayoutParams(u.dp(40), u.dp(40)))
        c.put(pair, 0, u, ViewGroup.LayoutParams.WRAP_CONTENT)

        val t = u.title(subject, 24)
        t.gravity = Gravity.CENTER
        c.put(t, 12, u)
        if (sub.isNotBlank()) {
            val s2 = u.text(sub, 14, C.MUTED)
            s2.gravity = Gravity.CENTER
            c.put(s2, 2, u)
        }

        val ringBox = FrameLayout(this)
        val ring = RingView(this)
        ring.orbit = together
        ring.colorA = C.of(Store.me)
        ring.colorB = C.of(Store.partner)
        ringBox.addView(ring, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val time = u.title("00:00", 46)
        time.gravity = Gravity.CENTER
        ringBox.addView(time, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val rlp = LinearLayout.LayoutParams(u.dp(210), u.dp(210))
        rlp.topMargin = u.dp(14)
        c.addView(ringBox, rlp)
        u.breathe(time, 1.03f, 2000)

        val notice = u.text("Odaktan çıkarsan ya da yarıda bırakırsan ${Store.partnerName}'e bildirilir. Ekranı kapatmak sorun değil.", 12, C.MUTED)
        notice.gravity = Gravity.CENTER
        c.put(notice, 8, u)

        val pl = u.text(partnerFocusText(), 13, C.of(Store.partner), true)
        pl.gravity = Gravity.CENTER
        partnerLabel = pl
        c.put(pl, 10, u)

        val ctrl = u.row()
        if (!together) {
            val paused = Store.pausedRemain > 0L
            ctrl.side(u.ghost(if (paused) "Devam et" else "Yemek molası") {
                if (Store.pausedRemain > 0L) {
                    Store.focusEnd = Store.now() + Store.pausedRemain
                    Store.pausedRemain = 0L
                } else {
                    Store.pausedRemain = (Store.focusEnd - Store.now()).coerceAtLeast(1000L)
                    Store.focusEnd = 0L
                }
                show("focus", false)
            })
        }
        ctrl.side(u.ghost(if (Store.lockEnabled()) "Erken çık (veli)" else "Odağı bitir") {
            if (Store.lockEnabled()) {
                askPin {
                    Store.inFocus = false
                    Store.focusEnd = 0L
                    Store.pausedRemain = 0L
                    Store.log("Odak veli şifresiyle erken bitirildi")
                    Net.message("odağı veli izniyle erken bitirdi", "escape")
                    Net.sync()
                    show("home")
                }
                return@ghost
            }
            AlertDialog.Builder(this).setTitle("Odak bitirilsin mi?")
                .setMessage("Bu blok tamamlanmış sayılmaz ve ${Store.partnerName}'e bildirilir.")
                .setPositiveButton("Bitir") { _, _ ->
                    val leftMin = ((Store.focusEnd - Store.now()) / 60_000L).coerceAtLeast(0L)
                    Net.message("odağı yarıda bıraktı ($leftMin dk kala)", "escape")
                    Store.inFocus = false
                    Store.focusEnd = 0L
                    Store.pausedRemain = 0L
                    Net.sync()
                    show("home")
                }
                .setNegativeButton("Devam", null).show()
        }, 1f, if (together) 0 else 8, u)
        c.put(ctrl, 12, u)
        if (Store.lockEnabled()) {
            c.put(u.link("Veli: telefonu ekran kapanana kadar serbest bırak", C.LIME) { askPin { Auth.freePhone(this) } }, 2, u)
        }

        // Çalışırken sohbet
        val chatCard = u.card()
        val chr = u.row()
        chr.side(u.text("Sohbet", 13, C.MUTED, true))
        val five = u.text("Beşlik çak", 12, C.of(Store.me), true)
        five.setPadding(u.dp(10), u.dp(6), 0, u.dp(6))
        five.setOnClickListener { sendNudge() }
        u.bouncy(five)
        chr.addView(five)
        chatCard.addView(chr)
        val list = u.col()
        chatCard.put(list, 6, u)
        c.put(chatCard, 14, u)

        val v = page(c, null, chatInputBar(false))
        chatList = list
        fillChat(limit = 8)

        val tick = object : Runnable {
            override fun run() {
                val left = if (Store.pausedRemain > 0L) Store.pausedRemain else Store.focusEnd - Store.now()
                if (left <= 0L && Store.pausedRemain <= 0L) {
                    show("finished")
                    return
                }
                time.text = mmss(left)
                ring.progress = 1f - left.toFloat() / total.toFloat()
                h.postDelayed(this, 1000)
            }
        }
        ticker = tick
        tick.run()
        return v
    }

    private fun stopTicker() {
        ticker?.let { h.removeCallbacks(it) }
        ticker = null
    }

    private fun finishedScreen(): View {
        val c = u.col()
        c.gravity = Gravity.CENTER_HORIZONTAL
        val b = focusBlock()
        c.put(u.space(60), 0, u)
        val t = u.title("Bitti", 40)
        t.gravity = Gravity.CENTER
        t.setTextColor(C.of(Store.me))
        c.put(t, 0, u)
        h.postDelayed({ if (screen == "finished") confetti() }, 250)
        val mins = ((Store.focusEnd - Store.focusStart) / 60_000L).coerceAtLeast(1L)
        val extra = if (Store.focusKind == "oda") " Şimdi 5 dakika mola, sohbet açık." else ""
        val s = u.text("$mins dakika odaklandın.$extra", 16, C.SOFT)
        s.gravity = Gravity.CENTER
        c.put(s, 10, u)
        if (b == null || b.kind == "mini") {
            c.put(u.button("Tamam", C.LIME, C.BG) { complete(false) }, 40, u)
        } else {
            val q = u.text("Bu konu nasıldı?", 15, C.TEXT, true)
            q.gravity = Gravity.CENTER
            c.put(q, 40, u)
            c.put(u.button("Anladım", C.TEXT, C.BG) { complete(false) }, 12, u)
            c.put(u.button("Zorlandım", C.ORANGE_DARK, C.ORANGE) { complete(true) }, 10, u)
            val note = u.text("Zorlandım dersen bu konu cumartesi tekrar gelir. ${Store.partnerName}'den yardım da isteyebilirsin.", 12, C.MUTED)
            note.gravity = Gravity.CENTER
            c.put(note, 10, u)
        }
        return page(c)
    }

    private fun complete(hard: Boolean) {
        val date = Store.parse(Store.focusDate)
        val mins = ((Store.focusEnd - Store.focusStart) / 60_000L).coerceAtLeast(1L)
        val kind = Store.focusKind
        var label = "Serbest çalışma"
        if (kind == "ilerlet") {
            Store.setIlerletDone(date)
            label = "ilerlet.com dersi"
        } else {
            val day = Store.day(date)
            val b = day.blocks.getOrNull(Store.focusIdx)
            if (b != null && !b.done) {
                b.done = true
                label = Plan.short(b.subj)
                if (b.kind == "odev") {
                    val list = Store.homeworks()
                    list.find { it.id == b.hw }?.let { it.blocksLeft = it.blocksLeft - 1 }
                    Store.saveHomeworks(list.filter { it.blocksLeft > 0 })
                }
                if (hard) {
                    val hl = Store.hard()
                    val topic = Plan.topicText(day.topic(b.subj)).ifBlank { Store.lastTopic(b.subj) }
                    hl.add(Block(b.subj, "zor", 25, note = if (topic.isNotBlank()) topic else "Zorlandığın konu"))
                    Store.saveHard(hl)
                }
                Store.saveDay(date, day)
            }
        }
        if (Store.lockEnabled()) {
            val r = Store.rewardMin(mins)
            Store.balanceSec = Store.balanceSec + r * 60L
            Store.log("$label bitti, +$r dk telefon süresi")
            toast("+$r dk telefon süresi kazandın")
        }
        Net.add("u_${Store.me}_min_" + Store.key(date), mins)
        Net.message("bitirdi: $label ($mins dk)" + (if (hard) " · zorlandı" else ""), "system")
        Store.inFocus = false
        Store.focusEnd = 0L
        Store.pausedRemain = 0L
        Net.sync()
        show(if (kind == "oda") "chat" else "home")
    }

    // ---------- Program ----------

    private fun programScreen(): View {
        val c = u.col()
        c.put(u.title("Haftalık program", 28), 0, u)
        c.put(robotBanner(), 12, u)
        if (Store.school == "10b") {
            c.put(u.text("Önce o gün okulda işlenen dersin tekrarı, sonra ertesi günün hazırlığı. Ödev varsa ödev blokları önce gelir.", 13, C.MUTED), 6, u)
        } else {
            c.put(u.text("Programın ödevlerinden ve eklediğin periyotlardan oluşur.", 13, C.MUTED), 6, u)
        }
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        for (i in 0 until 7) {
            val d = monday.plusDays(i.toLong())
            val dow = d.dayOfWeek.value
            val isToday = d == today
            val card = if (dow == 6) u.card(C.LIME_DARK) else u.card(C.CARD, if (isToday) C.LIME else 0)
            val top = u.row()
            val nm = Plan.dayName(d) + (if (isToday) " · bugün" else "") + (if (dow == 6) " · eksik kapatma" else "")
            top.side(u.text(nm, 15, if (dow == 6) C.LIME else C.TEXT, true))
            if (Plan.isIlerletDay(dow)) top.addView(u.text("ilerlet 19:00", 12, C.BLUE))
            card.addView(top)
            val built = Store.day(d)
            val items: List<String> = if (built.exists && built.blocks.isNotEmpty()) {
                built.blocks.map { Plan.title(it, built) + if (it.done) " (tamam)" else "" }
            } else if (dow == 6) {
                listOf("Haftadan kalan bloklar", "Zorlandım denen konular")
            } else {
                Plan.template(dow).map { Plan.short(it.subj) + " · " + (if (it.kind == "mini") "${it.min} dk" else Plan.kindName(it.kind)) }
            }
            if (items.isEmpty()) card.put(u.text("· Ödev ve periyotlar", 13, C.MUTED), 4, u)
            for (s in items) card.put(u.text("· $s", 13, C.SOFT), 4, u)
            c.put(card, 10, u)
        }
        val hws = Store.homeworks()
        if (hws.isNotEmpty()) {
            c.put(u.title("Bekleyen ödevler", 18), 20, u)
            for (hw in hws) {
                c.put(u.text("· ${Plan.short(hw.subj)}: ${hw.desc.ifBlank { "ödev" }} · teslim ${Plan.dayName(Store.parse(hw.due))} · ${hw.blocksLeft} blok", 13, C.SOFT), 6, u)
            }
        }
        c.put(u.text("Cumartesiye bekleyen: ${Store.carry().size} eksik blok, ${Store.hard().size} zorlanılan konu", 13, C.MUTED), 16, u)
        return page(c, "program")
    }

    // ---------- Kurulum ----------

    private var sMe: String? = null
    private var sSchool: String? = null
    private var sUrl: String? = null
    private var sCode: String? = null

    private fun setupScreen(): View {
        val c = u.col()
        if (sMe == null) {
            sMe = Store.me
            sSchool = Store.school
            sUrl = Store.url
            sCode = Store.code
        }
        c.put(u.title(if (Store.setupDone) "Ayarlar" else "Odak · Birlikte", 28), 0, u)
        c.put(u.text("Abdullah ve Cemre birlikte çalışsın: ortak odak odası, sohbet, soru yarışması.", 14, C.MUTED), 6, u)

        val url = u.input("Sunucu adresi (/exec ile biter)", sUrl ?: "")
        val code = u.input("Oda kodu", sCode ?: "")
        fun keep() {
            sUrl = url.text.toString()
            sCode = code.text.toString()
        }

        c.put(u.text("Sen kimsin?", 14, C.TEXT, true), 20, u)
        c.put(choiceRow(listOf("abdullah" to "Abdullah", "cemre" to "Cemre"), { sMe ?: "abdullah" }, {
            keep()
            sMe = it
            show("setup")
        }, size = 16), 8, u)

        if (sMe == "abdullah") {
            val card = u.card()
            card.put(u.text("Ankara Atatürk Lisesi 10-B ders programı ve ilerlet.com dersleri (Pzt–Prş 19:00) programına otomatik eklenir.", 13, C.SOFT), 0, u)
            c.put(card, 10, u)
        } else {
            c.put(u.text("Ders programı", 14, C.TEXT, true), 20, u)
            c.put(choiceRow(listOf("10b" to "10-B programı", "none" to "Programsız"), { sSchool ?: "none" }, { sSchool = it }, size = 14), 8, u)
            c.put(u.text("10-B: Ankara Atatürk Lisesi 10-B ders programına göre otomatik plan. Programsız: sadece ödevler ve eklediğin periyotlar.", 12, C.MUTED), 6, u)
        }

        c.put(u.text("Sunucu", 14, C.TEXT, true), 20, u)
        c.put(url, 8, u)
        c.put(code, 8, u)
        c.put(u.text("İki telefona da aynı adres ve kod girilir.", 12, C.MUTED), 6, u)

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            c.put(u.ghost("Bildirimlere izin ver (mesaj ve davetler için)") {
                keep()
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }, 16, u)
        }

        c.put(u.button(if (Store.setupDone) "Kaydet" else "Başla", C.LIME, C.BG) {
            if (url.text.isBlank() || code.text.isBlank()) {
                toast("Sunucu adresi ve oda kodu gerekli")
            } else {
                val me = sMe ?: "abdullah"
                val first = !Store.setupDone
                val changedMe = Store.me != me
                Store.me = me
                if (me == "abdullah") {
                    Store.school = "10b"
                    Store.ilerlet = true
                } else {
                    Store.school = sSchool ?: "none"
                    Store.ilerlet = false
                }
                Store.url = url.text.toString().trim()
                Store.code = code.text.toString().trim()
                if (changedMe) {
                    Store.lastMsgId = 0L
                    Store.msgs = JSONArray()
                }
                Store.setupDone = true
                sMe = null
                if (first) Net.message("Odak'a katıldı", "system")
                Net.sync()
                show("home")
            }
        }, 22, u)
        if (Store.setupDone) c.put(u.link("Geri") { sMe = null; show("home") }, 4, u)
        return page(c)
    }

    // ---------- Program robotu ----------

    private val rMsgs = mutableListOf<Pair<String, String>>()
    private var rStep = "goal"
    private var rGoal = "sinav"
    private val rSubjects = mutableSetOf<String>()
    private var rDays = 3
    private var rMinutes = 50
    private var rTopics = ""
    private var rPlan: List<RobotItem> = emptyList()
    private var rBusy = false

    private fun robotSay(t: String) = rMsgs.add(Pair("robot", t))
    private fun meSay(t: String) = rMsgs.add(Pair("me", t))

    private fun robotReset() {
        rMsgs.clear()
        rSubjects.clear()
        rPlan = emptyList()
        rTopics = ""
        rStep = "goal"
        robotSay("Merhaba ${Store.myName}! Sana bir çalışma programı hazırlayayım. Ne için plan yapalım? İstersen aşağıya kendi cümlenle de yazabilirsin.")
    }

    private fun robotScreen(): View {
        if (rMsgs.isEmpty()) robotReset()
        val c = u.col()
        val head = u.row()
        val face = RobotFace(this)
        face.talking = rBusy
        head.addView(face, LinearLayout.LayoutParams(u.dp(58), u.dp(58)))
        val hc = u.col()
        hc.setPadding(u.dp(12), 0, 0, 0)
        hc.addView(u.title("Program robotu", 22))
        hc.addView(u.text(if (rBusy) "düşünüyor..." else "sınav, ödev ve haftalık plan", 12, C.LILAC))
        head.side(hc)
        val reset = u.text("Baştan", 13, C.MUTED, true)
        reset.setPadding(u.dp(10), u.dp(10), 0, u.dp(10))
        reset.setOnClickListener { robotReset(); show("robot") }
        head.addView(reset)
        c.addView(head)

        for ((i, m) in rMsgs.withIndex()) {
            val mine = m.first == "me"
            val bubble = u.col(0)
            bubble.setPadding(u.dp(14), u.dp(10), u.dp(14), u.dp(10))
            bubble.background = u.shape(if (mine) C.darkOf(Store.me) else C.CARD, 18, if (mine) 0 else C.LILAC, if (mine) 0 else 1)
            bubble.addView(u.text(m.second, 15, C.TEXT))
            val row = LinearLayout(this)
            row.gravity = if (mine) Gravity.END else Gravity.START
            row.addView(bubble, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            c.put(row, if (i == 0) 14 else 8, u)
            if (i == rMsgs.size - 1) u.bounceIn(bubble, 120)
        }

        if (rBusy) {
            c.put(u.text("Robot planı hazırlıyor...", 13, C.LILAC), 10, u)
        } else {
            c.put(robotStepView(), 12, u)
        }
        val v = page(c, null, robotInput())
        return v
    }

    private fun robotStepView(): View {
        val box = u.col()
        when (rStep) {
            "goal" -> box.addView(choiceRow(Robot.GOALS, { "" }, { k ->
                rGoal = k
                meSay(Robot.GOALS.first { it.first == k }.second)
                rStep = "subjects"
                robotSay(if (k == "sinav") "Hangi derslerin sınavı var? Birden fazla seçebilirsin." else "Hangi dersler olsun? Birden fazla seçebilirsin.")
                show("robot", false)
            }, C.LILAC, 12))
            "subjects" -> {
                val names = Plan.DERSLER
                for (rowStart in names.indices step 3) {
                    val r = u.row()
                    for (j in rowStart until minOf(rowStart + 3, names.size)) {
                        val d = names[j]
                        val sel = d in rSubjects
                        val t = u.text(Plan.short(d), 13, if (sel) C.BG else C.TEXT, true)
                        t.gravity = Gravity.CENTER
                        t.minHeight = u.dp(44)
                        t.background = if (sel) u.shape(C.LILAC, 10) else u.shape(C.BG, 10, C.LINE, 1)
                        t.setOnClickListener {
                            if (d in rSubjects) rSubjects.remove(d) else rSubjects.add(d)
                            show("robot", false)
                        }
                        r.side(t, 1f, if (j == rowStart) 0 else 6, u)
                    }
                    for (k in 0 until (3 - minOf(3, names.size - rowStart))) r.side(View(this), 1f, 6, u)
                    box.put(r, if (rowStart == 0) 0 else 6, u)
                }
                box.put(u.button(if (rSubjects.isEmpty()) "Ders seç" else "Tamam (${rSubjects.size} ders)", if (rSubjects.isEmpty()) C.TRACK else C.LILAC, C.BG) {
                    if (rSubjects.isEmpty()) return@button
                    meSay(rSubjects.joinToString(", ") { Plan.short(it) })
                    if (rGoal == "hafta") {
                        rStep = "minutes"
                        robotSay("Günde ne kadar çalışabilirsin?")
                    } else {
                        rStep = "date"
                        robotSay(if (rGoal == "sinav") "Sınav ne zaman?" else "Kaç günde bitirelim?")
                    }
                    show("robot", false)
                }, 10, u)
            }
            "date" -> {
                val opts = listOf(1 to "Yarın", 2 to "2 gün", 3 to "3 gün", 4 to "4 gün", 5 to "5 gün", 7 to "1 hafta", 10 to "10 gün", 14 to "2 hafta")
                for (rowStart in opts.indices step 4) {
                    val part = opts.subList(rowStart, minOf(rowStart + 4, opts.size)).map { it.first.toString() to it.second }
                    box.put(choiceRow(part, { "" }, { k ->
                        rDays = k.toInt()
                        val label = opts.first { it.first == rDays }.second
                        meSay(if (rGoal == "sinav") "Sınav $label sonra" else label)
                        rStep = "minutes"
                        robotSay("Günde ne kadar çalışabilirsin?")
                        show("robot", false)
                    }, C.LILAC, 12), if (rowStart == 0) 0 else 6, u)
                }
            }
            "minutes" -> box.addView(choiceRow(listOf("25", "50", "75", "100").map { it to "$it dk" }, { "" }, { k ->
                rMinutes = k.toInt()
                meSay("Günde $k dakika")
                rStep = "topics"
                robotSay("Özellikle çalışmak istediğin konular var mı? Yaz ya da geç.")
                show("robot", false)
            }, C.LILAC, 13))
            "topics" -> {
                val e = u.input("Ör. Newton yasaları, fonksiyonlar", rTopics)
                box.addView(e)
                val r = u.row()
                r.side(u.button("Planı hazırla", C.LILAC, C.BG) {
                    rTopics = e.text.toString().trim()
                    meSay(if (rTopics.isBlank()) "Konu yok, genel plan olsun" else rTopics)
                    robotGenerate()
                })
                r.side(u.ghost("Geç") {
                    rTopics = ""
                    meSay("Geç")
                    robotGenerate()
                }, 1f, 8, u)
                box.put(r, 8, u)
            }
            "result" -> {
                val byDay = rPlan.groupBy { it.date }
                for ((date, list) in byDay) {
                    val card = u.card(C.CARD, C.LILAC)
                    card.put(u.text(Plan.dayName(date) + " · " + date.dayOfMonth + " " + date.month.getDisplayName(java.time.format.TextStyle.FULL, Plan.TR), 14, C.LILAC, true), 0, u)
                    for (it in list) {
                        card.put(u.text("· ${Plan.short(it.subj)} · ${Plan.KINDS.firstOrNull { k -> k.first == it.kind }?.second ?: it.kind} · ${it.min} dk", 14, C.TEXT), 6, u)
                        if (it.note.isNotBlank()) card.put(u.text("  ${it.note}", 12, C.MUTED), 2, u)
                    }
                    box.put(card, 8, u)
                }
                box.put(u.button("Programa ekle (${rPlan.size} blok)", C.LILAC, C.BG) {
                    val n = Robot.apply(rPlan)
                    meSay("Programa ekle")
                    robotSay("Ekledim! $n blok programında. Bugünkü bloklar Bugün ekranında, diğerleri Program sekmesinde. Başarılar!")
                    rStep = "done"
                    rPlan = emptyList()
                    confetti()
                    Net.sync()
                    show("robot", false)
                }, 12, u)
                box.put(u.ghost("Baştan yap") { robotReset(); show("robot") }, 8, u)
            }
            "done" -> {
                val r = u.row()
                r.side(u.button("Bugüne git", C.TEXT, C.BG) { show("home") })
                r.side(u.ghost("Yeni plan") { robotReset(); show("robot") }, 1f, 8, u)
                box.addView(r)
            }
        }
        return box
    }

    private fun robotInput(): View {
        val bottom = u.col()
        bottom.setPadding(u.dp(12), u.dp(8), u.dp(12), u.dp(8))
        bottom.setBackgroundColor(C.BG)
        val r = u.row()
        val input = u.input("Robota yaz: \"Cuma fizik sınavım var\"")
        input.maxLines = 3
        r.side(input)
        val b = u.button("Sor", C.LILAC, C.BG, 46) {
            val tx = input.text.toString().trim()
            if (tx.isNotEmpty() && !rBusy) {
                input.setText("")
                meSay(tx)
                robotAsk()
            }
        }
        val lp = LinearLayout.LayoutParams(u.dp(76), ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = u.dp(8)
        r.addView(b, lp)
        bottom.addView(r)
        return bottom
    }

    /** Adımlarla toplanan bilgilerle plan yapar: önce yapay zekâ, olmazsa kurallar. */
    private fun robotGenerate() {
        val until = today.plusDays(rDays.toLong())
        val summary = "Hedef: " + Robot.GOALS.first { it.first == rGoal }.second +
            ". Dersler: " + rSubjects.joinToString(", ") { Plan.short(it) } +
            (if (rGoal != "hafta") ". Bitiş/sınav tarihi: ${Store.key(until)} (${Plan.dayName(until)})" else ". Önümüzdeki 7 gün") +
            ". Günde $rMinutes dakika." + (if (rTopics.isNotBlank()) " Konular: $rTopics." else "")
        robotAsk(summary)
    }

    private fun robotAsk(extra: String? = null) {
        val local = { 
            if (rSubjects.isNotEmpty()) {
                rPlan = Robot.localPlan(rGoal, rSubjects.toList(), rDays, rMinutes, rTopics)
                robotSay("Planın hazır. Önce konuları tekrar ettim, sona doğru soru çözümü koydum. İstersen programa ekleyebilirsin.")
                rStep = "result"
            } else {
                robotSay("Şu an yapay zekâya bağlanamadım. Yukarıdaki adımlarla birlikte planlayalım: önce ne için plan yapacağımızı seç.")
                if (rStep == "result" || rStep == "done") rStep = "goal"
            }
        }
        if (!Net.ready()) {
            local()
            show("robot", false)
            return
        }
        rBusy = true
        show("robot", false)
        val hist = JSONArray()
        for ((role, text) in rMsgs.takeLast(12)) hist.put(JSONObject().put("rol", if (role == "me") "ogrenci" else "robot").put("metin", text))
        if (extra != null) hist.put(JSONObject().put("rol", "ogrenci").put("metin", extra))
        Net.robot(hist) { r ->
            rBusy = false
            val plan = Robot.parseAi(r.optJSONArray("plan"))
            val msg = r.optString("mesaj", "")
            if (r.optBoolean("ok") && (plan.isNotEmpty() || msg.isNotBlank())) {
                if (msg.isNotBlank()) robotSay(msg)
                if (plan.isNotEmpty()) {
                    rPlan = plan
                    rStep = "result"
                }
            } else {
                local()
            }
            if (screen == "robot") show("robot", false)
        }
    }

    // ---------- Veli paneli ----------

    private fun parentScreen(): View {
        val c = u.col()
        c.put(u.text("Veli paneli · son 7 gün", 13, C.MUTED), 0, u)
        c.put(u.title("${Store.myName} nasıl gidiyor?"), 4, u)
        val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val days = week.map { Store.day(it) }
        val focusMin = days.sumOf { d -> d.blocks.filter { it.done }.sumOf { it.min } }
        val doneB = days.sumOf { d -> d.blocks.count { it.done } }
        val allB = days.sumOf { it.blocks.size }
        val esc = week.sumOf { Store.escapes(it) }
        val ilr = week.count { Store.ilerletDone(it) }
        val ilrDays = week.count { Plan.isIlerletDay(it.dayOfWeek.value) && !it.isAfter(today) }

        val g1 = u.row(); g1.side(stat("Odak süresi", "${focusMin / 60} sa ${focusMin % 60} dk")); g1.side(stat("Biten blok", "$doneB / $allB"), 1f, 10, u)
        val g2 = u.row(); g2.side(stat("Kaçış denemesi", "$esc", esc > 0)); g2.side(stat("ilerlet.com", "$ilr / $ilrDays ders"), 1f, 10, u)
        c.put(g1, 16, u); c.put(g2, 10, u)

        val subj = mutableMapOf<String, Int>()
        days.forEach { d -> d.blocks.filter { it.done }.forEach { subj[it.subj] = (subj[it.subj] ?: 0) + it.min } }
        val sc = u.card()
        sc.put(u.text("Derslere göre", 15, C.TEXT, true), 0, u)
        if (subj.isEmpty()) sc.put(u.text("Henüz tamamlanan blok yok.", 13, C.MUTED), 8, u)
        val maxS = maxOf(1, subj.values.maxOrNull() ?: 1)
        for ((s, m) in subj.entries.sortedByDescending { it.value }) {
            val r = u.row()
            r.addView(u.text(Plan.short(s), 13), LinearLayout.LayoutParams(u.dp(90), ViewGroup.LayoutParams.WRAP_CONTENT))
            r.side(u.bar(m.toFloat() / maxS, C.BLUE))
            r.addView(u.text("  $m dk", 12, C.MUTED))
            sc.put(r, 10, u)
        }
        c.put(sc, 12, u)

        c.put(u.text("Ayarlar", 15, C.TEXT, true), 20, u)
        c.put(u.ghost("Bonus süre ver (+15 dk)") {
            Store.balanceSec = Store.balanceSec + 15 * 60L; Store.log("Veli 15 dk bonus verdi"); toast("+15 dk eklendi")
        }, 8, u)
        c.put(u.ghost("Telefonu ekran kapanana kadar serbest bırak") { Auth.freePhone(this) }, 8, u)
        c.put(u.ghost("Bugünkü programı düzenle") { show("plan") }, 8, u)
        c.put(u.ghost(if (Store.bioOn) "Parmak izi girişi: açık (kapat)" else "Parmak izi girişi: kapalı (aç)") {
            if (Store.bioOn) {
                Store.bioOn = false
                show("parent")
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Parmak izi girişi")
                    .setMessage("Android hangi parmağın okutulduğunu uygulamaya söylemez. Bu telefonda kayıtlı her parmak izi veli girişini açar.\n\nAbdullah'ın parmak izi bu telefonda kayıtlıysa onu Ayarlar > Güvenlik > Parmak izleri bölümünden silmeden bunu açma. Şifre her zaman çalışmaya devam eder.")
                    .setPositiveButton("Anladım, aç") { _, _ -> Store.bioOn = true; Store.log("Parmak izi girişi açıldı"); show("parent") }
                    .setNegativeButton("Vazgeç", null)
                    .show()
            }
        }, 8, u)
        c.put(u.ghost("Eğlence uygulamalarını seç (${Store.funApps.size})") { pickerMode = "fun"; show("picker") }, 8, u)
        c.put(u.ghost("Odakta izinli ek uygulamalar (${Store.extraAllowed.size})") { pickerMode = "allow"; show("picker") }, 8, u)
        c.put(u.ghost("Ödül oranı: 25 dk = ${Store.rewardPerBlock} dk") {
            Store.rewardPerBlock = when (Store.rewardPerBlock) { 5 -> 10; 10 -> 15; else -> 5 }
            show("parent")
        }, 8, u)
        c.put(u.ghost("Ayarları 10 dakika aç") {
            Store.settingsUntil = System.currentTimeMillis() + 10 * 60_000L; toast("Ayarlar 10 dakika açık")
        }, 8, u)
        c.put(u.ghost("Ödevleri yönet (${Store.homeworks().size})") { manageHomework() }, 8, u)
        c.put(u.ghost("Veli şifresini değiştir") { changePin() }, 8, u)

        c.put(u.text("Son olaylar", 15, C.TEXT, true), 20, u)
        val logs = Store.logs().take(25)
        if (logs.isEmpty()) c.put(u.text("Henüz kayıt yok.", 13, C.MUTED), 6, u)
        for ((t, x) in logs) {
            val r = u.row()
            r.addView(u.text(t, 12, C.MUTED), LinearLayout.LayoutParams(u.dp(86), ViewGroup.LayoutParams.WRAP_CONTENT))
            r.side(u.text(x, 13, C.SOFT))
            c.put(r, 6, u)
        }
        c.put(u.link("Paneli kapat") { parentOk = false; show("home") }, 12, u)
        return page(c)
    }

    private fun stat(label: String, value: String, warn: Boolean = false): View {
        val c = u.card()
        c.put(u.text(label, 12, C.MUTED), 0, u)
        c.put(u.text(value, 20, if (warn) C.ORANGE else C.TEXT, true), 4, u)
        return c
    }

    private fun manageHomework() {
        val list = Store.homeworks()
        if (list.isEmpty()) { toast("Kayıtlı ödev yok"); return }
        val labels = list.map { "${Plan.short(it.subj)} · ${it.desc.ifBlank { "ödev" }} (${it.blocksLeft} blok)" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Silmek istediğin ödeve dokun")
            .setItems(labels) { _, which ->
                val l = Store.homeworks()
                if (which in l.indices) {
                    Store.log("Veli ödevi sildi: ${Plan.short(l[which].subj)}")
                    l.removeAt(which)
                    Store.saveHomeworks(l)
                    if (Store.day(today).entered) Plan.build(today)
                }
                show("parent")
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun changePin() {
        val e = u.input("Yeni şifre (en az 4 rakam)", numeric = true)
        val box = u.col(20); box.addView(e)
        AlertDialog.Builder(this).setTitle("Yeni veli şifresi").setView(box)
            .setPositiveButton("Kaydet") { _, _ ->
                val p = e.text.toString()
                if (p.length >= 4) { Store.pin = p; toast("Şifre değişti") } else toast("En az 4 rakam olmalı")
            }
            .setNegativeButton("Vazgeç", null).show()
    }

    // ---------- Uygulama seçici ----------

    private fun pickerScreen(): View {
        val c = u.col()
        val fun_ = pickerMode == "fun"
        c.put(u.title(if (fun_) "Eğlence uygulamaları" else "Odakta izinli uygulamalar", 24), 0, u)
        c.put(u.text(
            if (fun_) "Seçilen uygulamalar sadece kazanılmış süreyle açılır. Oyunları ve sosyal medyayı seç."
            else "Seçilen uygulamalar odak sırasında da açık kalır (ör. ilerlet.com uygulaması, sözlük).",
            13, C.MUTED), 6, u)
        val pm = packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(i, 0)
            .map { Pair(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase(Plan.TR) }
        val current = if (fun_) Store.funApps else Store.extraAllowed
        val boxes = mutableListOf<Pair<String, CheckBox>>()
        for ((pkg, label) in apps) {
            val cb = CheckBox(this)
            cb.text = label
            cb.setTextColor(C.TEXT)
            cb.textSize = 15f
            cb.isChecked = pkg in current
            cb.minHeight = u.dp(48)
            cb.buttonTintList = android.content.res.ColorStateList.valueOf(C.LIME)
            boxes.add(Pair(pkg, cb))
            c.put(cb, 2, u)
        }
        c.put(u.button("Kaydet", C.LIME, C.BG) {
            val sel = boxes.filter { it.second.isChecked }.map { it.first }.toSet()
            if (fun_) Store.funApps = sel else Store.extraAllowed = sel
            Store.log(if (fun_) "Eğlence uygulamaları güncellendi (${sel.size})" else "İzinli uygulamalar güncellendi (${sel.size})")
            show(if (Store.lockReady) "parent" else "lock")
        }, 16, u)
        return page(c)
    }

    // ---------- Kurulum ----------

    private fun adminOn(): Boolean {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(ComponentName(this, AdminReceiver::class.java))
    }

    private fun batteryOk(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun notifOk(): Boolean =
        Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun lockSetupScreen(): View {
        val c = u.col()
        c.put(u.title("Kilit kurulumu", 28), 0, u)
        c.put(u.text("Bu adımları veli yapmalı. Hepsi bir kere yapılır.", 14, C.MUTED), 6, u)

        // 1. Veli şifresi
        val s1 = step(1, "Veli şifresi", Store.pin.isNotEmpty())
        if (Store.pin.isEmpty()) {
            val p1 = u.input("Şifre (en az 4 rakam)", numeric = true)
            val p2 = u.input("Şifre tekrar", numeric = true)
            s1.put(p1, 10, u); s1.put(p2, 8, u)
            s1.put(u.ghost("Şifreyi kaydet") {
                val a = p1.text.toString(); val b = p2.text.toString()
                when {
                    a.length < 4 -> toast("En az 4 rakam olmalı")
                    a != b -> toast("Şifreler aynı değil")
                    else -> { Store.pin = a; show("lock") }
                }
            }, 10, u)
        }
        c.put(s1, 16, u)

        // 2. Erişilebilirlik
        val on = GuardService.isOn(this)
        val s2 = step(2, "Odak korumasını aç", on)
        if (!on) {
            s2.put(u.text("Açılan ekranda Yüklü uygulamalar > Odak'a gir ve aç.\n\nSeçenek gri ve açılmıyorsa: Ayarlar > Uygulamalar > Odak > sağ üstteki üç nokta > Kısıtlanmış ayarlara izin ver. Sonra tekrar dene.", 13, C.SOFT), 8, u)
            s2.put(u.ghost("Erişilebilirlik ayarlarını aç") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }, 10, u)
            s2.put(u.ghost("Odak uygulama bilgisini aç") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }, 8, u)
        }
        c.put(s2, 12, u)

        // 3. Cihaz yöneticisi
        val ad = adminOn()
        val s3 = step(3, "Silinmeye karşı koru", ad)
        if (!ad) {
            s3.put(u.text("Odak veli izni olmadan silinemesin diye cihaz yöneticisi olarak etkinleştir.", 13, C.SOFT), 8, u)
            s3.put(u.ghost("Cihaz yöneticisini etkinleştir") {
                val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(this, AdminReceiver::class.java))
                i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Odak'ın veli izni olmadan silinmesini engeller.")
                startActivity(i)
            }, 10, u)
        }
        c.put(s3, 12, u)

        // 4. Bildirim ve pil
        val ok4 = notifOk() && batteryOk()
        val s4 = step(4, "Bildirimler ve pil ayarı", ok4)
        if (!ok4) {
            s4.put(u.text("Samsung pil tasarrufu Odak'ı kapatmasın diye bu iki izni ver.", 13, C.SOFT), 8, u)
            if (!notifOk()) s4.put(u.ghost("Bildirim izni ver") {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }, 10, u)
            if (!batteryOk()) s4.put(u.ghost("Pil kısıtlamasını kaldır") {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }, 8, u)
        }
        c.put(s4, 12, u)

        // 5. Eğlence uygulamaları
        val n = Store.funApps.size
        val s5 = step(5, "Eğlence uygulamalarını seç", n > 0)
        s5.put(u.text(if (n > 0) "$n uygulama seçildi. Bunlar sadece kazanılmış süreyle açılır." else "Oyunları ve sosyal medyayı seç. Bunlar sadece kazanılmış süreyle açılır.", 13, C.SOFT), 8, u)
        s5.put(u.ghost(if (n > 0) "Seçimi değiştir" else "Uygulamaları seç") { pickerMode = "fun"; show("picker") }, 10, u)
        c.put(s5, 12, u)

        val ready = Store.pin.isNotEmpty() && on && ad
        c.put(u.button(if (ready) "Kurulumu bitir" else "Önce 1, 2 ve 3. adımları tamamla", if (ready) C.LIME else C.TRACK, if (ready) C.BG else C.MUTED) {
            if (ready) {
                Store.lockReady = true
                Store.balanceSec = Store.balanceSec + 15 * 60L
                Store.log("Kilit kurulumu tamamlandı")
                show("home")
            }
        }, 20, u)
        c.put(u.link("Şimdilik geç") { show("home") }, 6, u)
        return page(c)
    }

    private fun step(n: Int, title: String, done: Boolean): LinearLayout {
        val card = u.card(C.CARD, if (done) C.LIME else 0)
        val r = u.row()
        r.side(u.text("$n. $title", 16, C.TEXT, true))
        r.addView(u.text(if (done) "Tamam" else "Bekliyor", 13, if (done) C.LIME else C.MUTED, true))
        card.addView(r)
        return card
    }

    private fun guardOffScreen(): View {
        if (Store.guardOffAt == 0L) {
            Store.guardOffAt = System.currentTimeMillis()
            Store.log("Koruma kapalı bulundu")
        }
        val c = u.col()
        c.put(u.space(40), 0, u)
        c.put(u.title("Odak koruması kapalı", 28), 0, u)
        c.put(u.text("Program ve ödüller koruma açıkken çalışır. Bu durum veli panelinde görünür.", 15, C.SOFT), 10, u)
        c.put(u.button("Korumayı aç", C.LIME, C.BG) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }, 24, u)
        return page(c)
    }


    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when (screen) {
            "focus", "finished", "home" -> moveTaskToBack(true)
            "setup" -> if (Store.setupDone) { sMe = null; show("home") } else moveTaskToBack(true)
            "askq" -> show("questions")
            "propose" -> show("together")
            "picker" -> show(if (Store.lockReady) "parent" else "lock")
            else -> show("home")
        }
    }
}
