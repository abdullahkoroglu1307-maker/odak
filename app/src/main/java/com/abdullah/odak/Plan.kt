package com.abdullah.odak

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Ankara Atatürk Lisesi 10-B ders programına göre çalışma planı. */
object Plan {
    val TR: Locale = Locale("tr", "TR")
    const val EDB = "Türk Dili ve Edebiyatı"
    const val BOS = "#bos"
    const val SORU = "#soru"

    /** Konu kaydındaki özel işaretleri ayıklar. */
    fun topicText(raw: String): String = if (raw.startsWith("#")) "" else raw

    /** Ödev eklerken seçilebilen dersler. */
    val DERSLER = listOf(
        "Matematik", EDB, "Fizik", "Kimya", "Biyoloji", "Tarih", "Coğrafya", "Almanca", "İngilizce"
    )

    fun short(s: String): String = if (s == EDB) "Edebiyat" else s

    /** O gün okulda işlenen ve programa giren dersler (1 = Pazartesi). */
    fun school(dow: Int): List<String> = when (dow) {
        1 -> listOf(EDB, "Kimya", "Coğrafya")
        2 -> listOf(EDB, "Almanca", "Matematik")
        3 -> listOf(EDB, "İngilizce", "Matematik")
        4 -> listOf("Fizik", "Almanca", "İngilizce")
        5 -> listOf("Biyoloji", "Tarih", "Matematik")
        else -> emptyList()
    }

    private fun b(s: String, k: String, m: Int = 25) = Block(s, k, m)

    /** Günün sabit şablonu: önce bugünün tekrarı, sonra yarının hazırlığı. */
    fun template(dow: Int): List<Block> = when (dow) {
        1 -> listOf(b("Kimya", "tekrar"), b("Coğrafya", "tekrar"), b("Matematik", "hazirlik"))
        2 -> listOf(b("Matematik", "tekrar"), b(EDB, "tekrar"), b("Matematik", "soru"), b("Almanca", "mini", 10))
        3 -> listOf(b(EDB, "tekrar"), b("Matematik", "tekrar"), b("Fizik", "hazirlik"), b("İngilizce", "mini", 10))
        4 -> listOf(b("Fizik", "tekrar"), b("Biyoloji", "hazirlik"), b("Tarih", "hazirlik"), b("Almanca", "mini", 10))
        5 -> listOf(b("Matematik", "tekrar"), b("Biyoloji", "tekrar"), b("Tarih", "tekrar"))
        6 -> emptyList()
        else -> listOf(b("Kimya", "hazirlik"), b("Coğrafya", "hazirlik"), b("İngilizce", "mini", 10))
    }

    fun capacity(dow: Int): Int = when (dow) {
        in 1..5 -> 3
        6 -> 4
        else -> 2
    }

    fun isIlerletDay(dow: Int): Boolean = dow in 1..4
    fun needsEntry(dow: Int): Boolean = dow in 1..5

    fun dayName(d: LocalDate): String =
        d.dayOfWeek.getDisplayName(TextStyle.FULL, TR).replaceFirstChar { it.uppercase(TR) }

    fun dateTitle(d: LocalDate): String {
        val s = d.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", TR))
        return s.replaceFirstChar { it.uppercase(TR) }
    }

    /** Eski günlerde yapılmayan blokları cumartesiye taşır. */
    private fun carryOld(today: LocalDate) {
        val carry = Store.carry()
        val hard = Store.hard()
        var changed = false
        for (i in 1..7) {
            val d = today.minusDays(i.toLong())
            val day = Store.day(d)
            if (!day.exists || day.carried) continue
            for (b in day.blocks) {
                if (b.done || b.kind == "mini" || b.kind == "odev") continue
                when (b.kind) {
                    "zor" -> hard.add(Block(b.subj, "zor", 25, note = b.note))
                    "eksik" -> carry.add(Block(b.subj, "eksik", 25, note = b.note))
                    else -> carry.add(Block(b.subj, "eksik", 25, note = Plan.dayName(d) + " kalan " + kindName(b.kind)))
                }
            }
            day.carried = true
            Store.saveDay(d, day)
            changed = true
        }
        if (changed) {
            Store.saveCarry(carry)
            Store.saveHard(hard)
        }
    }

    fun kindName(k: String): String = when (k) {
        "tekrar" -> "tekrar"
        "hazirlik" -> "hazırlık"
        "soru" -> "soru çözümü"
        else -> k
    }

    /** Günün planını kurar. Yapılmış blokları korur. */
    fun build(date: LocalDate) {
        val dow = date.dayOfWeek.value
        val day = Store.day(date)
        carryOld(date)

        val out = mutableListOf<Block>()
        out.addAll(day.blocks.filter { it.done || it.kind == "eksik" || it.kind == "zor" || it.hw.startsWith("veli") })
        val doneKeys = day.blocks.filter { it.done }.map { it.subj + "|" + it.kind }.toMutableSet()
        // Velinin değiştirdiği blokların eski hali tekrar eklenmesin
        day.blocks.filter { it.hw.startsWith("veli:") }.forEach { doneKeys.add(it.hw.removePrefix("veli:")) }
        val skip: String = day.topics.optString("#skip", "") ?: ""
        skip.split(",").filter { it.isNotBlank() }.forEach { doneKeys.add(it) }

        var normalCount = out.count { it.kind != "mini" && it.hw != "veli" }
        val hwBlocks = mutableListOf<Block>()
        val hws = Store.homeworks().filter { it.blocksLeft > 0 }.sortedBy { it.due }
        val alreadyHw = out.filter { it.kind == "odev" && !it.done }.groupingBy { it.hw }.eachCount()
        val cap = capacity(dow) + (if (hws.isNotEmpty() && dow in 1..5) 1 else 0)

        for (h in hws) {
            var n = h.blocksLeft - (alreadyHw[h.id] ?: 0)
            while (n > 0 && normalCount < cap) {
                hwBlocks.add(Block(h.subj, "odev", 25, hw = h.id, note = h.desc))
                normalCount++
                n--
            }
        }
        out.addAll(hwBlocks)

        val carry = Store.carry()
        if (dow == 6) {
            // Cumartesi: eksik kapatma günü
            val hard = Store.hard()
            while (hard.isNotEmpty() && out.count { it.kind == "zor" } < 3) {
                out.add(hard.removeAt(0))
            }
            while (carry.isNotEmpty() && out.count { it.kind == "eksik" } < 6) {
                out.add(carry.removeAt(0))
            }
            Store.saveHard(hard)
            while (out.count { it.kind != "mini" } < 4) out.add(Block("Matematik", "soru"))
        } else {
            for (t in template(dow)) {
                if (doneKeys.contains(t.subj + "|" + t.kind)) continue
                if (t.kind == "mini") {
                    out.add(t)
                } else if (normalCount < cap) {
                    out.add(t)
                    normalCount++
                } else {
                    carry.add(Block(t.subj, "eksik", 25, note = dayName(date) + " ödev yüzünden kaydı"))
                }
            }
        }
        Store.saveCarry(carry)

        // Sıra: yapılanlar üstte değil, plan sırasında; mini en sonda
        val ordered = out.filter { it.kind != "mini" } + out.filter { it.kind == "mini" }
        day.blocks.clear()
        day.blocks.addAll(ordered)
        Store.saveDay(date, day)
    }

    fun title(b: Block, day: Day): String {
        val s = short(b.subj)
        return when (b.kind) {
            "tekrar" -> {
                val t = day.topic(b.subj)
                when {
                    t == BOS -> "$s · son konudan soru çözümü"
                    t == SORU -> "$s · derste çözülen soruların tekrarı"
                    t.isNotBlank() -> "$s · $t tekrarı"
                    else -> "$s · bugünkü konunun tekrarı"
                }
            }
            "hazirlik" -> "$s · yarına hazırlık"
            "soru" -> "$s · soru çözümü"
            "mini" -> "$s · ${b.min} dk mini"
            "odev" -> "$s · ödev"
            "eksik" -> "$s · eksik kapatma"
            "zor" -> "$s · zorlanılan konu"
            "serbest" -> "$s · çalışma"
            else -> s
        }
    }

    fun subtitle(b: Block, day: Day? = null): String = when (b.kind) {
        "tekrar" -> when (day?.topic(b.subj)) {
            BOS -> {
                val t = Store.lastTopic(b.subj)
                if (t.isNotBlank()) "Ders boş geçti · son konu: $t" else "Ders boş geçti · ${b.min} dk odak"
            }
            SORU -> "Benzer sorular çöz · ${b.min} dk odak"
            else -> "${b.min} dk odak"
        }
        "odev" -> if (b.note.isNotBlank()) b.note else "Ödev bloğu"
        "hazirlik" -> {
            val t = Store.lastTopic(b.subj)
            if (t.isNotBlank()) "Son konu: $t" else "${b.min} dk odak"
        }
        "eksik", "zor" -> if (b.note.isNotBlank()) b.note else "${b.min} dk odak"
        "mini" -> "Kelime ve kısa tekrar"
        "serbest" -> "${b.min} dk odak"
        else -> "${b.min} dk odak"
    }

    /** Hafta içi blok saatleri (17:00'den başlar). Hafta sonu boş döner. */
    fun times(date: LocalDate, blocks: List<Block>): List<String> {
        val dow = date.dayOfWeek.value
        if (dow > 5) return blocks.map { "" }
        var m = 17 * 60
        return blocks.map {
            val s = String.format(TR, "%02d:%02d", m / 60, m % 60)
            m += if (it.kind == "mini") 15 else 30
            s
        }
    }

    /** Kazanılan telefon süresi: 25 dakikalık blok için ödül oranı, uzun periyotlarda orantılı. */
    fun rewardMin(kind: String, min: Int = 25): Int = when (kind) {
        "mini" -> maxOf(1, Store.rewardPerBlock / 2)
        "ilerlet" -> 20
        else -> maxOf(1, Store.rewardPerBlock * min / 25)
    }

    val KINDS = listOf("tekrar" to "Konu tekrarı", "soru" to "Soru çözümü", "hazirlik" to "Yarına hazırlık", "serbest" to "Serbest çalışma")

    fun rewardXp(kind: String): Int = when (kind) {
        "mini" -> 20
        "ilerlet" -> 80
        else -> 50
    }
}
