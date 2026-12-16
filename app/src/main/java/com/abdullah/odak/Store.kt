package com.abdullah.odak

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Bir çalışma bloğu. kind: tekrar, hazirlik, soru, mini, odev, eksik, zor */
class Block(
    var subj: String,
    var kind: String,
    var min: Int = 25,
    var done: Boolean = false,
    var hw: String = "",
    var note: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("s", subj).put("k", kind).put("m", min).put("d", done).put("h", hw).put("n", note)

    companion object {
        fun from(o: JSONObject) = Block(
            o.optString("s"), o.optString("k"), o.optInt("m", 25),
            o.optBoolean("d", false), o.optString("h"), o.optString("n")
        )
    }
}

class Homework(val id: String, val subj: String, val desc: String, val due: String, var blocksLeft: Int) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("s", subj).put("d", desc).put("due", due).put("b", blocksLeft)

    companion object {
        fun from(o: JSONObject) = Homework(
            o.optString("id"), o.optString("s"), o.optString("d"), o.optString("due"), o.optInt("b", 1)
        )
    }
}

class Day(
    var entered: Boolean = false,
    var topics: JSONObject = JSONObject(),
    val blocks: MutableList<Block> = mutableListOf(),
    var bonus: Boolean = false,
    var carried: Boolean = false,
    var exists: Boolean = false
) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        blocks.forEach { arr.put(it.toJson()) }
        return JSONObject().put("e", entered).put("t", topics).put("b", arr)
            .put("bonus", bonus).put("c", carried)
    }

    fun topic(subj: String): String = topics.optString(subj, "")
}

object Store {
    private lateinit var p: SharedPreferences
    private val dayFmt: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val logFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM HH:mm")

    fun init(c: Context) {
        if (!this::p.isInitialized) {
            p = c.applicationContext.getSharedPreferences("odak", Context.MODE_PRIVATE)
        }
    }

    fun key(d: LocalDate): String = d.format(dayFmt)
    fun parse(s: String): LocalDate = LocalDate.parse(s, dayFmt)

    /** Sadece bu cihazda kalan ayarlar; geri kalan her şey bilgisayarla eşitlenir. */
    private val LOCAL = setOf(
        "setup", "fun", "allow", "setUntil", "guardOff", "sync_url", "sync_key",
        "sync_q", "sync_last", "sync_err", "pc_seen_local", "bio", "pfree", "pfreeAt"
    )

    fun isShared(k: String): Boolean = k !in LOCAL

    private fun putS(k: String, v: String) { p.edit().putString(k, v).apply(); share(k, "s", v) }
    private fun putI(k: String, v: Int) { p.edit().putInt(k, v).apply(); share(k, "i", v.toString()) }
    private fun putL(k: String, v: Long) { p.edit().putLong(k, v).apply(); share(k, "l", v.toString()) }
    private fun putB(k: String, v: Boolean) { p.edit().putBoolean(k, v).apply(); share(k, "b", v.toString()) }

    private fun share(k: String, y: String, v: String) {
        if (isShared(k)) Sync.enqueue(JSONObject().put("t", "set").put("k", k).put("y", y).put("v", v))
    }

    /** Eşitlemeden gelen değeri kuyruğa eklemeden yazar. */
    fun rawPut(k: String, y: String, v: String) {
        if (!isShared(k)) return
        val e = p.edit()
        try {
            when (y) {
                "i" -> e.putInt(k, v.toDouble().toInt())
                "l" -> e.putLong(k, v.toDouble().toLong())
                "b" -> e.putBoolean(k, v == "true")
                else -> e.putString(k, v)
            }
            e.apply()
        } catch (ex: Exception) {
        }
    }

    /** Eşleme sırasında tüm ortak verileri sunucuya gönderir. */
    fun uploadAll() {
        for ((k, v) in p.all) {
            if (!isShared(k) || v == null) continue
            val y = when (v) {
                is Int -> "i"
                is Long -> "l"
                is Boolean -> "b"
                is String -> "s"
                else -> continue
            }
            Sync.enqueue(JSONObject().put("t", "set").put("k", k).put("y", y).put("v", v.toString()))
        }
    }

    // Veli ayarları (yerel)
    var bioOn: Boolean
        get() = p.getBoolean("bio", false)
        set(v) = p.edit().putBoolean("bio", v).apply()

    /** Veli serbest modu: ekran kapanana kadar kilit yok. En fazla 2 saat. */
    var parentFree: Boolean
        get() = p.getBoolean("pfree", false) && System.currentTimeMillis() - parentFreeAt < 2 * 3600_000L
        set(v) = p.edit().putBoolean("pfree", v).apply()
    var parentFreeAt: Long
        get() = p.getLong("pfreeAt", 0L)
        set(v) = p.edit().putLong("pfreeAt", v).apply()

    // Eşitleme ayarları (yerel)
    var syncUrl: String
        get() = p.getString("sync_url", "") ?: ""
        set(v) = p.edit().putString("sync_url", v).apply()
    var syncKey: String
        get() = p.getString("sync_key", "") ?: ""
        set(v) = p.edit().putString("sync_key", v).apply()
    var syncLast: Long
        get() = p.getLong("sync_last", 0L)
        set(v) = p.edit().putLong("sync_last", v).apply()
    var syncErr: String
        get() = p.getString("sync_err", "") ?: ""
        set(v) = p.edit().putString("sync_err", v).apply()
    val pcSeen: Long get() = p.getLong("pc_seen", 0L)

    fun queue(): JSONArray = try { JSONArray(p.getString("sync_q", "[]")) } catch (e: Exception) { JSONArray() }
    fun saveQueue(q: JSONArray) = p.edit().putString("sync_q", q.toString()).apply()

    var name: String
        get() = p.getString("name", "Abdullah") ?: "Abdullah"
        set(v) = putS("name", v)
    var pin: String
        get() = p.getString("pin", "") ?: ""
        set(v) = putS("pin", v)
    var setupDone: Boolean
        get() = p.getBoolean("setup", false)
        set(v) = putB("setup", v)

    /** Kazanılmış telefon süresi, saniye. eFootball ek süresinde eksiye düşebilir (borç). */
    var balanceSec: Long
        get() = p.getLong("bal", 0L)
        set(v) {
            val nv = if (v < -3600L) -3600L else v
            val d = nv - p.getLong("bal", 0L)
            p.edit().putLong("bal", nv).apply()
            if (d != 0L) Sync.enqueue(JSONObject().put("t", "add").put("k", "bal").put("y", "l").put("v", d))
        }

    /** Süre bitince tanınan ek süre: bitiş zamanı ve bu bitişte kullanıldı mı. */
    var graceUntil: Long
        get() = p.getLong("graceUntil", 0L)
        set(v) = putL("graceUntil", v)
    var graceUsed: Boolean
        get() = p.getBoolean("graceUsed", false)
        set(v) = putB("graceUsed", v)

    fun balanceText(): String {
        val m = balanceSec / 60L
        return if (balanceSec < 0L) "−${-m} dk" else "$m dk"
    }
    var xp: Int
        get() = p.getInt("xp", 0)
        set(v) {
            val nv = if (v < 0) 0 else v
            val d = nv - p.getInt("xp", 0)
            p.edit().putInt("xp", nv).apply()
            if (d != 0) Sync.enqueue(JSONObject().put("t", "add").put("k", "xp").put("y", "i").put("v", d))
        }
    var streak: Int
        get() = p.getInt("streak", 0)
        set(v) = putI("streak", v)
    var streakDate: String
        get() = p.getString("streakDate", "") ?: ""
        set(v) = putS("streakDate", v)
    var rewardPerBlock: Int
        get() = p.getInt("reward", 10)
        set(v) = putI("reward", v)

    var funApps: Set<String>
        get() = HashSet<String>(p.getStringSet("fun", null) ?: emptySet<String>())
        set(v) = p.edit().putStringSet("fun", HashSet<String>(v)).apply()
    var extraAllowed: Set<String>
        get() = HashSet<String>(p.getStringSet("allow", null) ?: emptySet<String>())
        set(v) = p.edit().putStringSet("allow", HashSet<String>(v)).apply()
    var settingsUntil: Long
        get() = p.getLong("setUntil", 0L)
        set(v) = putL("setUntil", v)

    // Odak oturumu
    var inFocus: Boolean
        get() = p.getBoolean("inFocus", false)
        set(v) = putB("inFocus", v)
    var focusEnd: Long
        get() = p.getLong("fEnd", 0L)
        set(v) = putL("fEnd", v)
    var pausedRemain: Long
        get() = p.getLong("fPause", 0L)
        set(v) = putL("fPause", v)
    var focusIdx: Int
        get() = p.getInt("fIdx", -1)
        set(v) = putI("fIdx", v)
    var focusDate: String
        get() = p.getString("fDate", "") ?: ""
        set(v) = putS("fDate", v)
    var focusKind: String
        get() = p.getString("fKind", "blok") ?: "blok"
        set(v) = putS("fKind", v)

    /** Telefon kilidi şu an açık mı (odak sürüyor ya da yemek molasında). */
    fun lockActive(): Boolean =
        inFocus && (focusEnd > System.currentTimeMillis() || pausedRemain > 0L)

    var guardOffAt: Long
        get() = p.getLong("guardOff", 0L)
        set(v) = putL("guardOff", v)

    // Günler
    fun day(d: LocalDate): Day {
        val s = p.getString("day_" + key(d), null) ?: return Day()
        return try {
            val o = JSONObject(s)
            val list = mutableListOf<Block>()
            val arr = o.optJSONArray("b") ?: JSONArray()
            for (i in 0 until arr.length()) list.add(Block.from(arr.getJSONObject(i)))
            Day(
                o.optBoolean("e"), o.optJSONObject("t") ?: JSONObject(), list,
                o.optBoolean("bonus"), o.optBoolean("c"), true
            )
        } catch (e: Exception) {
            Day()
        }
    }

    fun saveDay(d: LocalDate, day: Day) {
        day.exists = true
        putS("day_" + key(d), day.toJson().toString())
    }

    // Ödevler
    fun homeworks(): MutableList<Homework> {
        val arr = try { JSONArray(p.getString("hw", "[]")) } catch (e: Exception) { JSONArray() }
        val out = mutableListOf<Homework>()
        for (i in 0 until arr.length()) out.add(Homework.from(arr.getJSONObject(i)))
        return out
    }

    fun saveHomeworks(list: List<Homework>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        putS("hw", arr.toString())
    }

    // Cumartesiye taşınan bloklar
    fun carry(): MutableList<Block> = readBlocks("carry")
    fun saveCarry(list: List<Block>) = writeBlocks("carry", list)

    // Zorlanılan konular
    fun hard(): MutableList<Block> = readBlocks("hard")
    fun saveHard(list: List<Block>) = writeBlocks("hard", list)

    private fun readBlocks(k: String): MutableList<Block> {
        val arr = try { JSONArray(p.getString(k, "[]")) } catch (e: Exception) { JSONArray() }
        val out = mutableListOf<Block>()
        for (i in 0 until arr.length()) out.add(Block.from(arr.getJSONObject(i)))
        return out
    }

    private fun writeBlocks(k: String, list: List<Block>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        putS(k, arr.toString())
    }

    // Son girilen konu (hazırlık bloklarında gösterilir)
    fun lastTopic(subj: String): String = p.getString("last_$subj", "") ?: ""
    fun setLastTopic(subj: String, t: String) = putS("last_$subj", t)

    // Kaçış denemeleri
    fun escapes(d: LocalDate): Int = p.getInt("esc_" + key(d), 0)
    fun addEscape(d: LocalDate) {
        val k = "esc_" + key(d)
        p.edit().putInt(k, escapes(d) + 1).apply()
        Sync.enqueue(JSONObject().put("t", "add").put("k", k).put("y", "i").put("v", 1))
    }

    // ilerlet katılımı
    fun ilerletDone(d: LocalDate): Boolean = p.getBoolean("ilr_" + key(d), false)
    fun setIlerletDone(d: LocalDate) = putB("ilr_" + key(d), true)

    // Günlük kayıt (veli paneli)
    fun log(text: String) {
        val arr = try { JSONArray(p.getString("log", "[]")) } catch (e: Exception) { JSONArray() }
        val out = JSONArray()
        val entry = JSONObject().put("t", LocalDateTime.now().format(logFmt)).put("x", "Telefon: $text")
        out.put(entry)
        for (i in 0 until minOf(arr.length(), 79)) out.put(arr.get(i))
        p.edit().putString("log", out.toString()).apply()
        Sync.enqueue(JSONObject().put("t", "log").put("v", entry))
    }

    fun logs(): List<Pair<String, String>> {
        val arr = try { JSONArray(p.getString("log", "[]")) } catch (e: Exception) { JSONArray() }
        val out = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Pair(o.optString("t"), o.optString("x")))
        }
        return out
    }

    fun newId(): String = System.currentTimeMillis().toString(36)
}
