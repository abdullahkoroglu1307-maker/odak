using System.Globalization;
using System.Net;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace Odak;

/// <summary>Telefonla ortak veri. Sunucudaki anahtarların bilgisayardaki kopyası.</summary>
public static class Store
{
    static readonly object Lk = new();
    static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Odak");
    static readonly string StateFile = Path.Combine(Dir, "state.json");
    static readonly string QueueFile = Path.Combine(Dir, "queue.json");
    static readonly string ConfigFile = Path.Combine(Dir, "config.json");

    static Dictionary<string, (string y, string v)> state = new();
    static JsonArray queue = new();

    public static string Url = "";
    public static string Key = "";
    public static DateTime LastSync = DateTime.MinValue;
    public static string LastError = "";

    public static readonly CultureInfo TR = new("tr-TR");

    public static void Load()
    {
        Directory.CreateDirectory(Dir);
        try
        {
            if (File.Exists(ConfigFile))
            {
                var c = JsonNode.Parse(File.ReadAllText(ConfigFile))!.AsObject();
                Url = (string)c["url"] ?? "";
                Key = (string)c["key"] ?? "";
            }
        }
        catch { }
        try
        {
            if (File.Exists(StateFile))
            {
                var o = JsonNode.Parse(File.ReadAllText(StateFile))!.AsObject();
                foreach (var kv in o)
                    state[kv.Key] = ((string)kv.Value!["y"] ?? "s", (string)kv.Value!["v"] ?? "");
            }
        }
        catch { }
        try
        {
            if (File.Exists(QueueFile)) queue = JsonNode.Parse(File.ReadAllText(QueueFile))!.AsArray();
        }
        catch { queue = new JsonArray(); }
    }

    public static void SaveConfig()
    {
        Directory.CreateDirectory(Dir);
        var o = new JsonObject { ["url"] = Url, ["key"] = Key };
        File.WriteAllText(ConfigFile, o.ToJsonString());
    }

    static void Persist()
    {
        try
        {
            var o = new JsonObject();
            foreach (var kv in state) o[kv.Key] = new JsonObject { ["y"] = kv.Value.y, ["v"] = kv.Value.v };
            File.WriteAllText(StateFile, o.ToJsonString());
            File.WriteAllText(QueueFile, queue.ToJsonString());
        }
        catch { }
    }

    public static bool Paired => Url.Length > 0 && Key.Length > 0;

    // Okuma
    public static string Str(string k, string def = "") { lock (Lk) return state.TryGetValue(k, out var e) ? e.v : def; }
    public static long Long(string k, long def = 0) => double.TryParse(Str(k, ""), NumberStyles.Any, CultureInfo.InvariantCulture, out var d) ? (long)d : def;
    public static int Int(string k, int def = 0) => (int)Long(k, def);
    public static bool Bool(string k) => Str(k, "false") == "true";

    // Yazma (sunucuya da gider)
    public static void Set(string k, string y, string v)
    {
        lock (Lk)
        {
            state[k] = (y, v);
            var list = new JsonArray();
            foreach (var n in queue)
            {
                if ((string)n!["t"] == "set" && (string)n["k"] == k) continue;
                list.Add(n.DeepClone());
            }
            list.Add(new JsonObject { ["t"] = "set", ["k"] = k, ["y"] = y, ["v"] = v });
            queue = list;
            Persist();
        }
    }

    public static void SetLong(string k, long v) => Set(k, "l", v.ToString(CultureInfo.InvariantCulture));
    public static void SetInt(string k, int v) => Set(k, "i", v.ToString(CultureInfo.InvariantCulture));
    public static void SetBool(string k, bool v) => Set(k, "b", v ? "true" : "false");
    public static void SetStr(string k, string v) => Set(k, "s", v);

    public static void Add(string k, string y, long delta)
    {
        if (delta == 0) return;
        lock (Lk)
        {
            long cur = 0;
            if (state.TryGetValue(k, out var e2) && double.TryParse(e2.v, NumberStyles.Any, CultureInfo.InvariantCulture, out var d2)) cur = (long)d2;
            state[k] = (y, (cur + delta).ToString(CultureInfo.InvariantCulture));
            queue.Add(new JsonObject { ["t"] = "add", ["k"] = k, ["y"] = y, ["v"] = delta });
            Persist();
        }
    }

    public static void Log(string text)
    {
        var entry = new JsonObject { ["t"] = DateTime.Now.ToString("dd.MM HH:mm"), ["x"] = "Bilgisayar: " + text };
        lock (Lk)
        {
            queue.Add(new JsonObject { ["t"] = "log", ["v"] = entry });
            Persist();
        }
    }

    // Kısayollar
    public static long Balance
    {
        get => Long("bal");
        set
        {
            var nv = Math.Max(-3600, value);
            Add("bal", "l", nv - Balance);
        }
    }

    public static string BalanceText()
    {
        var b = Balance;
        return b < 0 ? $"−{-b / 60} dk" : $"{b / 60} dk";
    }

    public static bool LockActive()
    {
        if (!Bool("inFocus")) return false;
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        return Long("fEnd") > now || Long("fPause") > 0;
    }

    public static HashSet<string> ExeList(string k) =>
        Str(k).Split(new[] { '\n', '\r', ',', ';' }, StringSplitOptions.RemoveEmptyEntries)
            .Select(s => s.Trim().ToLowerInvariant().Replace(".exe", ""))
            .Where(s => s.Length > 0).ToHashSet();

    // Senkron
    static readonly HttpClient Http = new(new HttpClientHandler { AllowAutoRedirect = false }) { Timeout = TimeSpan.FromSeconds(25) };
    static int running;

    public static async Task<bool> SyncAsync()
    {
        if (!Paired) return false;
        if (Interlocked.Exchange(ref running, 1) == 1) return false;
        try
        {
            JsonArray sent;
            lock (Lk) sent = (JsonArray)queue.DeepClone();
            var ops = (JsonArray)sent.DeepClone();
            ops.Add(new JsonObject { ["t"] = "set", ["k"] = "pc_seen", ["y"] = "l", ["v"] = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds().ToString() });
            var body = new JsonObject { ["key"] = Key, ["device"] = "bilgisayar", ["ops"] = ops };
            var text = await PostAsync(Url, body.ToJsonString());
            var resp = JsonNode.Parse(text)!.AsObject();
            if (!(bool)(resp["ok"] ?? false))
            {
                LastError = (string)resp["error"] == "bad-key" ? "Aile kodu yanlış" : "Sunucu hatası";
                return false;
            }
            var st = resp["state"]?.AsObject() ?? new JsonObject();
            lock (Lk)
            {
                var rest = new JsonArray();
                for (int i = sent.Count; i < queue.Count; i++) rest.Add(queue[i]!.DeepClone());
                queue = rest;
                var fresh = new Dictionary<string, (string, string)>();
                foreach (var kv in st)
                    fresh[kv.Key] = ((string)kv.Value!["y"] ?? "s", (string)kv.Value!["v"] ?? "");
                state = fresh;
                foreach (var n in queue)
                {
                    var t = (string)n!["t"];
                    var k = (string)n["k"];
                    if (t == "set" && k != null) state[k] = ((string)n["y"] ?? "s", (string)n["v"] ?? "");
                    else if (t == "add" && k != null)
                    {
                        long cur = 0;
                        if (state.TryGetValue(k, out var e) && double.TryParse(e.v, NumberStyles.Any, CultureInfo.InvariantCulture, out var d)) cur = (long)d;
                        var dv = double.Parse(n["v"]!.ToJsonString(), CultureInfo.InvariantCulture);
                        state[k] = ((string)n["y"] ?? "l", (cur + (long)dv).ToString(CultureInfo.InvariantCulture));
                    }
                }
                Persist();
            }
            LastSync = DateTime.Now;
            LastError = "";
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
            var loc = res.Headers.Location;
            res = await Http.GetAsync(loc);
            hops++;
        }
        if (res.StatusCode != HttpStatusCode.OK) throw new Exception("Sunucu yanıtı: " + (int)res.StatusCode);
        return await res.Content.ReadAsStringAsync();
    }
}

/// <summary>Telefondaki plan mantığının bilgisayardaki karşılığı.</summary>
public static class Plan
{
    public const string EDB = "Türk Dili ve Edebiyatı";

    public static string Today => DateTime.Today.ToString("yyyy-MM-dd");
    public static string Short(string s) => s == EDB ? "Edebiyat" : s;
    public static int Dow(DateTime d) => d.DayOfWeek == DayOfWeek.Sunday ? 7 : (int)d.DayOfWeek;
    public static bool IlerletDay(int dow) => dow >= 1 && dow <= 4;
    public static bool NeedsEntry(int dow) => dow >= 1 && dow <= 5;

    public static string DayName(DateTime d)
    {
        var s = Store.TR.DateTimeFormat.GetDayName(d.DayOfWeek);
        return char.ToUpper(s[0], Store.TR) + s[1..];
    }

    public static JsonObject Day(string date)
    {
        try
        {
            var s = Store.Str("day_" + date, "");
            if (s.Length > 0) return JsonNode.Parse(s)!.AsObject();
        }
        catch { }
        return null;
    }

    public static void SaveDay(string date, JsonObject day) => Store.SetStr("day_" + date, day.ToJsonString());

    public static string Topic(JsonObject day, string subj) => (string)day?["t"]?[subj] ?? "";

    public static string Title(JsonObject b, JsonObject day)
    {
        var subj = (string)b["s"] ?? "";
        var s = Short(subj);
        var k = (string)b["k"] ?? "";
        var m = (int?)b["m"] ?? 25;
        switch (k)
        {
            case "tekrar":
                var t = Topic(day, subj);
                if (t == "#bos") return s + " · son konudan soru çözümü";
                if (t == "#soru") return s + " · derste çözülen soruların tekrarı";
                return t.Length > 0 ? $"{s} · {t} tekrarı" : $"{s} · bugünkü konunun tekrarı";
            case "hazirlik": return s + " · yarına hazırlık";
            case "soru": return s + " · soru çözümü";
            case "mini": return $"{s} · {m} dk mini";
            case "odev": return s + " · ödev";
            case "eksik": return s + " · eksik kapatma";
            case "zor": return s + " · zorlanılan konu";
            case "serbest": return s + " · çalışma";
            default: return s;
        }
    }

    public static string Sub(JsonObject b)
    {
        var k = (string)b["k"] ?? "";
        var n = (string)b["n"] ?? "";
        if ((k == "odev" || k == "eksik" || k == "zor") && n.Length > 0) return n;
        if (k == "hazirlik")
        {
            var t = Store.Str("last_" + (string)b["s"]);
            if (t.Length > 0) return "Son konu: " + t;
        }
        return $"{(int?)b["m"] ?? 25} dk odak";
    }

    public static int RewardMin(string kind, int min = 25)
    {
        var r = Store.Int("reward", 10);
        if (r <= 0) r = 10;
        return kind switch { "mini" => Math.Max(1, r / 2), "ilerlet" => 20, _ => Math.Max(1, r * min / 25) };
    }

    public static int RewardXp(string kind) => kind switch { "mini" => 20, "ilerlet" => 80, _ => 50 };

    /// <summary>Odak bloğu bitince: telefondaki complete() ile aynı.</summary>
    public static void Complete(bool hard)
    {
        var date = Store.Str("fDate", Today);
        string kind;
        int min = 25;
        bool reward = true;
        if (Store.Str("fKind", "blok") == "ilerlet")
        {
            kind = "ilerlet";
            if (Store.Bool("ilr_" + date)) reward = false;
            Store.SetBool("ilr_" + date, true);
            if (reward) Store.Log("ilerlet.com dersine katıldı");
        }
        else
        {
            var day = Day(date);
            var blocks = day?["b"]?.AsArray();
            var idx = Store.Int("fIdx", -1);
            var b = (blocks != null && idx >= 0 && idx < blocks.Count) ? blocks[idx]!.AsObject() : null;
            kind = (string)b?["k"] ?? "tekrar";
            min = (int?)b?["m"] ?? 25;
            if (b == null || ((bool?)b["d"] ?? false)) reward = false;
            if (b != null && !((bool?)b["d"] ?? false))
            {
                b["d"] = true;
                var subj = (string)b["s"] ?? "";
                if (kind == "odev")
                {
                    var hw = JsonNode.Parse(Store.Str("hw", "[]"))!.AsArray();
                    var outHw = new JsonArray();
                    foreach (var h in hw)
                    {
                        var o = h!.AsObject();
                        if ((string)o["id"] == (string)b["h"]) o["b"] = ((int?)o["b"] ?? 1) - 1;
                        if (((int?)o["b"] ?? 0) > 0) outHw.Add(o.DeepClone());
                    }
                    Store.SetStr("hw", outHw.ToJsonString());
                }
                if (hard)
                {
                    var hl = JsonNode.Parse(Store.Str("hard", "[]"))!.AsArray();
                    var topic = Topic(day, subj);
                    if (topic.StartsWith("#") || topic.Length == 0) topic = Store.Str("last_" + subj);
                    hl.Add(new JsonObject { ["s"] = subj, ["k"] = "zor", ["m"] = 25, ["d"] = false, ["h"] = "", ["n"] = topic.Length > 0 ? topic : "Zorlandığın konu" });
                    Store.SetStr("hard", hl.ToJsonString());
                    Store.Log(Short(subj) + ": zorlandım işaretlendi");
                }
                var all = blocks!.All(x => (bool?)x!["d"] ?? false);
                if (all && !((bool?)day["bonus"] ?? false))
                {
                    day["bonus"] = true;
                    DayCompleted(date);
                }
                SaveDay(date, day);
            }
        }
        if (reward)
        {
            Store.Balance = Store.Balance + RewardMin(kind, min) * 60L;
            Store.Add("xp", "i", RewardXp(kind));
        }
        Store.SetBool("inFocus", false);
        Store.SetLong("fEnd", 0);
        Store.SetLong("fPause", 0);
        _ = Store.SyncAsync();
    }

    static void DayCompleted(string date)
    {
        Store.Balance = Store.Balance + 20 * 60;
        var y = DateTime.Parse(date, CultureInfo.InvariantCulture).AddDays(-1).ToString("yyyy-MM-dd");
        var streak = Store.Str("streakDate") == y ? Store.Int("streak") + 1 : 1;
        Store.SetInt("streak", streak);
        Store.SetStr("streakDate", date);
        Store.Log($"Günün tüm blokları bitti, seri {streak} gün");
        if (streak % 7 == 0)
        {
            Store.Balance = Store.Balance + 3600;
            Store.Log("7 günlük seri bonusu: +60 dk");
        }
    }

    public static void StartBlock(int idx, int minutes)
    {
        Store.SetInt("fIdx", idx);
        Store.SetStr("fDate", Today);
        Store.SetStr("fKind", "blok");
        Store.SetLong("fPause", 0);
        Store.SetLong("fEnd", DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() + minutes * 60_000L);
        Store.SetBool("inFocus", true);
        _ = Store.SyncAsync();
    }

    public static void StartIlerlet()
    {
        var end = DateTime.Today.AddHours(21).AddMinutes(20);
        var mins = Math.Clamp((long)(end - DateTime.Now).TotalMinutes, 30, 140);
        Store.SetInt("fIdx", -1);
        Store.SetStr("fDate", Today);
        Store.SetStr("fKind", "ilerlet");
        Store.SetLong("fPause", 0);
        Store.SetLong("fEnd", DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() + mins * 60_000L);
        Store.SetBool("inFocus", true);
        _ = Store.SyncAsync();
    }
}
