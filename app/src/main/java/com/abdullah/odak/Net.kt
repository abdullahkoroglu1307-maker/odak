package com.abdullah.odak

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.concurrent.Executors

/**
 * Sunucuyla konuşur: sohbet, ortak oda, sorular, ortak hedef ve iki kişinin günlük özeti.
 */
object Net {
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val syncLock = Any()

    @Volatile
    private var running = false

    @Volatile
    var onUpdate: (() -> Unit)? = null

    fun ready(): Boolean = Store.url.isNotBlank() && Store.code.isNotBlank()

    fun enqueue(op: JSONObject) {
        synchronized(lock) {
            val q = Store.queue()
            val out = JSONArray()
            val isSet = op.optString("t") == "set"
            for (i in 0 until q.length()) {
                val o = q.getJSONObject(i)
                if (isSet && o.optString("t") == "set" && o.optString("k") == op.optString("k")) continue
                out.put(o)
            }
            out.put(op)
            Store.saveQueue(out)
        }
    }

    fun set(k: String, v: String) = enqueue(JSONObject().put("t", "set").put("k", k).put("y", "s").put("v", v))
    fun add(k: String, v: Long) = enqueue(JSONObject().put("t", "add").put("k", k).put("y", "l").put("v", v))
    fun message(text: String, kind: String = "text") = enqueue(JSONObject().put("t", "msg").put("kind", kind).put("text", text))

    /** Arka planda eşitle. */
    fun sync() {
        if (!ready() || running) return
        running = true
        exec.execute {
            try {
                syncNow()
            } catch (e: Exception) {
                Store.syncErr = e.message ?: "Bağlantı hatası"
            } finally {
                running = false
                main.post { onUpdate?.invoke() }
            }
        }
    }

    /** Bu iş parçacığında eşitler (bildirim görevi kullanır). */
    fun syncNow(): Boolean = synchronized(syncLock) { syncInner() }

    /** Karşı tarafa "odaktan kaçtı" bildirimi (en fazla 5 dakikada bir). */
    fun escape(text: String) {
        val now = System.currentTimeMillis()
        if (now - Store.lastEscapeMsg < 5 * 60_000L) return
        Store.lastEscapeMsg = now
        message(text, "escape")
    }

    /** Sunucudaki kendi verilerini (u_<ben>_...) telefona yazar. Bekleyen değişiklikler korunur. */
    private fun applyMine(srv: JSONObject) {
        val prefix = "u_${Store.me}_"
        val pendingSet = HashSet<String>()
        val pendingAdd = HashMap<String, Long>()
        synchronized(lock) {
            val q = Store.queue()
            for (i in 0 until q.length()) {
                val o = q.getJSONObject(i)
                val k = o.optString("k")
                if (!k.startsWith(prefix)) continue
                val lk = k.removePrefix(prefix)
                if (o.optString("t") == "set") pendingSet.add(lk)
                if (o.optString("t") == "add") pendingAdd[lk] = (pendingAdd[lk] ?: 0L) + o.optLong("v")
            }
        }
        val keys = srv.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (!k.startsWith(prefix)) continue
            val lk = k.removePrefix(prefix)
            if (!Store.isShared(lk) || lk in pendingSet) continue
            val o = srv.optJSONObject(k) ?: continue
            val y = o.optString("y", "s")
            val v = o.optString("v")
            val add = pendingAdd[lk]
            if (add != null) Store.rawPut(lk, y, ((v.toDoubleOrNull() ?: 0.0).toLong() + add).toString())
            else Store.rawPut(lk, y, v)
        }
    }

    private fun syncInner(): Boolean {
        if (!ready()) return false
        if (!Store.uploadedAll && Store.setupDone) {
            Store.uploadAll()
            Store.uploadedAll = true
        }
        val sent: JSONArray
        synchronized(lock) { sent = Store.queue() }
        val ops = JSONArray()
        for (i in 0 until sent.length()) ops.put(sent.get(i))
        ops.put(JSONObject().put("t", "set").put("k", "u_${Store.me}_today").put("y", "s").put("v", summary().toString()))
        ops.put(JSONObject().put("t", "set").put("k", "u_${Store.me}_seen").put("y", "l").put("v", System.currentTimeMillis().toString()))
        val body = JSONObject().put("key", Store.code).put("me", Store.me).put("since", Store.lastMsgId).put("ops", ops)
        val t0 = System.currentTimeMillis()
        val resp = JSONObject(post(Store.url, body.toString()))
        if (!resp.optBoolean("ok")) {
            Store.syncErr = if (resp.optString("error") == "bad-key") "Oda kodu yanlış" else "Sunucu hatası"
            return false
        }
        val t1 = System.currentTimeMillis()
        val serverNow = resp.optLong("now", 0L)
        if (serverNow > 0L) Store.serverOffset = serverNow - (t0 + t1) / 2
        synchronized(lock) {
            val q = Store.queue()
            val rest = JSONArray()
            for (i in sent.length() until q.length()) rest.put(q.get(i))
            Store.saveQueue(rest)
        }
        Store.srv = resp.optJSONObject("state") ?: JSONObject()
        applyMine(Store.srv)
        val newMsgs = resp.optJSONArray("msgs") ?: JSONArray()
        if (newMsgs.length() > 0) {
            val all = Store.msgs
            for (i in 0 until newMsgs.length()) all.put(newMsgs.get(i))
            val trimmed = JSONArray()
            for (i in maxOf(0, all.length() - 300) until all.length()) trimmed.put(all.get(i))
            Store.msgs = trimmed
            Store.lastMsgId = newMsgs.getJSONObject(newMsgs.length() - 1).optLong("id", Store.lastMsgId)
        }
        Store.qs = resp.optJSONArray("qs") ?: JSONArray()
        Store.lastSync = System.currentTimeMillis()
        Store.syncErr = ""
        return true
    }

    /** Partnerin görebilmesi için bugünün özeti. */
    private fun summary(): JSONObject {
        val today = LocalDate.now()
        val day = Store.day(today)
        val blocks = JSONArray()
        day.blocks.forEach {
            blocks.put(JSONObject().put("t", Plan.title(it, day)).put("d", it.done).put("m", it.min))
        }
        val topics = JSONObject()
        for (s in Plan.school(today.dayOfWeek.value)) {
            val t = day.topic(s)
            if (t.isNotBlank()) topics.put(Plan.short(s), when (t) { Plan.BOS -> "ders boş geçti"; Plan.SORU -> "soru çözüldü"; else -> t })
        }
        val hw = JSONArray()
        Store.homeworks().forEach {
            hw.put(JSONObject().put("s", it.subj).put("d", it.desc).put("due", it.due).put("b", it.blocksLeft))
        }
        val focus = JSONObject().put("on", Store.focusRunning()).put("end", Store.focusEnd)
        if (Store.focusRunning()) {
            val b = Store.day(today).blocks.getOrNull(Store.focusIdx)
            focus.put("subj", if (b != null) Plan.short(b.subj) else "Serbest çalışma")
        }
        return JSONObject().put("date", Store.key(today)).put("blocks", blocks).put("topics", topics)
            .put("hw", hw).put("focus", focus)
    }

    fun image(id: Long, cb: (String) -> Unit) {
        exec.execute {
            val r = try {
                val body = JSONObject().put("key", Store.code).put("me", Store.me).put("act", "img").put("id", id)
                JSONObject(post(Store.url, body.toString())).optString("img", "")
            } catch (e: Exception) {
                ""
            }
            main.post { cb(r) }
        }
    }

    /** Program robotuna soru sorar. Cevap: {ok, mesaj, plan} ya da {ok:false, error}. */
    fun robot(history: JSONArray, cb: (JSONObject) -> Unit) {
        exec.execute {
            val r = try {
                val body = JSONObject().put("key", Store.code).put("me", Store.me).put("act", "robot")
                    .put("history", history).put("ctx", Robot.context())
                JSONObject(post(Store.url, body.toString()))
            } catch (e: Exception) {
                JSONObject().put("ok", false).put("error", "net")
            }
            main.post { cb(r) }
        }
    }

    private fun post(url: String, body: String): String {
        var c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.instanceFollowRedirects = false
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(body) }
        var code = c.responseCode
        var hops = 0
        while (code in 300..399 && hops < 5) {
            val loc = c.getHeaderField("Location") ?: break
            c.disconnect()
            c = URL(loc).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000
            c.readTimeout = 30000
            code = c.responseCode
            hops++
        }
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) throw RuntimeException("Sunucu yanıtı: $code")
        return text
    }
}
