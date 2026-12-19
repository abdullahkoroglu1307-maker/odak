using System.Globalization;
using System.Text.Json.Nodes;

namespace Odak;

/// <summary>Bir çalışma bloğu (telefondakiyle aynı JSON: s, k, m, d, h, n).</summary>
public class Blk
{
    public string S = "", K = "", H = "", N = "";
    public int M = 25;
    public bool D;

    public Blk() { }
    public Blk(string s, string k, int m = 25, string h = "", string n = "") { S = s; K = k; M = m; H = h; N = n; }

    public static Blk From(JsonNode o) => new()
    {
        S = (string)o?["s"] ?? "", K = (string)o?["k"] ?? "", M = (int?)o?["m"] ?? 25,
        D = (bool?)o?["d"] ?? false, H = (string)o?["h"] ?? "", N = (string)o?["n"] ?? ""
    };

    public JsonObject ToJson() => new() { ["s"] = S, ["k"] = K, ["m"] = M, ["d"] = D, ["h"] = H, ["n"] = N };
}

public class DayData
{
    public bool E, C, Exists;
    public JsonObject T = new();
    public List<Blk> B = new();

    public string Topic(string subj) => (string)T[subj] ?? "";

    public static DayData Load(DateTime d)
    {
        var s = Me.Str("day_" + Plan.Key(d));
        if (s.Length == 0) return new DayData();
        try
        {
            var o = JsonNode.Parse(s)!.AsObject();
            var day = new DayData
            {
                E = (bool?)o["e"] ?? false, C = (bool?)o["c"] ?? false, Exists = true,
                T = o["t"]?.AsObject()?.DeepClone().AsObject() ?? new JsonObject()
            };
            foreach (var b in o["b"]?.AsArray() ?? new JsonArray()) day.B.Add(Blk.From(b));
            return day;
        }
        catch { return new DayData(); }
    }

    public void Save(DateTime d)
    {
        Exists = true;
        var arr = new JsonArray();
        foreach (var b in B) arr.Add(b.ToJson());
        var o = new JsonObject { ["e"] = E, ["t"] = T.DeepClone(), ["b"] = arr, ["c"] = C };
        Me.Set("day_" + Plan.Key(d), "s", o.ToJsonString());
    }
}

public class Hw
{
    public string Id = "", S = "", D = "", Due = "";
    public int B = 1;
}

/// <summary>Kendi (u_ben_...) verilerim: telefonla ortak.</summary>
public static class Me
{
    public static string Str(string k) => Store.Str($"u_{Store.Me}_{k}");
    public static long Long(string k) => Store.Long($"u_{Store.Me}_{k}");
    public static void Set(string k, string y, string v) => Store.SetTyped($"u_{Store.Me}_{k}", y, v);
    public static void Add(string k, string y, long v) => Store.AddTyped($"u_{Store.Me}_{k}", y, v);

    public static List<Hw> Homeworks()
    {
        var list = new List<Hw>();
        try
        {
            foreach (var o in JsonNode.Parse(Str("hw").Length > 0 ? Str("hw") : "[]")!.AsArray())
                list.Add(new Hw { Id = (string)o!["id"] ?? "", S = (string)o["s"] ?? "", D = (string)o["d"] ?? "", Due = (string)o["due"] ?? "", B = (int?)o["b"] ?? 1 });
        }
        catch { }
        return list;
    }

    public static void SaveHomeworks(IEnumerable<Hw> list)
    {
        var arr = new JsonArray();
        foreach (var h in list) arr.Add(new JsonObject { ["id"] = h.Id, ["s"] = h.S, ["d"] = h.D, ["due"] = h.Due, ["b"] = h.B });
        Set("hw", "s", arr.ToJsonString());
    }

    public static List<Blk> Blocks(string k)
    {
        var list = new List<Blk>();
        try { foreach (var o in JsonNode.Parse(Str(k).Length > 0 ? Str(k) : "[]")!.AsArray()) list.Add(Blk.From(o)); } catch { }
        return list;
    }

    public static void SaveBlocks(string k, IEnumerable<Blk> list)
    {
        var arr = new JsonArray();
        foreach (var b in list) arr.Add(b.ToJson());
        Set(k, "s", arr.ToJsonString());
    }

    public static string School => Store.Me == "abdullah" ? "10b" : (Str("school").Length > 0 ? Str("school") : "none");
    public static bool Ilerlet => Store.Me == "abdullah";

    public static long Balance
    {
        get => Long("bal");
        set
        {
            var nv = Math.Max(-3600, value);
            Add("bal", "l", nv - Long("bal"));
        }
    }

    public static string BalanceText()
    {
        var b = Balance;
        return b < 0 ? $"−{-b / 60} dk" : $"{b / 60} dk";
    }

    public static int Reward => Long("reward") > 0 ? (int)Long("reward") : 10;
    public static long RewardMin(long mins) => Math.Max(1, Reward * mins / 25);

    public static void Log(string text)
    {
        JsonArray arr;
        try { arr = JsonNode.Parse(Str("log").Length > 0 ? Str("log") : "[]")!.AsArray(); } catch { arr = new JsonArray(); }
        var outArr = new JsonArray { new JsonObject { ["t"] = DateTime.Now.ToString("dd.MM HH:mm"), ["x"] = "Bilgisayar: " + text } };
        for (int i = 0; i < Math.Min(arr.Count, 79); i++) outArr.Add(arr[i]!.DeepClone());
        Set("log", "s", outArr.ToJsonString());
    }
}

/// <summary>Telefondaki Plan.kt'nin aynısı.</summary>
public static class Plan
{
    public const string EDB = "Türk Dili ve Edebiyatı";
    public const string BOS = "#bos";
    public const string SORU = "#soru";
    public static readonly string[] Dersler = Store.Dersler;
    public static readonly (string key, string label)[] Kinds =
        { ("tekrar", "Konu tekrarı"), ("soru", "Soru çözümü"), ("hazirlik", "Yarına hazırlık"), ("serbest", "Serbest çalışma") };

    public static string Key(DateTime d) => d.ToString("yyyy-MM-dd");
    public static DateTime Parse(string s) => DateTime.ParseExact(s, "yyyy-MM-dd", CultureInfo.InvariantCulture);
    public static int Dow(DateTime d) => d.DayOfWeek == DayOfWeek.Sunday ? 7 : (int)d.DayOfWeek;
    public static string Short(string s) => Store.Short(s);
    public static string TopicText(string raw) => raw.StartsWith("#") ? "" : raw;
    public static string DayName(DateTime d) => Store.DayName(d);
    public static bool IsIlerletDay(int dow) => Me.Ilerlet && dow >= 1 && dow <= 4;
    public static bool NeedsEntry(int dow) => Me.School == "10b" && dow >= 1 && dow <= 5;
    public static int Capacity(int dow) => dow <= 5 ? 3 : dow == 6 ? 4 : 2;

    public static List<string> School(int dow)
    {
        if (Me.School != "10b") return new();
        return dow switch
        {
            1 => new() { EDB, "Kimya", "Coğrafya" },
            2 => new() { EDB, "Almanca", "Matematik" },
            3 => new() { EDB, "İngilizce", "Matematik" },
            4 => new() { "Fizik", "Almanca", "İngilizce" },
            5 => new() { "Biyoloji", "Tarih", "Matematik" },
            _ => new()
        };
    }

    public static List<Blk> Template(int dow)
    {
        if (Me.School != "10b") return new();
        return dow switch
        {
            1 => new() { new("Kimya", "tekrar"), new("Coğrafya", "tekrar"), new("Matematik", "hazirlik") },
            2 => new() { new("Matematik", "tekrar"), new(EDB, "tekrar"), new("Matematik", "soru"), new("Almanca", "mini", 10) },
            3 => new() { new(EDB, "tekrar"), new("Matematik", "tekrar"), new("Fizik", "hazirlik"), new("İngilizce", "mini", 10) },
            4 => new() { new("Fizik", "tekrar"), new("Biyoloji", "hazirlik"), new("Tarih", "hazirlik"), new("Almanca", "mini", 10) },
            5 => new() { new("Matematik", "tekrar"), new("Biyoloji", "tekrar"), new("Tarih", "tekrar") },
            6 => new(),
            _ => new() { new("Kimya", "hazirlik"), new("Coğrafya", "hazirlik"), new("İngilizce", "mini", 10) }
        };
    }

    public static string KindName(string k) => k switch { "tekrar" => "tekrar", "hazirlik" => "hazırlık", "soru" => "soru çözümü", _ => k };

    static void CarryOld(DateTime today)
    {
        var carry = Me.Blocks("carry");
        var hard = Me.Blocks("hard");
        bool changed = false;
        for (int i = 1; i <= 7; i++)
        {
            var d = today.AddDays(-i);
            var day = DayData.Load(d);
            if (!day.Exists || day.C) continue;
            foreach (var b in day.B)
            {
                if (b.D || b.K == "mini" || b.K == "odev") continue;
                if (b.K == "zor") hard.Add(new Blk(b.S, "zor", 25, "", b.N));
                else if (b.K == "eksik") carry.Add(new Blk(b.S, "eksik", 25, "", b.N));
                else carry.Add(new Blk(b.S, "eksik", 25, "", DayName(d) + " kalan " + KindName(b.K)));
            }
            day.C = true;
            day.Save(d);
            changed = true;
        }
        if (changed)
        {
            Me.SaveBlocks("carry", carry);
            Me.SaveBlocks("hard", hard);
        }
    }

    /// <summary>Günün planını kurar; yapılmış, eklenmiş ve cumartesi bloklarını korur.</summary>
    public static void Build(DateTime date)
    {
        var dow = Dow(date);
        CarryOld(date);
        var day = DayData.Load(date);
        var outList = day.B.Where(b => b.D || b.K == "eksik" || b.K == "zor" || b.H.StartsWith("veli")).ToList();
        var doneKeys = day.B.Where(b => b.D).Select(b => b.S + "|" + b.K).ToHashSet();
        foreach (var b in day.B.Where(b => b.H.StartsWith("veli:"))) doneKeys.Add(b.H.Substring(5));
        foreach (var k in ((string)day.T["#skip"] ?? "").Split(',', StringSplitOptions.RemoveEmptyEntries)) doneKeys.Add(k);

        var normal = outList.Count(b => b.K != "mini" && b.H != "veli");
        var hws = Me.Homeworks().Where(h => h.B > 0).OrderBy(h => h.Due).ToList();
        var cap = Capacity(dow) + (hws.Count > 0 && dow <= 5 ? 1 : 0);
        foreach (var h in hws)
        {
            var n = h.B;
            while (n > 0 && normal < cap) { outList.Add(new Blk(h.S, "odev", 25, h.Id, h.D)); normal++; n--; }
        }

        var carry = Me.Blocks("carry");
        if (dow == 6)
        {
            var hard = Me.Blocks("hard");
            while (hard.Count > 0 && outList.Count(b => b.K == "zor") < 3) { outList.Add(hard[0]); hard.RemoveAt(0); }
            while (carry.Count > 0 && outList.Count(b => b.K == "eksik") < 6) { outList.Add(carry[0]); carry.RemoveAt(0); }
            Me.SaveBlocks("hard", hard);
            if (Me.School == "10b") while (outList.Count(b => b.K != "mini") < 4) outList.Add(new Blk("Matematik", "soru"));
        }
        else
        {
            foreach (var t in Template(dow))
            {
                if (doneKeys.Contains(t.S + "|" + t.K)) continue;
                if (t.K == "mini") outList.Add(t);
                else if (normal < cap) { outList.Add(t); normal++; }
                else carry.Add(new Blk(t.S, "eksik", 25, "", DayName(date) + " ödev yüzünden kaydı"));
            }
        }
        Me.SaveBlocks("carry", carry);
        day.B = outList.Where(b => b.K != "mini").Concat(outList.Where(b => b.K == "mini")).ToList();
        day.Save(date);
    }

    public static string Title(Blk b, DayData day)
    {
        var s = Short(b.S);
        switch (b.K)
        {
            case "tekrar":
                var t = day?.Topic(b.S) ?? "";
                if (t == BOS) return s + " · son konudan soru çözümü";
                if (t == SORU) return s + " · derste çözülen soruların tekrarı";
                return t.Length > 0 ? $"{s} · {t} tekrarı" : $"{s} · bugünkü konunun tekrarı";
            case "hazirlik": return s + " · yarına hazırlık";
            case "soru": return s + " · soru çözümü";
            case "mini": return $"{s} · {b.M} dk mini";
            case "odev": return s + " · ödev";
            case "eksik": return s + " · eksik kapatma";
            case "zor": return s + " · zorlanılan konu";
            case "serbest": return s + " · çalışma";
            case "ortak": return b.N.Length > 0 ? $"{s} · {b.N}" : s + " · ortak çalışma";
            default: return s;
        }
    }

    public static string Subtitle(Blk b, DayData day)
    {
        switch (b.K)
        {
            case "tekrar":
                var t = day?.Topic(b.S) ?? "";
                if (t == BOS) { var l = Me.Str("last_" + b.S); return l.Length > 0 ? "Ders boş geçti · son konu: " + l : "Ders boş geçti"; }
                if (t == SORU) return $"Benzer sorular çöz · {b.M} dk";
                return $"{b.M} dk odak";
            case "odev": return b.N.Length > 0 ? b.N : "Ödev bloğu";
            case "hazirlik": { var l = Me.Str("last_" + b.S); return l.Length > 0 ? "Son konu: " + l : $"{b.M} dk odak"; }
            case "eksik":
            case "zor": return b.N.Length > 0 ? b.N : $"{b.M} dk odak";
            case "mini": return "Kelime ve kısa tekrar";
            case "ortak": return $"Ortak periyot · {b.M} dk";
            default: return $"{b.M} dk odak";
        }
    }

    public static List<string> Times(DateTime date, List<Blk> blocks)
    {
        if (Dow(date) > 5) return blocks.Select(_ => "").ToList();
        var m = 17 * 60;
        var list = new List<string>();
        foreach (var b in blocks) { list.Add($"{m / 60:00}:{m % 60:00}"); m += b.K == "mini" ? 15 : 30; }
        return list;
    }
}

public class RobotItem
{
    public DateTime Date;
    public string Subj = "", Kind = "", Note = "";
    public int Min = 25;
}

/// <summary>Program robotu: telefondaki Robot.kt'nin aynısı.</summary>
public static class Robot
{
    public static readonly (string key, string label)[] Goals = { ("sinav", "Sınava hazırlık"), ("hafta", "Bu haftayı planla"), ("konu", "Konu bitirme") };

    public static List<RobotItem> LocalPlan(string goal, List<string> subjects, int days, int minutesPerDay, string topics)
    {
        var today = DateTime.Today;
        var subs = subjects.Count == 0 ? new List<string> { "Matematik" } : subjects;
        var perDay = Math.Max(1, minutesPerDay / 25);
        var list = new List<RobotItem>();
        var topic = topics.Trim();
        int k = 0;
        if (goal == "sinav")
        {
            var span = Math.Max(1, days);
            for (int d = 0; d < span; d++)
            {
                var last = d == span - 1;
                var phase = (float)d / span;
                for (int i = 0; i < perDay; i++)
                {
                    var s = subs[k++ % subs.Count];
                    var kind = last || phase < 0.5f ? "tekrar" : "soru";
                    var note = last ? "Son gün: kısa özet ve yanlışlarının tekrarı"
                        : kind == "tekrar" ? (topic.Length > 0 ? "Konu: " + topic : "Konu anlatımı ve özet çıkar") : "Sınav tarzı soru çöz, yanlışları işaretle";
                    list.Add(new RobotItem { Date = today.AddDays(d), Subj = s, Kind = kind, Note = note });
                }
            }
        }
        else if (goal == "konu")
        {
            for (int d = 0; d < Math.Max(1, days); d++)
                for (int i = 0; i < perDay; i++)
                {
                    var s = subs[k++ % subs.Count];
                    var kind = i % 2 == 0 ? "hazirlik" : "soru";
                    list.Add(new RobotItem { Date = today.AddDays(d), Subj = s, Kind = kind, Note = kind == "hazirlik" ? (topic.Length > 0 ? "Yeni konu: " + topic : "Yeni konuyu oku, not çıkar") : "Konuyla ilgili 10 soru" });
                }
        }
        else
        {
            for (int d = 0; d < 7; d++)
                for (int i = 0; i < perDay; i++)
                {
                    var s = subs[k % subs.Count];
                    var kind = (k / subs.Count) % 2 == 0 ? "tekrar" : "soru";
                    k++;
                    list.Add(new RobotItem { Date = today.AddDays(d), Subj = s, Kind = kind, Note = kind == "tekrar" ? "Haftanın konularını tekrar et" : "Karışık soru çöz" });
                }
        }
        return list;
    }

    public static List<RobotItem> ParseAi(JsonArray plan)
    {
        var list = new List<RobotItem>();
        if (plan == null) return list;
        var kinds = Plan.Kinds.Select(x => x.key).ToHashSet();
        foreach (var o in plan)
        {
            try
            {
                var date = Plan.Parse((string)o!["tarih"] ?? "");
                if (date < DateTime.Today || date > DateTime.Today.AddDays(30)) continue;
                var subj = Match((string)o["ders"] ?? "");
                if (subj == null) continue;
                var kind = (string)o["tur"] ?? "tekrar";
                if (!kinds.Contains(kind)) kind = "tekrar";
                var min = Math.Clamp((int?)o["dakika"] ?? 25, 10, 60);
                var note = (string)o["not"] ?? "";
                list.Add(new RobotItem { Date = date, Subj = subj, Kind = kind, Min = min, Note = note.Length > 120 ? note[..120] : note });
            }
            catch { }
        }
        return list.OrderBy(x => x.Date).ToList();
    }

    static string Match(string s)
    {
        var t = s.Trim().ToLower(Store.TR);
        if (t.Length == 0) return null;
        foreach (var d in Plan.Dersler)
        {
            var full = d.ToLower(Store.TR);
            var sh = Plan.Short(d).ToLower(Store.TR);
            if (t == full || t == sh || t.Contains(sh) || sh.Contains(t)) return d;
        }
        return null;
    }

    public static int Apply(List<RobotItem> items)
    {
        int n = 0;
        foreach (var g in items.GroupBy(x => x.Date))
        {
            var day = DayData.Load(g.Key);
            var firstMini = day.B.FindIndex(b => b.K == "mini" && !b.D);
            var at = firstMini >= 0 ? firstMini : day.B.Count;
            foreach (var it in g) { day.B.Insert(at++, new Blk(it.Subj, it.Kind, it.Min, "veli", "Robot: " + it.Note)); n++; }
            day.Save(g.Key);
        }
        Me.Log($"Program robotu {n} blok ekledi");
        return n;
    }

    public static JsonObject Context()
    {
        var week = new JsonArray();
        for (int d = 0; d < 7; d++)
        {
            var date = DateTime.Today.AddDays(d);
            var dow = Plan.Dow(date);
            var school = new JsonArray();
            foreach (var x in Plan.School(dow)) school.Add(Plan.Short(x));
            week.Add(new JsonObject { ["tarih"] = Plan.Key(date), ["gun"] = Plan.DayName(date), ["okulDersleri"] = school, ["ilerlet"] = Plan.IsIlerletDay(dow) });
        }
        var hw = new JsonArray();
        foreach (var h in Me.Homeworks()) hw.Add(new JsonObject { ["ders"] = Plan.Short(h.S), ["odev"] = h.D, ["teslim"] = h.Due });
        var hard = new JsonArray();
        foreach (var b in Me.Blocks("hard")) hard.Add(new JsonObject { ["ders"] = Plan.Short(b.S), ["konu"] = b.N });
        var dersler = new JsonArray();
        foreach (var d in Plan.Dersler) dersler.Add(Plan.Short(d));
        return new JsonObject
        {
            ["bugun"] = Plan.Key(DateTime.Today), ["ogrenci"] = Store.MyName, ["sinif"] = "10. sınıf",
            ["dersler"] = dersler, ["hafta"] = week, ["odevler"] = hw, ["zorlandigiKonular"] = hard
        };
    }
}
