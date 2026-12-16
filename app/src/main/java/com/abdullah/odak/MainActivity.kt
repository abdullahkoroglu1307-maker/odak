package com.abdullah.odak

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalTime

class MainActivity : Activity() {

    private lateinit var u: Ui
    private lateinit var root: FrameLayout
    private var screen = "home"
    private val h = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null
    private var pickerMode = "fun"
    private var parentOk = false

    private val today: LocalDate get() = LocalDate.now()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        u = Ui(this)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG
        root = FrameLayout(this)
        root.setBackgroundColor(C.BG)
        setContentView(root)
        ReminderReceiver.schedule(this)
    }

    override fun onResume() {
        super.onResume()
        Sync.onUpdate = {
            if (screen in setOf("home", "program", "rewards", "focus", "finished", "parent")) route()
        }
        route()
        Sync.now()
    }

    override fun onPause() {
        stopTicker()
        Sync.onUpdate = null
        Sync.now()
        super.onPause()
    }

    private fun route() {
        if (!Store.setupDone) {
            show("setup"); return
        }
        if (!GuardService.isOn(this)) {
            show("guardoff"); return
        }
        if (Store.inFocus) {
            show(if (Store.lockActive()) "focus" else "finished"); return
        }
        if (screen in setOf("setup", "guardoff", "focus", "finished")) screen = "home"
        if ((screen == "parent" || screen == "plan") && !parentOk) screen = "home"
        show(screen)
    }

    private fun show(name: String) {
        stopTicker()
        screen = name
        root.removeAllViews()
        val v: View = when (name) {
            "setup" -> setupScreen()
            "guardoff" -> guardOffScreen()
            "entry" -> entryScreen()
            "focus" -> focusScreen()
            "finished" -> finishedScreen()
            "program" -> programScreen()
            "rewards" -> rewardsScreen()
            "parent" -> parentScreen()
            "picker" -> pickerScreen()
            "plan" -> planScreen()
            else -> homeScreen()
        }
        root.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    // ---------- Ortak yerleşim ----------

    private fun page(content: LinearLayout, nav: String? = null): View {
        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(this)
        sv.isFillViewport = true
        content.setPadding(u.dp(20), u.dp(24), u.dp(20), u.dp(28))
        sv.addView(content)
        outer.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (nav != null) outer.addView(navBar(nav))
        return outer
    }

    private fun navBar(active: String): View {
        val bar = u.row()
        bar.setBackgroundColor(C.BG)
        bar.setPadding(u.dp(8), u.dp(6), u.dp(8), u.dp(10))
        val items = listOf("home" to "Bugün", "program" to "Program", "rewards" to "Ödüller", "parent" to "Veli")
        for ((key, label) in items) {
            val t = u.text(label, 13, if (key == active) C.LIME else C.MUTED, key == active)
            t.gravity = Gravity.CENTER
            t.minHeight = u.dp(48)
            t.setOnClickListener {
                if (key == "parent") askPin { parentOk = true; show("parent") } else show(key)
            }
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

    private fun balanceCard(): View {
        val c = u.card(C.LIME, pad = 18)
        c.put(u.text("Kazanılmış telefon süren", 13, C.BG, true), 0, u)
        c.put(u.title(Store.balanceText(), 38).also { it.setTextColor(C.BG) }, 2, u)
        if (Store.balanceSec < 0L) {
            c.put(u.text("eFootball ek süresinden borç. Sonraki kazancından düşülür.", 12, C.BG), 4, u)
        } else if (Store.graceUntil > System.currentTimeMillis()) {
            val m = (Store.graceUntil - System.currentTimeMillis()) / 60_000L + 1
            c.put(u.text("eFootball ek süresi: $m dk kaldı", 12, C.BG, true), 4, u)
        }
        return c
    }

    private fun askPin(onOk: () -> Unit) = Auth.parent(this, u, onOk)

    private fun focusMin(): Int {
        if (Store.focusKind == "ilerlet") return 140
        return Store.day(Store.parse(Store.focusDate)).blocks.getOrNull(Store.focusIdx)?.min ?: 25
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------- Bugün ----------

    private fun homeScreen(): View {
        val c = u.col()
        val dow = today.dayOfWeek.value
        var day = Store.day(today)
        if (!Plan.needsEntry(dow) && !day.exists) {
            Plan.build(today)
            day = Store.day(today)
        }

        val head = u.row()
        val left = u.col()
        left.put(u.text(Plan.dateTitle(today), 13, C.MUTED), 0, u)
        left.put(u.title("Selam ${Store.name}", 28), 2, u)
        head.side(left)
        if (Store.streak > 0) {
            head.addView(u.chip("${Store.streak} gün seri", C.LIME_DARK, C.LIME))
        }
        c.put(head, 0, u)
        c.put(balanceCard(), 18, u)

        if (Plan.needsEntry(dow) && !day.entered) {
            val card = u.card(C.CARD, C.LIME)
            card.put(u.title("Bugün okulda ne işlendi?", 20), 0, u)
            card.put(u.text("Konuları ve varsa ödevleri gir, programın hazırlansın. 2 dakika sürer, 20 XP kazandırır.", 14, C.SOFT), 6, u)
            card.put(u.button("Konuları ve ödevleri gir", C.LIME, C.BG) { show("entry") }, 14, u)
            c.put(card, 18, u)
            c.put(templatePreview(dow), 14, u)
            return page(c, "home")
        }

        val blocks = day.blocks
        val doneCount = blocks.count { it.done }
        val hr = u.row()
        hr.side(u.title("Bugünkü program", 18))
        hr.addView(u.text("$doneCount / ${blocks.size} tamam", 13, C.MUTED))
        c.put(hr, 22, u)

        val times = Plan.times(today, blocks)
        val nextIdx = blocks.indexOfFirst { !it.done }
        blocks.forEachIndexed { i, b ->
            c.put(blockRow(times[i], Plan.title(b, day), Plan.subtitle(b, day), b.done, i == nextIdx), 8, u)
        }
        if (Plan.isIlerletDay(dow)) {
            val done = Store.ilerletDone(today)
            val r = blockRow("19:00", "ilerlet.com dersi", if (done) "Katıldın · +20 dk kazandın" else "19:00–21:20 · telefon odakta, tarayıcı açık", done, false, C.BLUE_DARK, C.BLUE)
            c.put(r, 8, u)
        }
        if (Plan.needsEntry(dow)) {
            c.put(blockRow("esnek", "Akşam yemeği", "Çağrılınca odak ekranında Yemek molası'na bas", false, false, C.BG, C.MUTED), 8, u)
        }

        if (nextIdx >= 0) {
            val b = blocks[nextIdx]
            c.put(u.button("${Plan.short(b.subj)} odağını başlat", C.TEXT, C.BG) { startFocus(nextIdx) }, 18, u)
        } else if (blocks.isNotEmpty()) {
            val done = u.card(C.LIME_DARK)
            done.put(u.text("Bugünün tüm blokları bitti. Harika iş.", 15, C.LIME, true), 0, u)
            c.put(done, 18, u)
        }
        val now = LocalTime.now()
        if (Plan.isIlerletDay(dow) && !Store.ilerletDone(today) && now.isAfter(LocalTime.of(18, 30)) && now.isBefore(LocalTime.of(21, 20))) {
            c.put(u.button("ilerlet.com dersini başlat", C.BLUE, C.BG) { startIlerlet() }, 10, u)
        }
        c.put(u.link("Ödev ekle veya konuları düzenle", C.LIME) { show("entry") }, 6, u)
        c.put(u.link("Programı düzenle (veli)") { askPin { parentOk = true; show("plan") } }, 0, u)
        return page(c, "home")
    }

    private fun templatePreview(dow: Int): View {
        val card = u.card(C.BG, C.TRACK)
        card.put(u.text("Bugünün planı", 13, C.MUTED), 0, u)
        val t = Plan.template(dow)
        for (b in t) card.put(u.text("· " + Plan.short(b.subj) + " " + Plan.kindName(b.kind).replace("mini", "${b.min} dk"), 14, C.SOFT), 4, u)
        return card
    }

    private fun blockRow(time: String, title: String, sub: String, done: Boolean, next: Boolean, bg: Int = C.CARD, timeColor: Int = C.MUTED): View {
        val r = u.row()
        r.background = if (next) u.shape(bg, 14, C.LIME, 2) else u.shape(bg, 14)
        r.setPadding(u.dp(14), u.dp(12), u.dp(14), u.dp(12))
        val tt = u.text(time, 13, if (next) C.LIME else timeColor, next)
        r.addView(tt, LinearLayout.LayoutParams(u.dp(52), ViewGroup.LayoutParams.WRAP_CONTENT))
        val mid = u.col()
        val t1 = u.text(title, 15, C.TEXT, true)
        if (done) t1.paintFlags = t1.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
        mid.addView(t1)
        mid.put(u.text(sub, 12, C.MUTED), 2, u)
        r.side(mid)
        if (done) r.addView(u.text("Tamam", 12, C.LIME, true))
        if (done) r.alpha = 0.7f
        return r
    }

    // ---------- Konu ve ödev girişi ----------

    private fun entryScreen(): View {
        val c = u.col()
        val dow = today.dayOfWeek.value
        val day = Store.day(today)
        c.put(u.text(Plan.dateTitle(today), 13, C.MUTED), 0, u)
        c.put(u.title("Bugün okulda ne işlendi?"), 4, u)

        val inputs = mutableMapOf<String, EditText>()
        val modes = mutableMapOf<String, String>()
        val lessons = Plan.school(dow)
        if (lessons.isNotEmpty()) {
            val card = u.card()
            for ((i, s) in lessons.withIndex()) {
                card.put(u.text(s, 13, C.TEXT, true), if (i == 0) 0 else 16, u)
                val raw = day.topic(s)
                modes[s] = when (raw) { Plan.BOS -> Plan.BOS; Plan.SORU -> Plan.SORU; else -> "konu" }
                val e = u.input("İşlenen konuyu yaz", if (raw.startsWith("#")) "" else raw)
                inputs[s] = e
                val opts = listOf("konu" to "Konu işlendi", Plan.SORU to "Soru çözüldü", Plan.BOS to "Ders boş")
                val chips = mutableListOf<Pair<String, TextView>>()
                fun paint() {
                    for ((k, t) in chips) {
                        val sel = modes[s] == k
                        t.background = if (sel) u.shape(C.LIME, 10) else u.shape(C.BG, 10, C.LINE, 1)
                        t.setTextColor(if (sel) C.BG else C.TEXT)
                    }
                    e.visibility = if (modes[s] == "konu") View.VISIBLE else View.GONE
                }
                val r = u.row()
                opts.forEachIndexed { j, (k, label) ->
                    val t = u.text(label, 12, C.TEXT, true)
                    t.gravity = Gravity.CENTER
                    t.minHeight = u.dp(44)
                    t.setOnClickListener { modes[s] = k; paint() }
                    chips.add(Pair(k, t))
                    r.side(t, 1f, if (j == 0) 0 else 6, u)
                }
                card.put(r, 6, u)
                card.put(e, 6, u)
                paint()
            }
            card.put(u.text("Dersler okul programından geliyor. Ders boş geçtiyse son konudan soru çözümü gelir.", 12, C.MUTED), 10, u)
            c.put(card, 16, u)
        } else {
            c.put(u.text("Bugün okul yok. Sadece ödev ekleyebilirsin.", 14, C.SOFT), 12, u)
        }

        // Ödevler
        val hr = u.row()
        hr.side(u.title("Ödevler", 18))
        c.put(hr, 22, u)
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
            card.put(u.text("${hw.blocksLeft} ödev bloğu kaldı", 12, C.MUTED), 6, u)
            c.put(card, 8, u)
        }

        // Yeni ödev formu
        val form = u.card(C.BG, C.LINE)
        form.put(u.text("Yeni ödev", 14, C.TEXT, true), 0, u)
        val subj = Spinner(this)
        subj.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Plan.DERSLER)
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
        var minutes = 50
        val opts = listOf(25, 50, 75, 100)
        val row = u.row()
        val btns = mutableListOf<TextView>()
        fun paint() {
            btns.forEachIndexed { i, t ->
                val sel = opts[i] == minutes
                t.background = if (sel) u.shape(C.BLUE, 10) else u.shape(C.BG, 10, C.LINE, 1)
                t.setTextColor(if (sel) C.BG else C.TEXT)
            }
        }
        opts.forEachIndexed { i, m ->
            val t = u.text("$m dk", 13, C.TEXT, true)
            t.gravity = Gravity.CENTER
            t.minHeight = u.dp(44)
            t.setOnClickListener { minutes = m; paint() }
            btns.add(t)
            row.side(t, 1f, if (i == 0) 0 else 6, u)
        }
        paint()
        form.put(row, 4, u)
        form.put(u.ghost("Ödevi ekle") {
            val list = Store.homeworks()
            val blocks = (minutes + 24) / 25
            list.add(Homework(Store.newId(), Plan.DERSLER[subj.selectedItemPosition], desc.text.toString().trim(), Store.key(dueDays[due.selectedItemPosition]), blocks))
            Store.saveHomeworks(list)
            saveTopics(inputs, modes, false)
            Store.log("Ödev eklendi: ${Plan.short(Plan.DERSLER[subj.selectedItemPosition])}, $minutes dk")
            toast("$blocks ödev bloğu programa eklenecek")
            show("entry")
        }, 12, u)
        c.put(form, 12, u)

        c.put(u.button("Kaydet", C.LIME, C.BG) {
            saveTopics(inputs, modes, true)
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
        val first = !day.entered
        if (finalize) day.entered = true
        Store.saveDay(today, day)
        if (finalize || day.entered) Plan.build(today)
        if (finalize && first) {
            Store.xp = Store.xp + 20
            Store.log("Günlük konu girişi yapıldı")
        }
    }

    // ---------- Odak ----------

    private fun startFocus(idx: Int) {
        val day = Store.day(today)
        if (idx !in day.blocks.indices) return
        val b = day.blocks[idx]
        Store.focusIdx = idx
        Store.focusDate = Store.key(today)
        Store.focusKind = "blok"
        Store.pausedRemain = 0L
        Store.focusEnd = System.currentTimeMillis() + b.min * 60_000L
        Store.inFocus = true
        show("focus")
        Sync.now()
    }

    private fun startIlerlet() {
        val end = LocalTime.of(21, 20)
        val now = LocalTime.now()
        val mins = java.time.Duration.between(now, end).toMinutes().coerceIn(30L, 140L)
        Store.focusIdx = -1
        Store.focusDate = Store.key(today)
        Store.focusKind = "ilerlet"
        Store.pausedRemain = 0L
        Store.focusEnd = System.currentTimeMillis() + mins * 60_000L
        Store.inFocus = true
        show("focus")
        Sync.now()
    }

    private fun focusInfo(): Pair<String, String> {
        if (Store.focusKind == "ilerlet") return Pair("ilerlet.com dersi", "Tarayıcı açık, diğer uygulamalar kapalı")
        val day = Store.day(Store.parse(Store.focusDate))
        val b = day.blocks.getOrNull(Store.focusIdx) ?: return Pair("Odak", "")
        return Pair(Plan.short(b.subj), Plan.title(b, day).substringAfter(" · ", ""))
    }

    private fun focusScreen(): View {
        val c = u.col()
        c.gravity = Gravity.CENTER_HORIZONTAL
        val (subject, sub) = focusInfo()
        val total: Long = if (Store.focusKind == "ilerlet") 140 * 60_000L else {
            val day = Store.day(Store.parse(Store.focusDate))
            (day.blocks.getOrNull(Store.focusIdx)?.min ?: 25) * 60_000L
        }

        val pill = u.chip("Telefon odakta", C.CARD, C.LIME)
        c.put(pill, 0, u, ViewGroup.LayoutParams.WRAP_CONTENT)
        val st = u.text("Şu an", 13, C.MUTED); st.gravity = Gravity.CENTER
        c.put(st, 18, u)
        val t = u.title(subject, 26); t.gravity = Gravity.CENTER
        c.put(t, 4, u)
        val s2 = u.text(sub, 15, C.MUTED); s2.gravity = Gravity.CENTER
        c.put(s2, 4, u)

        val ringBox = FrameLayout(this)
        val ring = RingView(this)
        ringBox.addView(ring, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val time = u.title("00:00", 56)
        time.gravity = Gravity.CENTER
        ringBox.addView(time, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val rlp = LinearLayout.LayoutParams(u.dp(250), u.dp(250))
        rlp.topMargin = u.dp(20)
        c.addView(ringBox, rlp)

        val kind = if (Store.focusKind == "ilerlet") "ilerlet" else (Store.day(Store.parse(Store.focusDate)).blocks.getOrNull(Store.focusIdx)?.kind ?: "tekrar")
        val stats = u.row()
        val a = u.card(); a.put(u.text("Bitirince", 12, C.MUTED), 0, u); a.put(u.text("+${Plan.rewardMin(kind, focusMin())} dk telefon", 17, C.LIME, true), 4, u)
        val b = u.card(); b.put(u.text("Puan", 12, C.MUTED), 0, u); b.put(u.text("+${Plan.rewardXp(kind)} XP", 17, C.TEXT, true), 4, u)
        stats.side(a); stats.side(b, 1f, 10, u)
        c.put(stats, 22, u)

        val allow = u.card(C.BG, C.TRACK)
        allow.put(u.text("Odakta açık kalanlar: telefon araması, acil durum, hesap makinesi" + (if (Store.focusKind == "ilerlet") ", tarayıcı" else ""), 13, C.SOFT), 0, u)
        c.put(allow, 12, u)

        val paused = Store.pausedRemain > 0L
        val btnRow = u.row()
        val pauseBtn = u.ghost(if (paused) "Devam et" else "Yemek molası") {
            if (Store.pausedRemain > 0L) {
                Store.focusEnd = System.currentTimeMillis() + Store.pausedRemain
                Store.pausedRemain = 0L
            } else {
                Store.pausedRemain = (Store.focusEnd - System.currentTimeMillis()).coerceAtLeast(1000L)
                Store.focusEnd = 0L
                Store.log("Yemek molası verildi")
            }
            show("focus")
        }
        btnRow.side(pauseBtn)
        c.put(btnRow, 18, u)
        if (Store.parentFree) {
            val pf = u.card(C.LIME_DARK)
            pf.put(u.text("Veli serbest modu açık. Ekran kapanınca kilit geri gelir, sayaç arkada sürüyor.", 13, C.LIME), 0, u)
            c.put(pf, 12, u)
        }
        c.put(u.link("Veli: telefonu serbest bırak", C.LIME) { askPin { Auth.freePhone(this) } }, 6, u)
        if (Store.focusKind == "blok") {
            c.put(u.link("Veli: çalışılacak dersi değiştir", C.LIME) { askPin { changeBlock(Store.focusIdx, "focus") } }, 0, u)
        }
        c.put(u.link("Erken çık (veli şifresi gerekir, 20 XP düşer)") {
            askPin {
                Store.inFocus = false
                Store.focusEnd = 0L
                Store.pausedRemain = 0L
                Store.xp = Store.xp - 20
                Store.log("Odak veli şifresiyle erken bitirildi")
                show("home")
            }
        }, 6, u)

        val tick = object : Runnable {
            override fun run() {
                val left = if (Store.pausedRemain > 0L) Store.pausedRemain else Store.focusEnd - System.currentTimeMillis()
                if (left <= 0L && Store.pausedRemain <= 0L) {
                    show("finished"); return
                }
                val sec = left / 1000L
                time.text = String.format(Plan.TR, "%02d:%02d", sec / 60, sec % 60)
                ring.progress = 1f - left.toFloat() / total.toFloat()
                h.postDelayed(this, 1000)
            }
        }
        ticker = tick
        tick.run()
        return page(c)
    }

    private fun stopTicker() {
        ticker?.let { h.removeCallbacks(it) }
        ticker = null
    }

    private fun finishedScreen(): View {
        val c = u.col()
        c.gravity = Gravity.CENTER_HORIZONTAL
        val ilerlet = Store.focusKind == "ilerlet"
        val day = Store.day(Store.parse(Store.focusDate))
        val b = day.blocks.getOrNull(Store.focusIdx)
        val kind = if (ilerlet) "ilerlet" else (b?.kind ?: "tekrar")
        c.put(u.space(60), 0, u)
        val t = u.title("Blok bitti", 32); t.gravity = Gravity.CENTER
        c.put(t, 0, u)
        val s = u.text("+${Plan.rewardMin(kind, focusMin())} dk telefon süresi ve +${Plan.rewardXp(kind)} XP kazandın.", 16, C.SOFT)
        s.gravity = Gravity.CENTER
        c.put(s, 10, u)
        if (ilerlet || kind == "mini") {
            c.put(u.button("Tamam", C.LIME, C.BG) { complete(false) }, 40, u)
        } else {
            val q = u.text("Bu konu nasıldı?", 15, C.TEXT, true); q.gravity = Gravity.CENTER
            c.put(q, 40, u)
            c.put(u.button("Anladım", C.TEXT, C.BG) { complete(false) }, 12, u)
            c.put(u.button("Zorlandım", C.ORANGE_DARK, C.ORANGE) { complete(true) }, 10, u)
            c.put(u.text("Zorlandım dersen bu konu cumartesi tekrar gelir.", 12, C.MUTED).also { it.gravity = Gravity.CENTER }, 10, u)
        }
        return page(c)
    }

    private fun complete(hard: Boolean) {
        val date = Store.parse(Store.focusDate)
        val kind: String
        var reward = true
        if (Store.focusKind == "ilerlet") {
            kind = "ilerlet"
            if (Store.ilerletDone(date)) reward = false
            Store.setIlerletDone(date)
            if (reward) Store.log("ilerlet.com dersine katıldı")
        } else {
            val day = Store.day(date)
            val b = day.blocks.getOrNull(Store.focusIdx)
            kind = b?.kind ?: "tekrar"
            if (b == null || b.done) reward = false
            if (b != null && !b.done) {
                b.done = true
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
                    Store.log("${Plan.short(b.subj)}: zorlandım işaretlendi")
                }
                Store.saveDay(date, day)
                if (day.blocks.all { it.done } && !day.bonus) {
                    day.bonus = true
                    Store.saveDay(date, day)
                    dayCompleted(date)
                }
            }
        }
        if (reward) {
            Store.balanceSec = Store.balanceSec + Plan.rewardMin(kind, focusMin()) * 60L
            Store.xp = Store.xp + Plan.rewardXp(kind)
        }
        Store.inFocus = false
        Store.focusEnd = 0L
        Store.pausedRemain = 0L
        show("home")
        Sync.now()
    }

    private fun dayCompleted(date: LocalDate) {
        Store.balanceSec = Store.balanceSec + 20 * 60L
        val y = Store.key(date.minusDays(1))
        Store.streak = if (Store.streakDate == y) Store.streak + 1 else 1
        Store.streakDate = Store.key(date)
        Store.log("Günün tüm blokları bitti, seri ${Store.streak} gün")
        if (Store.streak % 7 == 0) {
            Store.balanceSec = Store.balanceSec + 60 * 60L
            Store.log("7 günlük seri bonusu: +60 dk")
        }
        toast("Günün tüm görevleri bitti: +20 dk bonus")
    }

    // ---------- Program düzenleme (veli) ----------

    private fun planScreen(): View {
        val c = u.col()
        val dow = today.dayOfWeek.value
        var day = Store.day(today)
        if (!day.exists) {
            if (Plan.needsEntry(dow)) Store.saveDay(today, day) else Plan.build(today)
            day = Store.day(today)
        }
        c.put(u.title("Programı düzenle", 26), 0, u)
        c.put(u.text("Veli modu. Bir dersi değiştirebilir, silebilir ya da yeni periyot ekleyebilirsin.", 13, C.MUTED), 6, u)
        if (Plan.needsEntry(dow) && !day.entered) {
            c.put(u.text("Bugünün konu girişi henüz yapılmadı. Eklediğin periyotlar giriş yapılınca programda kalır.", 13, C.ORANGE), 8, u)
        }
        day.blocks.forEachIndexed { i, b ->
            val card = u.card()
            card.put(u.text(Plan.title(b, day), 15, if (b.done) C.MUTED else C.TEXT, true), 0, u)
            val active = Store.inFocus && Store.focusIdx == i && Store.focusDate == Store.key(today)
            card.put(u.text("${b.min} dk" + (if (b.done) " · tamamlandı" else "") + (if (active) " · şu an çalışılıyor" else ""), 12, C.MUTED), 4, u)
            if (!b.done) {
                val r = u.row()
                r.side(u.ghost("Dersi değiştir") { changeBlock(i, "plan") })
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
        var minutes = 25
        val opts = listOf(10, 25, 40, 50)
        val row = u.row()
        val btns = mutableListOf<TextView>()
        fun paint() {
            btns.forEachIndexed { i, t ->
                val sel = opts[i] == minutes
                t.background = if (sel) u.shape(C.LIME, 10) else u.shape(C.BG, 10, C.LINE, 1)
                t.setTextColor(if (sel) C.BG else C.TEXT)
            }
        }
        opts.forEachIndexed { i, m ->
            val t = u.text("$m dk", 13, C.TEXT, true)
            t.gravity = Gravity.CENTER
            t.minHeight = u.dp(44)
            t.setOnClickListener { minutes = m; paint() }
            btns.add(t)
            row.side(t, 1f, if (i == 0) 0 else 6, u)
        }
        paint()
        form.put(row, 4, u)
        form.put(u.button("Periyodu ekle", C.LIME, C.BG) {
            val d = Store.day(today)
            val s = Plan.DERSLER[subj.selectedItemPosition]
            val k = Plan.KINDS[kind.selectedItemPosition].first
            val nb = Block(s, k, minutes, hw = "veli", note = "Veli ekledi")
            val firstMini = d.blocks.indexOfFirst { it.kind == "mini" && !it.done }
            if (firstMini >= 0) d.blocks.add(firstMini, nb) else d.blocks.add(nb)
            if (Store.inFocus && Store.focusDate == Store.key(today) && firstMini in 0..Store.focusIdx) Store.focusIdx = Store.focusIdx + 1
            Store.saveDay(today, d)
            Store.log("Veli periyot ekledi: ${Plan.short(s)}, $minutes dk")
            Sync.now()
            show("plan")
        }, 12, u)
        c.put(form, 16, u)
        c.put(u.link("Bitti") { show("home") }, 8, u)
        return page(c)
    }

    private fun changeBlock(i: Int, back: String) {
        val names = Plan.DERSLER.map { Plan.short(it) }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Hangi ders çalışılsın?").setItems(names) { _, si ->
            val kinds = Plan.KINDS.map { it.second }.toTypedArray()
            AlertDialog.Builder(this).setTitle("Ne yapılsın?").setItems(kinds) { _, ki ->
                val date = if (back == "focus") Store.parse(Store.focusDate) else today
                val d = Store.day(date)
                val b = d.blocks.getOrNull(i) ?: return@setItems
                val old = Plan.short(b.subj)
                if (!b.hw.startsWith("veli")) b.hw = "veli:" + b.subj + "|" + b.kind
                b.subj = Plan.DERSLER[si]
                b.kind = Plan.KINDS[ki].first
                b.note = "Veli değiştirdi"
                Store.saveDay(date, d)
                Store.log("Veli dersi değiştirdi: $old yerine ${Plan.short(b.subj)}")
                Sync.now()
                show(back)
            }.show()
        }.show()
    }

    private fun deleteBlock(i: Int) {
        AlertDialog.Builder(this).setTitle("Bu periyot silinsin mi?")
            .setPositiveButton("Sil") { _, _ ->
                val d = Store.day(today)
                val b = d.blocks.getOrNull(i) ?: return@setPositiveButton
                if (!b.hw.startsWith("veli")) {
                    val skip = d.topics.optString("#skip", "")
                    d.topics.put("#skip", skip + "," + b.subj + "|" + b.kind)
                }
                d.blocks.removeAt(i)
                if (Store.inFocus && Store.focusDate == Store.key(today) && Store.focusIdx > i) Store.focusIdx = Store.focusIdx - 1
                Store.saveDay(today, d)
                Store.log("Veli periyodu sildi: ${Plan.short(b.subj)}")
                Sync.now()
                show("plan")
            }
            .setNegativeButton("Vazgeç", null).show()
    }

    // ---------- Program ----------

    private fun programScreen(): View {
        val c = u.col()
        c.put(u.title("Haftalık program", 28), 0, u)
        c.put(u.text("Önce o gün okulda işlenen dersin tekrarı, sonra ertesi günün hazırlığı. Ödev varsa ödev blokları önce gelir.", 13, C.MUTED), 6, u)
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        for (i in 0 until 7) {
            val d = monday.plusDays(i.toLong())
            val dow = d.dayOfWeek.value
            val isToday = d == today
            val card = if (dow == 6) u.card(C.LIME_DARK) else u.card(C.CARD, if (isToday) C.LIME else 0)
            val top = u.row()
            val name = Plan.dayName(d) + (if (isToday) " · bugün" else "") + (if (dow == 6) " · eksik kapatma" else "")
            top.side(u.text(name, 15, if (dow == 6) C.LIME else C.TEXT, true))
            top.addView(u.text(when {
                Plan.isIlerletDay(dow) -> "17:00 · ilerlet 19:00"
                dow == 5 -> "17:00 · sonra serbest"
                dow == 6 -> "saati sen seç"
                else -> "hafif gün"
            }, 12, if (Plan.isIlerletDay(dow)) C.BLUE else C.MUTED))
            card.addView(top)
            val built = Store.day(d)
            val items = if (built.exists && built.blocks.isNotEmpty()) built.blocks.map { Plan.title(it, built) + if (it.done) " (tamam)" else "" }
            else if (dow == 6) listOf("Haftadan kalan bloklar", "Zorlandım denen konular", "Matematik soru çözümü")
            else Plan.template(dow).map { Plan.short(it.subj) + " · " + (if (it.kind == "mini") "${it.min} dk" else Plan.kindName(it.kind)) }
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
        val carry = Store.carry().size
        val hard = Store.hard().size
        c.put(u.text("Cumartesiye bekleyen: $carry eksik blok, $hard zorlanılan konu", 13, C.MUTED), 16, u)
        return page(c, "program")
    }

    // ---------- Ödüller ----------

    private fun rewardsScreen(): View {
        val c = u.col()
        c.put(u.title("Ödüller", 28), 0, u)
        val xp = Store.xp
        val level = xp / 300 + 1
        val lv = u.card()
        val lr = u.row()
        lr.side(u.text("Seviye $level", 14, C.MUTED))
        lr.addView(u.text("${xp % 300} / 300 XP", 13, C.MUTED))
        lv.addView(lr)
        lv.put(u.bar((xp % 300) / 300f), 10, u)
        c.put(lv, 16, u)
        c.put(balanceCard(), 12, u)

        c.put(u.text("Nasıl kazanırsın", 15, C.TEXT, true), 18, u)
        val rules = listOf(
            "25 dk odak bloğu" to "+${Store.rewardPerBlock} dk",
            "Günün tüm blokları" to "+20 dk bonus",
            "ilerlet.com dersi" to "+20 dk",
            "7 günlük seri" to "+60 dk",
            "Süre bitince eFootball ek süresi" to "10 dk, eksiye",
            "Odaktan kaçış denemesi" to "−5 dk"
        )
        for ((k, v) in rules) {
            val r = u.row()
            r.background = u.shape(C.CARD, 12)
            r.setPadding(u.dp(14), u.dp(12), u.dp(14), u.dp(12))
            r.side(u.text(k, 14))
            r.addView(u.text(v, 14, if (v.startsWith("−") || v.contains("eksi")) C.ORANGE else C.LIME, true))
            c.put(r, 8, u)
        }

        c.put(u.text("Son 7 gün", 15, C.TEXT, true), 20, u)
        val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val mins = week.map { d -> Store.day(d).blocks.filter { it.done }.sumOf { it.min } }
        val max = maxOf(1, mins.maxOrNull() ?: 1)
        val chart = u.row()
        chart.gravity = Gravity.BOTTOM
        week.forEachIndexed { i, d ->
            val colm = u.col()
            colm.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            val barV = View(this)
            barV.background = u.shape(if (mins[i] > 0) C.LIME else C.TRACK, 8)
            val hgt = if (mins[i] > 0) (u.dp(100) * mins[i] / max).coerceAtLeast(u.dp(8)) else u.dp(8)
            colm.addView(barV, LinearLayout.LayoutParams(u.dp(28), hgt))
            val lbl = u.text(Plan.dayName(d).take(2), 12, C.MUTED)
            lbl.gravity = Gravity.CENTER
            colm.put(lbl, 6, u)
            chart.side(colm)
        }
        chart.minimumHeight = u.dp(130)
        c.put(chart, 10, u)

        val total = week.sumOf { d -> Store.day(d).blocks.filter { it.done }.sumOf { it.min } }
        val esc = week.sumOf { Store.escapes(it) }
        c.put(u.text("Rozetler", 15, C.TEXT, true), 20, u)
        val badges = u.row()
        badges.side(badge("${Store.streak} gün seri", Store.streak >= 3))
        badges.side(badge("${total / 60} saat odak", total >= 300), 1f, 8, u)
        badges.side(badge("Kaçışsız hafta", esc == 0 && total > 0), 1f, 8, u)
        c.put(badges, 8, u)
        return page(c, "rewards")
    }

    private fun badge(s: String, on: Boolean): View {
        val t = u.text(s, 12, if (on) C.LIME else C.MUTED, on)
        t.gravity = Gravity.CENTER
        t.setPadding(u.dp(6), u.dp(14), u.dp(6), u.dp(14))
        t.background = u.shape(C.BG, 14, if (on) C.LIME else C.LINE, 1)
        return t
    }

    // ---------- Veli paneli ----------

    private fun parentScreen(): View {
        val c = u.col()
        c.put(u.text("Veli paneli · son 7 gün", 13, C.MUTED), 0, u)
        c.put(u.title("${Store.name} nasıl gidiyor?"), 4, u)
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

        c.put(u.text("Bilgisayar bağlantısı", 15, C.TEXT, true), 20, u)
        val pc = u.card()
        val fmt = java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm")
        fun ts(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).format(fmt)
        if (Sync.paired()) {
            pc.put(u.text(if (Store.syncLast > 0L) "Son eşitleme: " + ts(Store.syncLast) else "Henüz eşitlenmedi", 13, C.SOFT), 0, u)
            if (Store.syncErr.isNotBlank()) pc.put(u.text("Hata: " + Store.syncErr, 13, C.ORANGE), 4, u)
            pc.put(u.text(if (Store.pcSeen > 0L) "Bilgisayar son görülme: " + ts(Store.pcSeen) else "Bilgisayar henüz bağlanmadı", 13, C.SOFT), 4, u)
        } else {
            pc.put(u.text("Bilgisayar sürümüyle aynı bakiye ve programı kullanmak için sunucu adresini ve aile kodunu gir.", 13, C.SOFT), 0, u)
        }
        val url = u.input("Sunucu adresi (/exec ile biter)", Store.syncUrl)
        val key = u.input("Aile kodu", Store.syncKey)
        pc.put(url, 10, u)
        pc.put(key, 8, u)
        pc.put(u.ghost(if (Sync.paired()) "Bağlantıyı güncelle" else "Eşleştir") {
            val first = !Sync.paired()
            Store.syncUrl = url.text.toString().trim()
            Store.syncKey = key.text.toString().trim()
            if (first && Sync.paired()) Store.uploadAll()
            Sync.now()
            toast("Eşitleme başlatıldı")
            h.postDelayed({ if (screen == "parent") show("parent") }, 4000)
        }, 10, u)
        c.put(pc, 8, u)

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
        return page(c, "parent")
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
            show(if (Store.setupDone) "parent" else "setup")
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

    private fun setupScreen(): View {
        val c = u.col()
        c.put(u.title("Odak kurulumu", 28), 0, u)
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
                    else -> { Store.pin = a; show("setup") }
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
                Store.setupDone = true
                Store.balanceSec = Store.balanceSec + 15 * 60L
                Store.log("Kurulum tamamlandı")
                show("home")
            }
        }, 20, u)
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
            "focus", "finished", "setup", "guardoff" -> moveTaskToBack(true)
            "home" -> moveTaskToBack(true)
            "picker" -> show(if (Store.setupDone) "parent" else "setup")
            else -> show("home")
        }
    }
}
