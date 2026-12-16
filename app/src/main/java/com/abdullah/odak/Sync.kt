package com.abdullah.odak

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Telefon ile bilgisayarı Apps Script sunucusu üzerinden eşitler.
 * Değişiklikler kuyruğa yazılır, gönderilir, sunucunun son hali geri alınır.
 */
object Sync {
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile
    private var running = false

    /** Eşitleme bitince ekranı yenilemek için. */
    @Volatile
    var onUpdate: (() -> Unit)? = null

    fun paired(): Boolean = Store.syncUrl.isNotBlank() && Store.syncKey.isNotBlank()

    fun enqueue(op: JSONObject) {
        if (!paired()) return
        synchronized(lock) {
            val q = Store.queue()
            val out = JSONArray()
            val isSet = op.optString("t") == "set"
            val k = op.optString("k")
            for (i in 0 until q.length()) {
                val o = q.getJSONObject(i)
                if (isSet && o.optString("t") == "set" && o.optString("k") == k) continue
                out.put(o)
            }
            out.put(op)
            // Çok uzun süre bağlantı yoksa en eski kayıtlar atılır
            val trimmed = JSONArray()
            val start = maxOf(0, out.length() - 600)
            for (i in start until out.length()) trimmed.put(out.get(i))
            Store.saveQueue(trimmed)
        }
    }

    fun now() {
        if (!paired() || running) return
        running = true
        exec.execute {
            try {
                run()
            } catch (e: Exception) {
                Store.syncErr = e.message ?: "Bağlantı hatası"
            } finally {
                running = false
            }
        }
    }

    private fun run() {
        val sent: JSONArray
        synchronized(lock) { sent = Store.queue() }
        val ops = JSONArray()
        for (i in 0 until sent.length()) ops.put(sent.get(i))
        ops.put(JSONObject().put("t", "set").put("k", "phone_seen").put("y", "l").put("v", System.currentTimeMillis().toString()))
        val body = JSONObject().put("key", Store.syncKey).put("device", "telefon").put("ops", ops)
        val resp = JSONObject(post(Store.syncUrl, body.toString()))
        if (!resp.optBoolean("ok")) {
            Store.syncErr = if (resp.optString("error") == "bad-key") "Aile kodu yanlış" else "Sunucu hatası"
            return
        }
        val state = resp.optJSONObject("state") ?: JSONObject()
        synchronized(lock) {
            // Gönderilenleri kuyruktan çıkar
            val q = Store.queue()
            val rest = JSONArray()
            for (i in sent.length() until q.length()) rest.put(q.get(i))
            Store.saveQueue(rest)
            // Sunucunun halini yaz
            val keys = state.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = state.optJSONObject(k) ?: continue
                Store.rawPut(k, o.optString("y", "s"), o.optString("v"))
            }
            // Bu arada oluşan değişiklikleri tekrar uygula
            for (i in 0 until rest.length()) {
                val o = rest.getJSONObject(i)
                when (o.optString("t")) {
                    "set" -> Store.rawPut(o.optString("k"), o.optString("y", "s"), o.optString("v"))
                    "add" -> {
                        val k = o.optString("k")
                        val cur = state.optJSONObject(k)?.optString("v")?.toDoubleOrNull() ?: 0.0
                        val v = cur + o.optDouble("v", 0.0)
                        Store.rawPut(k, o.optString("y", "l"), v.toLong().toString())
                    }
                }
            }
        }
        Store.syncLast = System.currentTimeMillis()
        Store.syncErr = ""
        main.post { onUpdate?.invoke() }
    }

    private fun post(url: String, body: String): String {
        var c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.instanceFollowRedirects = false
        c.connectTimeout = 15000
        c.readTimeout = 20000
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
            c.readTimeout = 20000
            code = c.responseCode
            hops++
        }
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) throw RuntimeException("Sunucu yanıtı: $code")
        return text
    }
}
