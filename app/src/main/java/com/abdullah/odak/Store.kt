package com.abdullah.odak

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Bir çalışma bloğu. kind: tekrar, hazirlik, soru, mini, odev, eksik, zor, serbest */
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
    var carried: Boolean = false,
    var exists: Boolean = false
) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        blocks.forEach { arr.put(it.toJson()) }
        return JSONObject().put("e", entered).put("t", topics).put("b", arr).put("c", carried)
    }

    fun topic(subj: String): String = topics.optString(subj, "") ?: ""
}

/** Bu telefondaki veriler. Ortak veriler Net üzerinden sunucuya gider. */
object Store {
    private lateinit var p: SharedPreferences
    private val dayFmt: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun init(c: Context) {
        if (!this::p.isInitialized) {
            p = c.applicationContext.getSharedPreferences("odak2", Context.MODE_PRIVATE)
        }
    }

    fun key(d: LocalDate): String = d.format(dayFmt)
    fun parse(s: String): LocalDate = LocalDate.parse(s, dayFmt)

    private fun s(k: String, d: String = ""): String = p.getString(k, d) ?: d
    private fun putS(k: String, v: String) = p.edit().putString(k, v).apply()

    // Profil
    var setupDone: Boolean
        get() = p.getBoolean("setup", false)
        set(v) = p.edit().putBoolean("setup", v).apply()
    /** "abdullah" ya da "cemre" */
    var me: String
        get() = s("me", "abdullah")
        set(v) = putS("me", v)
    val partner: String get() = if (me == "abdullah") "cemre" else "abdullah"
    fun nameOf(id: String): String = if (id == "abdullah") "Abdullah" else if (id == "cemre") "Cemre" else id
    val myName: String get() = nameOf(me)
    val partnerName: String get() = nameOf(partner)

    /** Okul programı: "10b" (Ankara Atatürk Lisesi 10-B) ya da "none" */
    var school: String
        get() = s("school", "10b")
        set(v) = putS("school", v)
    var ilerlet: Boolean
        get() = p.getBoolean("ilerlet", false)
        set(v) = p.edit().putBoolean("ilerlet", v).apply()

    // Sunucu
    var url: String
        get() = s("url")
        set(v) = putS("url", v)
    var code: String
        get() = s("code")
        set(v) = putS("code", v)
    var lastMsgId: Long
        get() = p.getLong("lastMsg", 0L)
        set(v) = p.edit().putLong("lastMsg", v).apply()
    var notifiedMsgId: Long
        get() = p.getLong("notified", 0L)
        set(v) = p.edit().putLong("notified", v).apply()
    var notifiedQ: Long
        get() = p.getLong("notifiedQ", 0L)
        set(v) = p.edit().putLong("notifiedQ", v).apply()
    var notifiedRoom: Long
        get() = p.getLong("notifiedRoom", 0L)
        set(v) = p.edit().putLong("notifiedRoom", v).apply()
    /** Odak sırasında uygulamadan çıkış zamanı (kaçış kontrolü için). */
    var leftAt: Long
        get() = p.getLong("leftAt", 0L)
        set(v) = p.edit().putLong("leftAt", v).apply()
    var lastEscapeMsg: Long
        get() = p.getLong("lastEscMsg", 0L)
        set(v) = p.edit().putLong("lastEscMsg", v).apply()

    var lastNudge: Long
        get() = p.getLong("lastNudge", 0L)
        set(v) = p.edit().putLong("lastNudge", v).apply()
    var readMsgId: Long
        get() = p.getLong("readMsg", 0L)
        set(v) = p.edit().putLong("readMsg", v).apply()
    var lastSync: Long
        get() = p.getLong("lastSync", 0L)
        set(v) = p.edit().putLong("lastSync", v).apply()
    var syncErr: String
        get() = s("syncErr")
        set(v) = putS("syncErr", v)
    var serverOffset: Long
        get() = p.getLong("offset", 0L)
        set(v) = p.edit().putLong("offset", v).apply()

    /** Sunucu saatine göre şimdiki zaman (iki telefonun sayacı aynı olsun). */
    fun now(): Long = System.currentTimeMillis() + serverOffset

    // Sunucudan gelen önbellek
    var srv: JSONObject
        get() = try { JSONObject(s("srv", "{}")) } catch (e: Exception) { JSONObject() }
        set(v) = putS("srv", v.toString())
    var msgs: JSONArray
        get() = try { JSONArray(s("msgs", "[]")) } catch (e: Exception) { JSONArray() }
        set(v) = putS("msgs", v.toString())
    var qs: JSONArray
        get() = try { JSONArray(s("qs", "[]")) } catch (e: Exception) { JSONArray() }
        set(v) = putS("qs", v.toString())
    fun queue(): JSONArray = try { JSONArray(s("queue", "[]")) } catch (e: Exception) { JSONArray() }
    fun saveQueue(q: JSONArray) = putS("queue", q.toString())

    fun srvStr(k: String): String = srv.optJSONObject(k)?.optString("v", "") ?: ""
    fun srvLong(k: String): Long = srvStr(k).toDoubleOrNull()?.toLong() ?: 0L

    // Odak oturumu (bu telefon)
    var inFocus: Boolean
        get() = p.getBoolean("inFocus", false)
        set(v) = p.edit().putBoolean("inFocus", v).apply()
    var focusEnd: Long
        get() = p.getLong("fEnd", 0L)
        set(v) = p.edit().putLong("fEnd", v).apply()
    var focusStart: Long
        get() = p.getLong("fStart", 0L)
        set(v) = p.edit().putLong("fStart", v).apply()
    var pausedRemain: Long
        get() = p.getLong("fPause", 0L)
        set(v) = p.edit().putLong("fPause", v).apply()
    var focusIdx: Int
        get() = p.getInt("fIdx", -1)
        set(v) = p.edit().putInt("fIdx", v).apply()
    var focusDate: String
        get() = s("fDate")
        set(v) = putS("fDate", v)
    /** "blok", "oda" (ortak odak), "ilerlet" */
    var focusKind: String
        get() = s("fKind", "blok")
        set(v) = putS("fKind", v)

    fun focusRunning(): Boolean = inFocus && (focusEnd > now() || pausedRemain > 0L)

    // Günler
    fun day(d: LocalDate): Day {
        val str = p.getString("day_" + key(d), null) ?: return Day()
        return try {
            val o = JSONObject(str)
            val list = mutableListOf<Block>()
            val arr = o.optJSONArray("b") ?: JSONArray()
            for (i in 0 until arr.length()) list.add(Block.from(arr.getJSONObject(i)))
            Day(o.optBoolean("e"), o.optJSONObject("t") ?: JSONObject(), list, o.optBoolean("c"), true)
        } catch (e: Exception) {
            Day()
        }
    }

    fun saveDay(d: LocalDate, day: Day) {
        day.exists = true
        putS("day_" + key(d), day.toJson().toString())
    }

    fun homeworks(): MutableList<Homework> {
        val arr = try { JSONArray(s("hw", "[]")) } catch (e: Exception) { JSONArray() }
        val out = mutableListOf<Homework>()
        for (i in 0 until arr.length()) out.add(Homework.from(arr.getJSONObject(i)))
        return out
    }

    fun saveHomeworks(list: List<Homework>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        putS("hw", arr.toString())
    }

    fun carry(): MutableList<Block> = readBlocks("carry")
    fun saveCarry(list: List<Block>) = writeBlocks("carry", list)
    fun hard(): MutableList<Block> = readBlocks("hard")
    fun saveHard(list: List<Block>) = writeBlocks("hard", list)

    private fun readBlocks(k: String): MutableList<Block> {
        val arr = try { JSONArray(s(k, "[]")) } catch (e: Exception) { JSONArray() }
        val out = mutableListOf<Block>()
        for (i in 0 until arr.length()) out.add(Block.from(arr.getJSONObject(i)))
        return out
    }

    private fun writeBlocks(k: String, list: List<Block>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        putS(k, arr.toString())
    }

    fun lastTopic(subj: String): String = s("last_$subj")
    fun setLastTopic(subj: String, t: String) = putS("last_$subj", t)

    fun ilerletDone(d: LocalDate): Boolean = p.getBoolean("ilr_" + key(d), false)
    fun setIlerletDone(d: LocalDate) = p.edit().putBoolean("ilr_" + key(d), true).apply()

    fun newId(): String = System.currentTimeMillis().toString(36)

    // ---------- Kilit sistemi (sadece Abdullah'ın telefonunda) ----------

    /** Veli kilit kurulumunu bitirdi mi. */
    var pcMinApplied: Long
        get() = p.getLong("pcMinApplied", -1L)
        set(v) = p.edit().putLong("pcMinApplied", v).apply()

    var lockReady: Boolean
        get() = p.getBoolean("lockReady", false)
        set(v) = p.edit().putBoolean("lockReady", v).apply()

    fun lockEnabled(): Boolean = me == "abdullah" && lockReady

    /** Odak sürerken telefon kilitli mi. */
    fun lockActive(): Boolean = lockEnabled() && focusRunning()

    var pin: String
        get() = s("pin")
        set(v) = putS("pin", v)

    /** Kazanılmış telefon süresi (saniye). eFootball ek süresinde eksiye düşebilir. */
    var balanceSec: Long
        get() = p.getLong("bal", 0L)
        set(v) = p.edit().putLong("bal", if (v < -3600L) -3600L else v).apply()

    fun balanceText(): String {
        val m = balanceSec / 60L
        return if (balanceSec < 0L) "−${-m} dk" else "$m dk"
    }

    var rewardPerBlock: Int
        get() = p.getInt("reward", 10)
        set(v) = p.edit().putInt("reward", v).apply()

    /** 25 dakikalık odak için ödül oranı, uzun bloklarda orantılı. */
    fun rewardMin(mins: Long): Long = maxOf(1L, rewardPerBlock * mins / 25L)

    var funApps: Set<String>
        get() = HashSet<String>(p.getStringSet("fun", null) ?: emptySet<String>())
        set(v) = p.edit().putStringSet("fun", HashSet<String>(v)).apply()
    var extraAllowed: Set<String>
        get() = HashSet<String>(p.getStringSet("allow", null) ?: emptySet<String>())
        set(v) = p.edit().putStringSet("allow", HashSet<String>(v)).apply()
    var settingsUntil: Long
        get() = p.getLong("setUntil", 0L)
        set(v) = p.edit().putLong("setUntil", v).apply()
    var graceUntil: Long
        get() = p.getLong("graceUntil", 0L)
        set(v) = p.edit().putLong("graceUntil", v).apply()
    var graceUsed: Boolean
        get() = p.getBoolean("graceUsed", false)
        set(v) = p.edit().putBoolean("graceUsed", v).apply()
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
    var guardOffAt: Long
        get() = p.getLong("guardOff", 0L)
        set(v) = p.edit().putLong("guardOff", v).apply()

    fun escapes(d: LocalDate): Int = p.getInt("esc_" + key(d), 0)
    fun addEscape(d: LocalDate) = p.edit().putInt("esc_" + key(d), escapes(d) + 1).apply()

    /** Veli panelindeki olay kaydı. */
    fun log(text: String) {
        val arr = try { JSONArray(s("log", "[]")) } catch (e: Exception) { JSONArray() }
        val out = JSONArray()
        out.put(JSONObject().put("t", java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM HH:mm"))).put("x", text))
        for (i in 0 until minOf(arr.length(), 79)) out.put(arr.get(i))
        putS("log", out.toString())
    }

    fun logs(): List<Pair<String, String>> {
        val arr = try { JSONArray(s("log", "[]")) } catch (e: Exception) { JSONArray() }
        val out = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Pair(o.optString("t"), o.optString("x")))
        }
        return out
    }
}
