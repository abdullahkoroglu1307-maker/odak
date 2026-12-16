package com.abdullah.odak

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Toast

/** Kilitli uygulama açılınca çıkan tam ekran uyarı. */
class BlockActivity : Activity() {
    private lateinit var u: Ui

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        u = Ui(this)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG
        render()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) setIntent(intent)
        render()
    }

    private fun render() {
        val mode = intent?.getStringExtra("mode") ?: "odak"
        val root = u.col(28)
        root.setBackgroundColor(C.BG)
        root.gravity = Gravity.CENTER_HORIZONTAL

        root.put(u.space(80), 0, u)
        val icon = u.text("ODAK", 18, C.LIME, true)
        icon.gravity = Gravity.CENTER
        icon.background = u.shape(C.LIME_DARK, 28)
        root.put(icon, 0, u, u.dp(96))
        icon.layoutParams.height = u.dp(96)

        when (mode) {
            "ayar" -> {
                head(root, "Ayarlar kilitli", "Ayarları açmak için veli şifresi gerekiyor.")
                val pin = u.input("Veli şifresi", numeric = true)
                root.put(pin, 24, u)
                root.put(u.button("Ayarları 10 dakika aç", C.LIME, C.BG) {
                    if (pin.text.toString() == Store.pin && Store.pin.isNotEmpty()) {
                        Store.settingsUntil = System.currentTimeMillis() + 10 * 60 * 1000L
                        Store.log("Ayarlar veli şifresiyle 10 dakika açıldı")
                        finish()
                    } else {
                        Toast.makeText(this, "Şifre yanlış", Toast.LENGTH_SHORT).show()
                    }
                }, 12, u)
                root.put(u.link("Veli girişi: telefonu serbest bırak", C.LIME) {
                    Auth.parent(this, u) { Auth.freePhone(this); finish() }
                }, 4, u)
                root.put(u.link("Uygulamaya dön") { openMain() }, 4, u)
            }
            "bakiye" -> {
                val debt = if (Store.balanceSec < 0L) " eFootball ek süresinden ${Store.balanceText()} borcun var, sonraki kazancından düşülecek." else ""
                head(root, "Telefon süren bitti", "Çalışarak yeniden süre kazanabilirsin. Her odak bloğu ${Store.rewardPerBlock} dakika kazandırır.$debt")
                root.put(u.space(1), 0, u)
                val spacer = LinearLayout(this)
                root.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))
                root.put(u.button("Programa git", C.LIME, C.BG) { openMain() }, 0, u)
            }
            else -> {
                val left = remainingText()
                head(root, "Odak süren devam ediyor", "Bu bloğun bitmesine $left kaldı. Bitirince telefon süresi kazanırsın.")
                val bal = u.card()
                bal.put(u.text("Kazanılmış süren", 12, C.MUTED), 0, u)
                bal.put(u.text(Store.balanceText() + " · odak bitince kullanabilirsin", 16, C.TEXT, true), 2, u)
                root.put(bal, 28, u)
                val spacer = LinearLayout(this)
                root.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))
                root.put(u.button("Çalışmaya dön", C.LIME, C.BG) { openMain() }, 0, u)
                val esc = Store.escapes(java.time.LocalDate.now())
                val note = u.text("Bugün $esc kaçış denemesi · velin raporda görecek", 12, C.MUTED)
                note.gravity = Gravity.CENTER
                root.put(note, 10, u)
                root.put(u.link("Veli girişi: telefonu serbest bırak", C.LIME) {
                    Auth.parent(this, u) { Auth.freePhone(this); finish() }
                }, 4, u)
            }
        }
        setContentView(root)
    }

    private fun head(root: LinearLayout, title: String, body: String) {
        val t = u.title(title, 28)
        t.gravity = Gravity.CENTER
        root.put(t, 24, u)
        val b = u.text(body, 16, C.SOFT)
        b.gravity = Gravity.CENTER
        root.put(b, 12, u)
    }

    private fun remainingText(): String {
        val ms = if (Store.pausedRemain > 0L) Store.pausedRemain else Store.focusEnd - System.currentTimeMillis()
        val s = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Plan.TR, "%02d:%02d", s / 60, s % 60)
    }

    private fun openMain() {
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        startActivity(i)
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        openMain()
    }
}
