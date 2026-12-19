package com.abdullah.odak

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Robotun önerdiği bir çalışma bloğu. */
class RobotItem(val date: LocalDate, val subj: String, val kind: String, val min: Int, val note: String)

/**
 * Ders çalışma programı robotu.
 * Yapay zekâ (sunucudaki Gemini) bağlıysa onu kullanır, değilse buradaki kurallarla plan yapar.
 */
object Robot {

    val GOALS = listOf("sinav" to "Sınava hazırlık", "hafta" to "Bu haftayı planla", "konu" to "Konu bitirme")

    /** Kurallarla plan: aralıklı tekrar, sona doğru soru çözümü, son gün genel tekrar. */
    fun localPlan(goal: String, subjects: List<String>, days: Int, minutesPerDay: Int, topics: String): List<RobotItem> {
        val today = LocalDate.now()
        val subs = if (subjects.isEmpty()) listOf("Matematik") else subjects
        val perDay = maxOf(1, minutesPerDay / 25)
        val out = mutableListOf<RobotItem>()
        val topicNote = topics.trim()
        when (goal) {
            "sinav" -> {
                // Sınav günü hariç, bugünden sınavın bir önceki gününe kadar
                val span = maxOf(1, days)
                var k = 0
                for (d in 0 until span) {
                    val date = today.plusDays(d.toLong())
                    val last = d == span - 1
                    val phase = d.toFloat() / span
                    for (i in 0 until perDay) {
                        val subj = subs[k % subs.size]
                        k++
                        val kind = when {
                            last -> "tekrar"
                            phase < 0.5f -> "tekrar"
                            else -> "soru"
                        }
                        val note = when {
                            last -> "Son gün: kısa özet ve yanlışlarının tekrarı"
                            kind == "tekrar" -> if (topicNote.isNotBlank()) "Konu: $topicNote" else "Konu anlatımı ve özet çıkar"
                            else -> "Sınav tarzı soru çöz, yanlışları işaretle"
                        }
                        out.add(RobotItem(date, subj, kind, 25, note))
                    }
                }
            }
            "konu" -> {
                val span = maxOf(1, days)
                var k = 0
                for (d in 0 until span) {
                    val date = today.plusDays(d.toLong())
                    for (i in 0 until perDay) {
                        val subj = subs[k % subs.size]
                        k++
                        val kind = if (i % 2 == 0) "hazirlik" else "soru"
                        val note = if (kind == "hazirlik") (if (topicNote.isNotBlank()) "Yeni konu: $topicNote" else "Yeni konuyu oku, not çıkar") else "Konuyla ilgili 10 soru"
                        out.add(RobotItem(date, subj, kind, 25, note))
                    }
                }
            }
            else -> {
                // Haftalık: 7 gün, dersler sırayla, tekrar ve soru dönüşümlü
                var k = 0
                for (d in 0 until 7) {
                    val date = today.plusDays(d.toLong())
                    for (i in 0 until perDay) {
                        val subj = subs[k % subs.size]
                        val kind = if ((k / subs.size) % 2 == 0) "tekrar" else "soru"
                        k++
                        out.add(RobotItem(date, subj, kind, 25, if (kind == "tekrar") "Haftanın konularını tekrar et" else "Karışık soru çöz"))
                    }
                }
            }
        }
        return out
    }

    /** Yapay zekânın JSON cevabını güvenli şekilde plana çevirir. */
    fun parseAi(plan: JSONArray?): List<RobotItem> {
        val out = mutableListOf<RobotItem>()
        if (plan == null) return out
        val today = LocalDate.now()
        val kinds = Plan.KINDS.map { it.first }.toSet()
        for (i in 0 until plan.length()) {
            val o = plan.optJSONObject(i) ?: continue
            val date = try { LocalDate.parse(o.optString("tarih")) } catch (e: Exception) { continue }
            if (date.isBefore(today) || date.isAfter(today.plusDays(30))) continue
            val subj = matchSubject(o.optString("ders")) ?: continue
            val kind = o.optString("tur").let { if (it in kinds) it else "tekrar" }
            val min = o.optInt("dakika", 25).coerceIn(10, 60)
            out.add(RobotItem(date, subj, kind, min, o.optString("not").take(120)))
        }
        return out.sortedBy { it.date }
    }

    private fun matchSubject(s: String): String? {
        val t = s.trim().lowercase(Plan.TR)
        if (t.isBlank()) return null
        for (d in Plan.DERSLER) {
            val full = d.lowercase(Plan.TR)
            val sh = Plan.short(d).lowercase(Plan.TR)
            if (t == full || t == sh || t.contains(sh) || sh.contains(t)) return d
        }
        return null
    }

    /** Planı programa ekler. Sonradan konu girişi yapılsa da silinmez. */
    fun apply(items: List<RobotItem>): Int {
        val byDay = items.groupBy { it.date }
        var n = 0
        for ((date, list) in byDay) {
            val day = Store.day(date)
            val firstMini = day.blocks.indexOfFirst { it.kind == "mini" && !it.done }
            var at = if (firstMini >= 0) firstMini else day.blocks.size
            for (it in list) {
                day.blocks.add(at, Block(it.subj, it.kind, it.min, hw = "veli", note = "Robot: " + it.note))
                at++
                n++
            }
            Store.saveDay(date, day)
        }
        Store.log("Program robotu $n blok ekledi")
        return n
    }

    /** Yapay zekâya gidecek bağlam. */
    fun context(): JSONObject {
        val today = LocalDate.now()
        val week = JSONArray()
        for (d in 0 until 7) {
            val date = today.plusDays(d.toLong())
            val dow = date.dayOfWeek.value
            week.put(
                JSONObject().put("tarih", Store.key(date)).put("gun", Plan.dayName(date))
                    .put("okulDersleri", JSONArray(Plan.school(dow).map { Plan.short(it) }))
                    .put("ilerlet", Plan.isIlerletDay(dow))
            )
        }
        val hw = JSONArray()
        Store.homeworks().forEach { hw.put(JSONObject().put("ders", Plan.short(it.subj)).put("odev", it.desc).put("teslim", it.due)) }
        val hard = JSONArray()
        Store.hard().forEach { hard.put(JSONObject().put("ders", Plan.short(it.subj)).put("konu", it.note)) }
        return JSONObject()
            .put("bugun", Store.key(today))
            .put("ogrenci", Store.myName)
            .put("sinif", "10. sınıf")
            .put("dersler", JSONArray(Plan.DERSLER.map { Plan.short(it) }))
            .put("hafta", week)
            .put("odevler", hw)
            .put("zorlandigiKonular", hard)
    }
}
