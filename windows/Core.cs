using System.Globalization;
using System.Net;
using System.Text;
using System.Text.Json.Nodes;

namespace Odak;

/// <summary>Bilgisayardaki ayarlar ve sunucudan gelen ortak veriler.</summary>
public static class Store
{
    static readonly object Lk = new();
    static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Odak");
    static readonly string ConfigFile = Path.Combine(Dir, "ayarlar.json");
    static readonly string CacheFile = Path.Combine(Dir, "onbellek.json");

    public static readonly CultureInfo TR = new("tr-TR");

    // Ayarlar
    public static string Me = "";
    public static string Url = "";
    public static string Code = "";
    public static bool LockOn;
    public static string Pin = "";
    public static string Games = "";

    // Sunucudan
    static JsonObject state = new();
    static JsonArray msgs = new();
    static JsonArray queue = new();
    public static long LastMsgId;
    public static long NotifiedMsgId;
    public static long Offset;
    public static DateTime LastSync = DateTime.MinValue;
    public static string LastError = "";

    // Bilgisayardaki odak
    public static bool InFocus;
    public static long FocusStart;
    public static long FocusEnd;
    public static string FocusSubj = "";
    public static string FocusTopic = "";
    public static bool FocusTogether;

    public static bool Ready => Me.Length > 0 && Url.Length > 0 && Code.Length > 0;
    public static string Partner => Me == "abdullah" ? "cemre" : "abdullah";
    public static string NameOf(string id) => id == "abdullah" ? "Abdullah" : id == "cemre" ? "Cemre" : id;
    public static string MyName => NameOf(Me);
    public static string PartnerName => NameOf(Partner);
    public static bool LockEnabled => Me == "abdullah" && LockOn && Pin.Length > 0;
    public static long Now() => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() + Offset;
    public static bool FocusRunning() => InFocus && FocusEnd > Now();

    public static void Load()
    {
        Directory.CreateDirectory(Dir);
        try
        {
            if (File.Exists(ConfigFile))
            {
                var c = JsonNode.Parse(File.ReadAllText(ConfigFile))!.AsObject();
                Me = (string)c["me"] ?? "";
                Url = (string)c["url"] ?? "";
                Code = (string)c["code"] ?? "";
                LockOn = (bool?)c["lock"] ?? false;
                Pin = (string)c["pin"] ?? "";
                Games = (string)c["games"] ?? "";
                LastMsgId = (long?)c["lastMsg"] ?? 0;
                NotifiedMsgId = (long?)c["notified"] ?? 0;
            }
            if (File.Exists(CacheFile))
            {
                var o = JsonNode.Parse(File.ReadAllText(CacheFile))!.AsObject();
                state = o["state"]?.AsObject()?.DeepClone().AsObject() ?? new JsonObject();
                msgs = o["msgs"]?.AsArray()?.DeepClone().AsArray() ?? new JsonArray();
                queue = o["queue"]?.AsArray()?.DeepClone().AsArray() ?? new JsonArray();
            }
        }
        catch { }
    }

    public static void Save()
    {
        lock (Lk)
        {
            try
            {
                Directory.CreateDirectory(Dir);
                var c = new JsonObject
                {
                    ["me"] = Me, ["url"] = Url, ["code"] = Code, ["lock"] = LockOn, ["pin"] = Pin,
                    ["games"] = Games, ["lastMsg"] = LastMsgId, ["notified"] = NotifiedMsgId
                };
                File.WriteAllText(ConfigFile, c.ToJsonString());
                var o = new JsonObject { ["state"] = state.DeepClone(), ["msgs"] = msgs.DeepClone(), ["queue"] = queue.DeepClone() };
                File.WriteAllText(CacheFile, o.ToJsonString());
            }
            catch { }
        }
    }

    // ---------- Okuma ----------

    public static string Str(string k)
    {
        lock (Lk) return (string)state[k]?["v"] ?? "";
    }

    public static long Long(string k) =>
        double.TryParse(Str(k), NumberStyles.Any, CultureInfo.InvariantCulture, out var d) ? (long)d : 0;

    public static JsonObject Obj(string k)
    {
        var s = Str(k);
        if (s.Length == 0) return null;
        try { return JsonNode.Parse(s)!.AsObject(); } catch { return null; }
    }

    public static List<JsonObject> Messages()
    {
        lock (Lk) return msgs.Select(m => m!.AsObject()).ToList();
    }

    public static List<string> Keys()
    {
        lock (Lk) return state.Select(kv => kv.Key).ToList();
    }

    // ---------- Yazma ----------

    static void Enqueue(JsonObject op)
    {
        lock (Lk)
        {
            if ((string)op["t"] == "set")
            {
                var k = (string)op["k"];
                var keep = new JsonArray();
                foreach (var n in queue)
                    if (!((string)n!["t"] == "set" && (string)n["k"] == k)) keep.Add(n.DeepClone());
                queue = keep;
            }
            queue.Add(op);
        }
        Save();
    }

    public static void Set(string k, string v)
    {
        lock (Lk) state[k] = new JsonObject { ["y"] = "s", ["v"] = v };
        Enqueue(new JsonObject { ["t"] = "set", ["k"] = k, ["y"] = "s", ["v"] = v });
    }

    public static void Add(string k, long v)
    {
        lock (Lk) state[k] = new JsonObject { ["y"] = "l", ["v"] = (Long(k) + v).ToString(CultureInfo.InvariantCulture) };
        Enqueue(new JsonObject { ["t"] = "add", ["k"] = k, ["y"] = "l", ["v"] = v });
    }

    public static void Message(string text, string kind = "text")
    {
        Enqueue(new JsonObject { ["t"] = "msg", ["kind"] = kind, ["text"] = text });
        lock (Lk)
            msgs.Add(new JsonObject { ["id"] = long.MaxValue, ["ts"] = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(), ["from"] = Me, ["kind"] = "pending", ["text"] = text });
    }

    // ---------- Eşitleme ----------

    static readonly HttpClient Http = new(new HttpClientHandler { AllowAutoRedirect = false }) { Timeout = TimeSpan.FromSeconds(30) };
    static int running;

    public static async Task<bool> SyncAsync()
    {
        if (!Ready) return false;
        if (Interlocked.Exchange(ref running, 1) == 1) return false;
        try
        {
            JsonArray sent;
            lock (Lk) sent = (JsonArray)queue.DeepClone();
            var ops = (JsonArray)sent.DeepClone();
            var nowMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            ops.Add(new JsonObject { ["t"] = "set", ["k"] = $"u_{Me}_seen", ["y"] = "l", ["v"] = nowMs.ToString() });
            var focus = new JsonObject { ["on"] = FocusRunning(), ["end"] = FocusEnd, ["subj"] = FocusSubj.Length > 0 ? FocusSubj : "Serbest çalışma" };
            ops.Add(new JsonObject { ["t"] = "set", ["k"] = $"u_{Me}_pcfocus", ["y"] = "s", ["v"] = focus.ToJsonString() });
            var body = new JsonObject { ["key"] = Code, ["me"] = Me, ["since"] = LastMsgId, ["ops"] = ops };
            var t0 = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            var text = await PostAsync(Url, body.ToJsonString());
            var t1 = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            var resp = JsonNode.Parse(text)!.AsObject();
            if (!((bool?)resp["ok"] ?? false))
            {
                LastError = (string)resp["error"] == "bad-key" ? "Oda kodu yanlış" : "Sunucu hatası";
                return false;
            }
            var srvNow = (long?)resp["now"] ?? 0;
            if (srvNow > 0) Offset = srvNow - (t0 + t1) / 2;
            lock (Lk)
            {
                var rest = new JsonArray();
                for (int i = sent.Count; i < queue.Count; i++) rest.Add(queue[i]!.DeepClone());
                queue = rest;
                state = resp["state"]?.AsObject()?.DeepClone().AsObject() ?? new JsonObject();
                var keep = new JsonArray();
                foreach (var m in msgs) if ((long?)m!["id"] != long.MaxValue) keep.Add(m.DeepClone());
                foreach (var m in resp["msgs"]?.AsArray() ?? new JsonArray())
                {
                    keep.Add(m!.DeepClone());
                    var id = (long?)m["id"] ?? 0;
                    if (id > LastMsgId) LastMsgId = id;
                }
                while (keep.Count > 300) keep.RemoveAt(0);
                msgs = keep;
            }
            LastSync = DateTime.Now;
            LastError = "";
            Save();
            return true;
        }
        catch (Exception ex)
        {
            LastError = ex.Message;
            return false;
        }
        finally
        {
            Interlocked.Exchange(ref running, 0);
        }
    }

    static async Task<string> PostAsync(string url, string body)
    {
        var res = await Http.PostAsync(url, new StringContent(body, Encoding.UTF8, "application/json"));
        int hops = 0;
        while ((int)res.StatusCode >= 300 && (int)res.StatusCode < 400 && res.Headers.Location != null && hops < 5)
        {
            res = await Http.GetAsync(res.Headers.Location);
            hops++;
        }
        if (res.StatusCode != HttpStatusCode.OK) throw new Exception("Sunucu yanıtı: " + (int)res.StatusCode);
        return await res.Content.ReadAsStringAsync();
    }

    // ---------- Ortak bilgiler ----------

    public static string Today => DateTime.Today.ToString("yyyy-MM-dd");

    public static string DayName(DateTime d)
    {
        var s = TR.DateTimeFormat.GetDayName(d.DayOfWeek);
        return char.ToUpper(s[0], TR) + s[1..];
    }

    public static string Short(string s) => s == "Türk Dili ve Edebiyatı" ? "Edebiyat" : s;

    public static readonly string[] Dersler =
        { "Matematik", "Türk Dili ve Edebiyatı", "Fizik", "Kimya", "Biyoloji", "Tarih", "Coğrafya", "Almanca", "İngilizce" };

    public static bool PartnerOnline()
    {
        var seen = Long($"u_{Partner}_seen");
        return seen > 0 && DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() - seen < 3 * 60_000;
    }

    /// <summary>Partner şu an odakta mı (telefon ya da bilgisayar).</summary>
    public static (bool on, long end, string subj) PartnerFocus()
    {
        var pc = Obj($"u_{Partner}_pcfocus");
        if (pc != null && ((bool?)pc["on"] ?? false) && ((long?)pc["end"] ?? 0) > Now())
            return (true, (long?)pc["end"] ?? 0, (string)pc["subj"] ?? "");
        var t = Obj($"u_{Partner}_today");
        var f = t?["focus"]?.AsObject();
        if (f != null && ((bool?)f["on"] ?? false) && ((long?)f["end"] ?? 0) > Now())
            return (true, (long?)f["end"] ?? 0, (string)f["subj"] ?? "");
        return (false, 0, "");
    }

    public static long MinutesOn(string who, DateTime d) => Long($"u_{who}_min_" + d.ToString("yyyy-MM-dd"));

    public static int Streak()
    {
        var d = DateTime.Today;
        if (MinutesOn("abdullah", d) <= 0 || MinutesOn("cemre", d) <= 0) d = d.AddDays(-1);
        int n = 0;
        while (n < 30 && MinutesOn("abdullah", d) > 0 && MinutesOn("cemre", d) > 0) { n++; d = d.AddDays(-1); }
        return n;
    }

    public static (long start, long end, string by, int min, string subj, string topic, string plan)? Room()
    {
        var o = Obj("room");
        if (o == null) return null;
        return ((long?)o["start"] ?? 0, (long?)o["end"] ?? 0, (string)o["by"] ?? "", (int?)o["min"] ?? 25,
            (string)o["subj"] ?? "", (string)o["topic"] ?? "", (string)o["plan"] ?? "");
    }

    public static void SetRoom(JsonObject o) => Set("room", o.ToJsonString());
}

/// <summary>Ortak periyot: telefondaki SharedPlan ile aynı biçim.</summary>
public class SharedPlan
{
    public string Id = "", By = "", Date = "", Time = "", Subj = "", Topic = "", Status = "bekliyor";
    public int Min = 25;

    public string Key => $"ortak_{Id}_{Date}";

    public long StartMs()
    {
        try
        {
            var dt = DateTime.ParseExact(Date + " " + Time, "yyyy-MM-dd HH:mm", CultureInfo.InvariantCulture);
            return new DateTimeOffset(dt).ToUnixTimeMilliseconds();
        }
        catch { return 0; }
    }

    public long EndMs() => StartMs() + Min * 60_000L;

    public JsonObject ToJson() => new()
    {
        ["id"] = Id, ["by"] = By, ["date"] = Date, ["time"] = Time, ["min"] = Min,
        ["subj"] = Subj, ["topic"] = Topic, ["status"] = Status
    };

    public string Label()
    {
        var d = DateTime.ParseExact(Date, "yyyy-MM-dd", CultureInfo.InvariantCulture);
        var day = d == DateTime.Today ? "Bugün" : d == DateTime.Today.AddDays(1) ? "Yarın" : Store.DayName(d);
        return $"{day} {Time} · {Min} dk";
    }

    public string What() => Store.Short(Subj) + (Topic.Length > 0 ? " · " + Topic : "");

    public static List<SharedPlan> Upcoming()
    {
        var list = new List<SharedPlan>();
        foreach (var k in Store.Keys().Where(k => k.StartsWith("ortak_")))
        {
            var o = Store.Obj(k);
            if (o == null) continue;
            list.Add(new SharedPlan
            {
                Id = (string)o["id"] ?? "", By = (string)o["by"] ?? "", Date = (string)o["date"] ?? "",
                Time = (string)o["time"] ?? "", Min = (int?)o["min"] ?? 25, Subj = (string)o["subj"] ?? "",
                Topic = (string)o["topic"] ?? "", Status = (string)o["status"] ?? "bekliyor"
            });
        }
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        return list.Where(p => (p.Status == "bekliyor" || p.Status == "onay") && p.EndMs() > now).OrderBy(p => p.StartMs()).ToList();
    }

    public void Save() => Store.Set(Key, ToJson().ToJsonString());
}
