package com.abdullah.odak

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import android.os.Looper

/** Uygulamayı açıp tüm ekranları dolaşır; çökme olursa test başarısız olur ve hatanın yeri görünür. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LaunchTest {

    private fun showAll(act: MainActivity) {
        val show = MainActivity::class.java.getDeclaredMethod("show", String::class.java, Boolean::class.javaPrimitiveType)
        show.isAccessible = true
        val screens = listOf(
            "home", "together", "chat", "questions", "program", "entry", "plan", "robot", "propose",
            "setup", "lock", "parent", "picker", "guardoff", "askq"
        )
        for (s in screens) {
            println("Ekran: $s")
            show.invoke(act, s, true)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun launchEverything() {
        // 1) İlk açılış (kurulum ekranı)
        val c1 = Robolectric.buildActivity(MainActivity::class.java).setup()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        c1.pause().stop().destroy()

        // 2) Kurulum yapılmış Abdullah
        Store.init(RuntimeEnvironment.getApplication())
        Store.me = "abdullah"
        Store.school = "10b"
        Store.ilerlet = true
        Store.code = "test"
        Store.setupDone = true
        val c2 = Robolectric.buildActivity(MainActivity::class.java).setup()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        showAll(c2.get())

        // 3) Konu girişi yapılmış gün ve odak
        val today = java.time.LocalDate.now()
        val day = Store.day(today)
        day.entered = true
        Store.saveDay(today, day)
        Plan.build(today)
        showAll(c2.get())
        Store.focusIdx = 0
        Store.focusDate = Store.key(today)
        Store.focusKind = "blok"
        Store.focusStart = Store.now()
        Store.focusEnd = Store.now() + 60_000L
        Store.inFocus = true
        val show = MainActivity::class.java.getDeclaredMethod("show", String::class.java, Boolean::class.javaPrimitiveType)
        show.isAccessible = true
        show.invoke(c2.get(), "focus", true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        show.invoke(c2.get(), "finished", true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        c2.pause().stop().destroy()

        // 4) Cemre
        Store.inFocus = false
        Store.me = "cemre"
        Store.school = "none"
        val c3 = Robolectric.buildActivity(MainActivity::class.java).setup()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        showAll(c3.get())
    }
}
