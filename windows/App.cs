using System.Diagnostics;
using System.Drawing.Drawing2D;
using System.Runtime.InteropServices;
using System.Text.Json.Nodes;
using Microsoft.Win32;

namespace Odak;

static class Program
{
    [STAThread]
    static void Main()
    {
        using var mutex = new Mutex(true, "OdakBirlikteTekKopya", out bool first);
        if (!first) return;
        ApplicationConfiguration.Initialize();
        Store.Load();
        try
        {
            using var run = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run", true);
            run?.SetValue("Odak", "\"" + Environment.ProcessPath + "\"");
        }
        catch { }
        Application.Run(new MainForm());
    }
}

static class C
{
    public static readonly Color BG = ColorTranslator.FromHtml("#15131E");
    public static readonly Color CARD = ColorTranslator.FromHtml("#221F31");
    public static readonly Color LINE = ColorTranslator.FromHtml("#38334F");
    public static readonly Color TEXT = ColorTranslator.FromHtml("#F5F3FA");
    public static readonly Color MUTED = ColorTranslator.FromHtml("#A7A1BC");
    public static readonly Color SOFT = ColorTranslator.FromHtml("#D2CDE3");
    public static readonly Color LIME = ColorTranslator.FromHtml("#C6F24E");
    public static readonly Color LIME_DARK = ColorTranslator.FromHtml("#262D14");
    public static readonly Color PINK = ColorTranslator.FromHtml("#FF8FC7");
    public static readonly Color PINK_DARK = ColorTranslator.FromHtml("#3A1F31");
    public static readonly Color LILAC = ColorTranslator.FromHtml("#A99BFF");
    public static readonly Color ORANGE = ColorTranslator.FromHtml("#FFB899");

    public static Color Of(string id) => id == "cemre" ? PINK : LIME;
    public static Color DarkOf(string id) => id == "cemre" ? PINK_DARK : LIME_DARK;

    public static Font F(float size, bool bold = false) => new("Segoe UI", size, bold ? FontStyle.Bold : FontStyle.Regular);

    public static Label L(string text, float size = 11, Color? color = null, bool bold = false, int width = 520)
    {
        return new Label
        {
            Text = text, Font = F(size, bold), ForeColor = color ?? TEXT, AutoSize = true,
            MaximumSize = new Size(width, 0), Margin = new Padding(0, 4, 0, 4), BackColor = Color.Transparent
        };
    }

    public static Button B(string text, Color bg, Color fg, EventHandler click, int width = 520, int height = 42)
    {
        var b = new Button
        {
            Text = text, Font = F(10.5f, true), BackColor = bg, ForeColor = fg, FlatStyle = FlatStyle.Flat,
            Width = width, Height = height, Margin = new Padding(0, 5, 0, 5), Cursor = Cursors.Hand
        };
        b.FlatAppearance.BorderSize = bg == BG || bg == CARD ? 1 : 0;
        b.FlatAppearance.BorderColor = LINE;
        b.Click += click;
        return b;
    }

    public static FlowLayoutPanel Card(Color bg, int width = 520)
    {
        return new FlowLayoutPanel
        {
            FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoSize = true, BackColor = bg,
            Padding = new Padding(14, 10, 14, 10), Margin = new Padding(0, 6, 0, 6),
            MinimumSize = new Size(width, 0), MaximumSize = new Size(width, 0)
        };
    }

    public static Icon MakeIcon()
    {
        var bmp = new Bitmap(32, 32);
        using (var g = Graphics.FromImage(bmp))
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            g.Clear(Color.Transparent);
            using var bg = new SolidBrush(BG);
            g.FillEllipse(bg, 0, 0, 31, 31);
            using var pen = new Pen(LIME, 4);
            g.DrawEllipse(pen, 5, 5, 21, 21);
            using var dot = new SolidBrush(PINK);
            g.FillEllipse(dot, 12, 12, 8, 8);
        }
        return Icon.FromHandle(bmp.GetHicon());
    }
}

static class Win
{
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint pid);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr hWnd, int cmd);

    public static (IntPtr hwnd, int pid, string exe) Foreground()
    {
        var h = GetForegroundWindow();
        if (h == IntPtr.Zero) return (h, 0, "");
        GetWindowThreadProcessId(h, out uint pid);
        try
        {
            using var p = Process.GetProcessById((int)pid);
            return (h, (int)pid, p.ProcessName.ToLowerInvariant());
        }
        catch { return (h, (int)pid, ""); }
    }

    public static void Kill(string exe)
    {
        foreach (var p in Process.GetProcessesByName(exe))
        {
            try { p.Kill(true); } catch { }
            p.Dispose();
        }
    }
}

static class Ask
{
    public static string Text(IWin32Window owner, string title, bool password = false)
    {
        var f = new Form
        {
            Text = title, Width = 380, Height = 190, BackColor = C.BG, ForeColor = C.TEXT,
            FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterScreen,
            MaximizeBox = false, MinimizeBox = false, TopMost = true
        };
        var box = new TextBox { UseSystemPasswordChar = password, Left = 20, Top = 20, Width = 320, Font = C.F(12) };
        var ok = new Button { Text = "Tamam", Left = 20, Top = 70, Width = 320, Height = 40, DialogResult = DialogResult.OK, BackColor = C.LILAC, ForeColor = C.BG, FlatStyle = FlatStyle.Flat, Font = C.F(11, true) };
        f.Controls.Add(box);
        f.Controls.Add(ok);
        f.AcceptButton = ok;
        return f.ShowDialog(owner) == DialogResult.OK ? box.Text : null;
    }

    public static bool Pin(IWin32Window owner)
    {
        var t = Text(owner, "Veli şifresi", true);
        return t != null && Store.ParentPin.Length > 0 && t == Store.ParentPin;
    }
}

/// <summary>Ana pencere: Bugün, Birlikte, Sohbet, Sorular, Program. Arka planda eşitleme, bildirim ve bekçi.</summary>
public class MainForm : Form
{
    readonly FlowLayoutPanel body = new()
    {
        Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoScroll = true,
        Padding = new Padding(22, 16, 10, 16), BackColor = C.BG
    };
    readonly FlowLayoutPanel nav = new() { Dock = DockStyle.Top, Height = 52, BackColor = C.BG, Padding = new Padding(10, 8, 0, 0) };
    readonly Panel chatBar = new() { Dock = DockStyle.Bottom, Height = 0, BackColor = C.BG };
    readonly TextBox chatInput = new() { Font = C.F(11), Left = 16, Top = 10, Width = 470 };
    readonly NotifyIcon tray = new();
    readonly System.Windows.Forms.Timer tick = new() { Interval = 1000 };
    int syncCounter;
    string tab = "home";
    FocusForm focus;
    bool allowClose;
    long awaySince;
    long lastEscape;
    // Oyun süresi (Abdullah)
    string funExe = "";
    int funSec;
    long graceUntil;
    bool graceUsed;
    bool graceWarned;

    public MainForm()
    {
        Text = "Odak · Birlikte";
        Width = 640;
        Height = 860;
        BackColor = C.BG;
        ForeColor = C.TEXT;
        StartPosition = FormStartPosition.CenterScreen;
        Icon = C.MakeIcon();
        Controls.Add(body);
        Controls.Add(chatBar);
        Controls.Add(nav);

        chatBar.Controls.Add(chatInput);
        var send = new Button { Text = "Gönder", Left = 494, Top = 8, Width = 100, Height = 32, BackColor = C.LIME, ForeColor = C.BG, FlatStyle = FlatStyle.Flat, Font = C.F(10, true) };
        send.Click += (_, _) => SendChat();
        chatBar.Controls.Add(send);
        chatInput.KeyDown += (_, e) => { if (e.KeyCode == Keys.Enter) { e.SuppressKeyPress = true; SendChat(); } };

        tray.Icon = Icon;
        tray.Text = "Odak";
        tray.Visible = true;
        var menu = new ContextMenuStrip();
        menu.Items.Add("Odak'ı aç", null, (_, _) => ShowMain());
        menu.Items.Add("Çıkış", null, (_, _) =>
        {
            if (Store.LockEnabled && !Ask.Pin(this)) return;
            allowClose = true;
            Close();
        });
        tray.ContextMenuStrip = menu;
        tray.DoubleClick += (_, _) => ShowMain();
        tray.BalloonTipClicked += (_, _) => ShowMain();

        tick.Tick += async (_, _) => await Tick();
        tick.Start();

        Load += async (_, _) =>
        {
            if (!Store.Ready) new SetupForm().ShowDialog(this);
            await Store.SyncAsync();
            Store.NotifiedMsgId = Math.Max(Store.NotifiedMsgId, Store.LastMsgId);
            Render();
        };
    }

    public void ShowMain()
    {
        Show();
        WindowState = FormWindowState.Normal;
        Activate();
        Render();
    }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        if (!allowClose && e.CloseReason == CloseReason.UserClosing)
        {
            e.Cancel = true;
            Hide();
            return;
        }
        tray.Visible = false;
        base.OnFormClosing(e);
    }

    // ---------- Sekmeler ----------

    void Nav()
    {
        nav.Controls.Clear();
        var unread = Store.Messages().Count(m => ((long?)m["id"] ?? 0) > readId && (string)m["from"] == Store.Partner && (string)m["kind"] == "text");
        var pq = Store.Questions().Count(q => (string)q["from"] == Store.Partner && ((string)q["answer"] ?? "").Length == 0);
        foreach (var (k, label) in new[] { ("home", "Bugün"), ("together", "Birlikte"), ("chat", unread > 0 ? $"Sohbet ({unread})" : "Sohbet"), ("questions", pq > 0 ? $"Sorular ({pq})" : "Sorular"), ("program", "Program"), ("settings", "Ayarlar") })
        {
            var b = new Button
            {
                Text = label, Width = 98, Height = 34, FlatStyle = FlatStyle.Flat, Font = C.F(9.5f, k == tab),
                BackColor = k == tab ? C.CARD : C.BG, ForeColor = k == tab ? C.LIME : C.MUTED, Cursor = Cursors.Hand
            };
            b.FlatAppearance.BorderSize = 0;
            b.Click += (_, _) => { tab = k; Render(); };
            nav.Controls.Add(b);
        }
    }

    long readId;

    public void Render()
    {
        if (tab == "settings") { tab = "home"; new SetupForm().ShowDialog(this); }
        if (tab == "chat") readId = Store.LastMsgId;
        Nav();
        chatBar.Height = tab == "chat" ? 50 : 0;
        body.SuspendLayout();
        body.Controls.Clear();
        switch (tab)
        {
            case "together": Together(); break;
            case "chat": Chat(); break;
            case "questions": Questions(); break;
            case "program": Program(); break;
            default: Home(); break;
        }
        body.ResumeLayout();
        if (tab == "chat" && body.Controls.Count > 0)
        {
            body.ScrollControlIntoView(body.Controls[body.Controls.Count - 1]);
            chatInput.Focus();
        }
    }

    Label Link(string text, Color color, Action click)
    {
        var l = C.L(text, 10.5f, color, true);
        l.Cursor = Cursors.Hand;
        l.Click += (_, _) => click();
        return l;
    }

    void Home()
    {
        var today = DateTime.Today;
        var dow = Plan.Dow(today);
        var day = DayData.Load(today);
        if (!Plan.NeedsEntry(dow) && !day.E)
        {
            day.E = true;
            day.Save(today);
            Plan.Build(today);
            day = DayData.Load(today);
        }

        body.Controls.Add(C.L(DateTime.Now.ToString("dddd, d MMMM", Store.TR), 10, C.MUTED));
        body.Controls.Add(C.L($"Selam {Store.MyName}", 20, C.TEXT, true));
        var st = Store.Streak();
        if (st > 0) body.Controls.Add(C.L($"{st} gün birlikte çalıştınız", 11, C.Of(Store.Partner), true));

        var pc = C.Card(C.DarkOf(Store.Partner));
        var pf = Store.PartnerFocus();
        var p = Store.PartnerName;
        pc.Controls.Add(C.L(pf.on ? $"{p} şu an odakta: {pf.subj} · {(pf.end - Store.Now()) / 60000 + 1} dk kaldı" : Store.PartnerOnline() ? $"{p} çevrimiçi" : $"{p} şu an çevrimdışı", 11, C.Of(Store.Partner), true));
        body.Controls.Add(pc);

        if (Store.Me == "abdullah")
        {
            var bal = C.Card(C.LIME);
            bal.Controls.Add(C.L("Kazanılmış telefon süren (telefonla ortak)", 10, C.BG, true));
            bal.Controls.Add(C.L(Me.BalanceText(), 22, C.BG, true));
            body.Controls.Add(bal);
        }

        foreach (var sp in SharedPlan.Upcoming().Where(x => x.Date == Store.Today))
        {
            var c = C.Card(C.CARD);
            c.Controls.Add(C.L((sp.Status == "onay" ? "Bugün ortak periyot " : "Ortak periyot önerisi ") + sp.Time, 11, C.LILAC, true));
            c.Controls.Add(C.L(sp.What() + $" · {sp.Min} dk", 10.5f));
            body.Controls.Add(c);
        }

        if (Plan.NeedsEntry(dow) && !day.E)
        {
            var c = C.Card(C.CARD);
            c.Controls.Add(C.L("Bugün okulda ne işlendi?", 14, C.TEXT, true));
            c.Controls.Add(C.L($"Konuları ve ödevleri gir, programın hazırlansın. {p} de ne çalıştığını görecek.", 10.5f, C.SOFT));
            c.Controls.Add(C.B("Konuları ve ödevleri gir", C.LIME, C.BG, (_, _) => { new EntryForm().ShowDialog(this); _ = SyncAndRender(); }, 490));
            body.Controls.Add(c);
        }
        else
        {
            var blocks = day.B;
            body.Controls.Add(C.L($"Bugünkü program  ·  {blocks.Count(b => b.D)} / {blocks.Count} tamam", 13, C.TEXT, true));
            if (blocks.Count == 0) body.Controls.Add(C.L("Bugün için blok yok. Periyot ya da ödev ekleyebilirsin.", 10.5f, C.SOFT));
            var times = Plan.Times(today, blocks);
            var next = blocks.FindIndex(b => !b.D);
            for (int i = 0; i < blocks.Count; i++)
            {
                var b = blocks[i];
                var row = C.Card(i == next ? C.LIME_DARK : C.CARD);
                row.Controls.Add(C.L((times[i].Length > 0 ? times[i] + "  " : "") + (b.D ? "Tamam · " : "") + Plan.Title(b, day), 11, b.D ? C.MUTED : C.TEXT, true, 490));
                row.Controls.Add(C.L(Plan.Subtitle(b, day), 9.5f, C.MUTED, false, 490));
                body.Controls.Add(row);
            }
            if (Plan.IsIlerletDay(dow))
                body.Controls.Add(C.L(Me.Str("ilr_" + Store.Today) == "true" ? "19:00 ilerlet.com dersi · katıldın" : "19:00 ilerlet.com dersi (19:00–21:20)", 10.5f, C.LILAC, true));
            if (next >= 0)
            {
                var idx = next;
                body.Controls.Add(C.B($"{Plan.Short(blocks[next].S)} odağını başlat", C.TEXT, C.BG, (_, _) => StartBlock(idx)));
                body.Controls.Add(C.B($"{p} ile birlikte başlat", C.LIME, C.BG, (_, _) => { tab = "together"; Render(); }));
            }
            else if (blocks.Count > 0) body.Controls.Add(C.L("Bugünün tüm blokları bitti.", 12, C.LIME, true));
            var t = DateTime.Now.TimeOfDay;
            if (Plan.IsIlerletDay(dow) && Me.Str("ilr_" + Store.Today) != "true" && t > new TimeSpan(18, 30, 0) && t < new TimeSpan(21, 20, 0))
                body.Controls.Add(C.B("ilerlet.com dersini başlat", C.LILAC, C.BG, (_, _) => StartIlerlet()));
        }

        var robot = C.Card(C.CARD);
        robot.Controls.Add(C.L("Program robotu", 12, C.LILAC, true));
        robot.Controls.Add(C.L("Sınavın mı var? Birlikte plan yapalım.", 10, C.SOFT));
        robot.Controls.Add(C.B("Robotu aç", C.LILAC, C.BG, (_, _) => { new RobotForm().ShowDialog(this); _ = SyncAndRender(); }, 490, 36));
        body.Controls.Add(robot);
        body.Controls.Add(Link("Ödev ekle veya konuları düzenle", C.LIME, () => { new EntryForm().ShowDialog(this); _ = SyncAndRender(); }));
        body.Controls.Add(Link("Programımı düzenle", C.MUTED, () => { new PlanEditForm().ShowDialog(this); _ = SyncAndRender(); }));
        var foot = Store.LastSync == DateTime.MinValue ? "Henüz eşitlenmedi" : "Son eşitleme: " + Store.LastSync.ToString("HH:mm:ss");
        if (Store.LastError.Length > 0) foot += " · " + Store.LastError;
        body.Controls.Add(C.L(foot, 9, C.MUTED));
    }

    void Together()
    {
        body.Controls.Add(C.L("Birlikte", 20, C.TEXT, true));
        var room = Store.Room();
        var now = Store.Now();
        var card = C.Card(C.CARD);
        card.Controls.Add(C.L("Odak odası", 10, C.MUTED));
        if (room != null && room.Value.end > now)
        {
            var r = room.Value;
            card.Controls.Add(C.L("Birlikte odaktasınız", 14, C.TEXT, true));
            card.Controls.Add(C.L($"{(r.end - now) / 60000 + 1} dk kaldı · {Store.NameOf(r.by)} başlattı", 10.5f, C.SOFT));
            if (r.subj.Length > 0) card.Controls.Add(C.L("Ortak konu: " + Store.Short(r.subj) + (r.topic.Length > 0 ? " · " + r.topic : ""), 10.5f, C.LILAC, true));
            if (!Store.FocusRunning()) card.Controls.Add(C.B("Odağa katıl", C.LIME, C.BG, (_, _) => JoinRoom(true), 490));
        }
        else
        {
            card.Controls.Add(C.L("İkiniz aynı anda başlayın. Sayaç iki cihazda aynı çalışır, herkes kendi sıradaki bloğunu çalışır.", 10.5f, C.SOFT));
            card.Controls.Add(C.B("25 dk başlat", C.LIME, C.BG, (_, _) => StartRoom(25, null), 490));
            card.Controls.Add(C.B("50 dk başlat", C.TEXT, C.BG, (_, _) => StartRoom(50, null), 490));
        }
        body.Controls.Add(card);

        var pc = C.Card(C.CARD);
        pc.Controls.Add(C.L("Ortak periyotlar", 12, C.TEXT, true));
        var plans = SharedPlan.Upcoming();
        if (plans.Count == 0) pc.Controls.Add(C.L($"Bir saat öner, {Store.PartnerName} onaylarsa o saatte aynı ders ve konuya birlikte çalışırsınız.", 10, C.SOFT));
        foreach (var sp in plans)
        {
            var status = sp.Status == "onay" ? "onaylandı" : sp.By == Store.Me ? $"{Store.PartnerName} onayı bekleniyor" : "onayın bekleniyor";
            pc.Controls.Add(C.L($"{sp.Label()} · {sp.What()}  ({status})", 10.5f, sp.Status == "onay" ? C.LILAC : C.SOFT, true, 490));
            var plan = sp;
            if (sp.Status == "bekliyor" && sp.By == Store.Partner)
            {
                pc.Controls.Add(C.B("Onayla", C.LILAC, C.BG, (_, _) =>
                {
                    plan.Status = "onay";
                    plan.Save();
                    Store.Message($"ortak periyodu onayladı: {plan.Label()}, {plan.What()}", "plan");
                    _ = SyncAndRender();
                }, 490, 36));
                pc.Controls.Add(C.B("Reddet", C.CARD, C.TEXT, (_, _) =>
                {
                    plan.Status = "red";
                    plan.Save();
                    Store.Message($"ortak periyodu reddetti: {plan.Label()}", "plan");
                    _ = SyncAndRender();
                }, 490, 36));
            }
            else if (sp.Status == "onay" && now >= sp.StartMs() - 10 * 60_000L && (room == null || room.Value.end <= now))
                pc.Controls.Add(C.B("Ortak periyodu başlat", C.LILAC, C.BG, (_, _) => StartRoom(plan.Min, plan), 490, 36));
        }
        pc.Controls.Add(C.B("Ortak periyot öner", C.LILAC, C.BG, (_, _) => { new ProposeForm().ShowDialog(this); _ = SyncAndRender(); }, 490));
        body.Controls.Add(pc);

        var goal = Store.Long("goal_week");
        if (goal <= 0) goal = 600;
        var monday = DateTime.Today.AddDays(-(((int)DateTime.Today.DayOfWeek + 6) % 7));
        long me = 0, part = 0;
        for (var d = monday; d <= DateTime.Today; d = d.AddDays(1)) { me += Store.MinutesOn(Store.Me, d); part += Store.MinutesOn(Store.Partner, d); }
        var g = C.Card(C.CARD);
        g.Controls.Add(C.L($"Haftalık ortak hedef: {(me + part) / 60} / {goal / 60} saat", 12, C.TEXT, true));
        g.Controls.Add(new ProgressBar { Width = 490, Height = 10, Maximum = (int)goal, Value = (int)Math.Min(goal, me + part) });
        g.Controls.Add(C.L($"{Store.MyName}: {me / 60} sa {me % 60} dk  ·  {Store.PartnerName}: {part / 60} sa {part % 60} dk", 10, C.SOFT));
        var goals = new FlowLayoutPanel { AutoSize = true, BackColor = C.CARD };
        foreach (var hrs in new[] { 5, 10, 15, 20 })
        {
            var h = hrs;
            goals.Controls.Add(C.B($"{h} saat", goal == h * 60 ? C.LIME : C.CARD, goal == h * 60 ? C.BG : C.TEXT, (_, _) =>
            {
                Store.Set("goal_week", (h * 60).ToString());
                Store.Message($"haftalık ortak hedefi {h} saat yaptı", "system");
                _ = SyncAndRender();
            }, 112, 32));
        }
        g.Controls.Add(goals);
        g.Controls.Add(C.L($"Birlikte seri: {Store.Streak()} gün", 11, C.Of(Store.Partner), true));
        body.Controls.Add(g);

        var pt = Store.Obj($"u_{Store.Partner}_today");
        var pd = C.Card(C.CARD);
        pd.Controls.Add(C.L($"{Store.PartnerName} bugün", 12, C.TEXT, true));
        if (pt == null || (string)pt["date"] != Store.Today) pd.Controls.Add(C.L("Henüz bir şey paylaşılmadı.", 10, C.MUTED));
        else
        {
            foreach (var kv in pt["topics"]?.AsObject() ?? new JsonObject()) pd.Controls.Add(C.L($"· {kv.Key}: {(string)kv.Value}", 10, C.SOFT));
            foreach (var b in pt["blocks"]?.AsArray() ?? new JsonArray())
                pd.Controls.Add(C.L(((bool?)b!["d"] ?? false ? "Tamam · " : "· ") + (string)b["t"], 10, ((bool?)b["d"] ?? false) ? C.LIME : C.SOFT));
            foreach (var h in pt["hw"]?.AsArray() ?? new JsonArray())
            {
                var o = h!.AsObject();
                pd.Controls.Add(C.L($"Ödev · {Store.Short((string)o["s"] ?? "")}: {(string)o["d"]} · teslim {(string)o["due"]}", 10, C.SOFT));
                pd.Controls.Add(C.B("Bana da ekle", C.CARD, C.LIME, (_, _) =>
                {
                    var list = Me.Homeworks();
                    list.Add(new Hw { Id = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds().ToString("x"), S = (string)o["s"] ?? "", D = (string)o["d"] ?? "", Due = (string)o["due"] ?? Store.Today, B = Math.Max(1, (int?)o["b"] ?? 2) });
                    Me.SaveHomeworks(list);
                    var dd = DayData.Load(DateTime.Today);
                    if (dd.E || !Plan.NeedsEntry(Plan.Dow(DateTime.Today))) Plan.Build(DateTime.Today);
                    MessageBox.Show(this, "Ödev programına eklendi.", "Odak");
                }, 160, 30));
            }
        }
        body.Controls.Add(pd);
    }

    void Chat()
    {
        body.Controls.Add(C.L(Store.PartnerName + (Store.PartnerOnline() ? "  ·  çevrimiçi" : ""), 18, C.TEXT, true));
        body.Controls.Add(C.B("Beşlik çak", C.DarkOf(Store.Me), C.Of(Store.Me), (_, _) => { Store.Message("beşlik çaktı", "nudge"); _ = SyncAndRender(); }, 160, 34));
        AddMessages(body, 120, 560);
    }

    public static void AddMessages(FlowLayoutPanel host, int limit, int width)
    {
        var list = Store.Messages();
        foreach (var m in list.Skip(Math.Max(0, list.Count - limit)))
        {
            var from = (string)m["from"] ?? "";
            var kind = (string)m["kind"] ?? "text";
            var ts = DateTimeOffset.FromUnixTimeMilliseconds((long?)m["ts"] ?? 0).LocalDateTime.ToString("HH:mm");
            if (kind != "text" && kind != "pending")
            {
                var col = kind switch { "escape" => C.ORANGE, "propose" or "plan" => C.LILAC, "system" => C.MUTED, _ => C.Of(from) };
                host.Controls.Add(C.L($"{Store.NameOf(from)} {(string)m["text"]} · {ts}", 9.5f, col, kind != "system", width));
                continue;
            }
            var mine = from == Store.Me;
            var lbl = C.L((string)m["text"] + "\n" + (kind == "pending" ? "gönderiliyor" : ts), 10.5f, C.TEXT, false, width - 120);
            lbl.BackColor = C.DarkOf(from);
            lbl.Padding = new Padding(10, 6, 10, 6);
            lbl.Margin = new Padding(mine ? 100 : 0, 4, 0, 4);
            host.Controls.Add(lbl);
        }
    }

    void SendChat()
    {
        var t = chatInput.Text.Trim();
        if (t.Length == 0) return;
        chatInput.Text = "";
        Store.Message(t);
        Render();
        _ = SyncAndRender();
    }

    void Questions()
    {
        body.Controls.Add(C.L("Sorular", 20, C.TEXT, true));
        body.Controls.Add(C.L("Birbirinize kitaptan, testten soru gönderin. Doğru cevap puan kazandırır.", 10, C.MUTED));
        var qs = Store.Questions();
        var myOk = qs.Count(q => (string)q["from"] == Store.Partner && ((string)q["answer"] ?? "") == ((string)q["correct"] ?? "-"));
        var partOk = qs.Count(q => (string)q["from"] == Store.Me && ((string)q["answer"] ?? "") == ((string)q["correct"] ?? "-"));
        body.Controls.Add(C.L($"{Store.MyName}: {myOk} doğru   ·   {Store.PartnerName}: {partOk} doğru", 12, C.TEXT, true));
        body.Controls.Add(C.B("Soru gönder", C.LIME, C.BG, (_, _) => { new AskForm().ShowDialog(this); _ = SyncAndRender(); }));
        var incoming = qs.Where(q => (string)q["from"] == Store.Partner && ((string)q["answer"] ?? "").Length == 0).ToList();
        if (incoming.Count > 0) body.Controls.Add(C.L("Cevap bekleyenler", 13, C.TEXT, true));
        foreach (var q in incoming) body.Controls.Add(QuestionCard(q, true));
        var history = qs.Where(q => ((string)q["answer"] ?? "").Length > 0 || (string)q["from"] == Store.Me).Reverse().Take(20).ToList();
        if (history.Count > 0) body.Controls.Add(C.L("Geçmiş", 13, C.TEXT, true));
        foreach (var q in history) body.Controls.Add(QuestionCard(q, false));
    }

    Control QuestionCard(JsonObject q, bool answerable)
    {
        var card = C.Card(C.CARD);
        var from = (string)q["from"] ?? "";
        card.Controls.Add(C.L($"{Store.Short((string)q["subj"] ?? "")} · {(from == Store.Me ? "senin sorun" : Store.NameOf(from))}", 11, C.TEXT, true));
        var text = (string)q["text"] ?? "";
        if (text.Length > 0) card.Controls.Add(C.L(text, 10.5f, C.SOFT, false, 490));
        var id = (long?)q["id"] ?? 0;
        if ((bool?)q["img"] ?? false)
            card.Controls.Add(C.B("Soru resmini göster", C.CARD, C.LIME, async (_, _) =>
            {
                var r = await Store.CallAsync(new JsonObject { ["act"] = "img", ["id"] = id });
                var b64 = (string)r["img"] ?? "";
                try
                {
                    using var ms = new MemoryStream(Convert.FromBase64String(b64));
                    var img = Image.FromStream(ms);
                    var f = new Form { Text = "Soru", Width = Math.Min(1000, img.Width + 40), Height = Math.Min(900, img.Height + 60), StartPosition = FormStartPosition.CenterParent };
                    f.Controls.Add(new PictureBox { Dock = DockStyle.Fill, Image = img, SizeMode = PictureBoxSizeMode.Zoom });
                    f.ShowDialog(this);
                }
                catch { MessageBox.Show(this, "Resim yüklenemedi.", "Odak"); }
            }, 200, 32));
        var ans = (string)q["answer"] ?? "";
        var correct = (string)q["correct"] ?? "";
        if (answerable)
        {
            var row = new FlowLayoutPanel { AutoSize = true, BackColor = C.CARD };
            foreach (var l in new[] { "A", "B", "C", "D", "E" })
            {
                var letter = l;
                row.Controls.Add(C.B(letter, C.BG, C.TEXT, (_, _) =>
                {
                    Store.Op(new JsonObject { ["t"] = "q_ans", ["id"] = id, ["answer"] = letter });
                    Store.MarkAnswered(id, letter);
                    MessageBox.Show(this, letter == correct ? $"Doğru! Cevap {letter}." : $"Yanlış. Doğru cevap {correct}. Anlamadıysan {Store.PartnerName}'e sor.", "Odak");
                    _ = SyncAndRender();
                }, 80, 36));
            }
            card.Controls.Add(row);
        }
        else if (ans.Length > 0)
            card.Controls.Add(C.L(ans == correct ? $"Cevap {ans} · doğru" : $"Cevap {ans} · yanlış, doğrusu {correct}", 10.5f, ans == correct ? C.LIME : C.ORANGE, true));
        else card.Controls.Add(C.L($"Cevap bekleniyor · doğru şık {correct}", 10, C.MUTED));
        return card;
    }

    void Program()
    {
        body.Controls.Add(C.L("Haftalık program", 20, C.TEXT, true));
        var monday = DateTime.Today.AddDays(-(((int)DateTime.Today.DayOfWeek + 6) % 7));
        for (int i = 0; i < 7; i++)
        {
            var d = monday.AddDays(i);
            var dow = Plan.Dow(d);
            var card = C.Card(dow == 6 ? C.LIME_DARK : C.CARD);
            card.Controls.Add(C.L(Plan.DayName(d) + (d == DateTime.Today ? " · bugün" : "") + (dow == 6 ? " · eksik kapatma" : "") + (Plan.IsIlerletDay(dow) ? "  ·  ilerlet 19:00" : ""), 11, dow == 6 ? C.LIME : C.TEXT, true));
            var built = DayData.Load(d);
            var items = built.Exists && built.B.Count > 0 ? built.B.Select(b => Plan.Title(b, built) + (b.D ? " (tamam)" : "")).ToList()
                : dow == 6 ? new List<string> { "Haftadan kalan bloklar", "Zorlandım denen konular" }
                : Plan.Template(dow).Select(b => Plan.Short(b.S) + " · " + (b.K == "mini" ? $"{b.M} dk" : Plan.KindName(b.K))).ToList();
            if (items.Count == 0) card.Controls.Add(C.L("· Ödev ve periyotlar", 10, C.MUTED));
            foreach (var s in items) card.Controls.Add(C.L("· " + s, 10, C.SOFT, false, 490));
            body.Controls.Add(card);
        }
        var hws = Me.Homeworks();
        if (hws.Count > 0) body.Controls.Add(C.L("Bekleyen ödevler", 13, C.TEXT, true));
        foreach (var h in hws) body.Controls.Add(C.L($"· {Plan.Short(h.S)}: {(h.D.Length > 0 ? h.D : "ödev")} · teslim {Plan.DayName(Plan.Parse(h.Due))} · {h.B} blok", 10, C.SOFT));
        body.Controls.Add(C.L($"Cumartesiye bekleyen: {Me.Blocks("carry").Count} eksik blok, {Me.Blocks("hard").Count} zorlanılan konu", 10, C.MUTED));
    }

    async Task SyncAndRender()
    {
        await Store.SyncAsync();
        AfterSync();
    }

    // ---------- Odak ----------

    void BeginFocus(long end, string subj, string topic, bool together, string kind, int idx)
    {
        Store.FocusStart = Store.Now();
        Store.FocusEnd = end;
        Store.FocusSubj = subj;
        Store.FocusTopic = topic;
        Store.FocusTogether = together;
        Store.FocusKind = kind;
        Store.FocusIdx = idx;
        Store.FocusDate = Store.Today;
        Store.InFocus = true;
        _ = SyncAndRender();
        OpenFocus();
    }

    void StartBlock(int idx)
    {
        var day = DayData.Load(DateTime.Today);
        if (idx < 0 || idx >= day.B.Count) return;
        var b = day.B[idx];
        var title = Plan.Title(b, day);
        Store.Message($"bilgisayarda çalışmaya başladı: {Plan.Short(b.S)} ({b.M} dk)", "start");
        BeginFocus(Store.Now() + b.M * 60_000L, Plan.Short(b.S), title.Contains(" · ") ? title[(title.IndexOf(" · ") + 3)..] : "", false, "blok", idx);
    }

    void StartIlerlet()
    {
        var mins = Math.Clamp((long)(DateTime.Today.AddHours(21).AddMinutes(20) - DateTime.Now).TotalMinutes, 30, 140);
        Store.Message("ilerlet.com dersine başladı", "start");
        BeginFocus(Store.Now() + mins * 60_000L, "ilerlet.com dersi", "", false, "ilerlet", -1);
    }

    void StartRoom(int min, SharedPlan plan)
    {
        var now = Store.Now();
        var o = new JsonObject { ["start"] = now, ["end"] = now + min * 60_000L, ["by"] = Store.Me, ["min"] = min };
        if (plan != null) { o["subj"] = plan.Subj; o["topic"] = plan.Topic; o["plan"] = plan.Id; }
        Store.SetRoom(o);
        Store.Message(plan != null ? $"ortak periyodu başlattı: {plan.What()}, katıl" : $"ortak odak başlattı ({min} dk), seni bekliyor", "start");
        JoinRoom(false);
    }

    void JoinRoom(bool announce)
    {
        var r = Store.Room();
        if (r == null) return;
        var room = r.Value;
        if (announce) Store.Message("bilgisayardan ortak odağa katıldı", "start");
        var today = DateTime.Today;
        var day = DayData.Load(today);
        var idx = day.B.FindIndex(b => !b.D);
        if (room.subj.Length > 0)
        {
            var tag = "veli-ortak-" + (room.plan.Length > 0 ? room.plan : room.start.ToString());
            idx = day.B.FindIndex(b => b.H == tag);
            if (idx < 0)
            {
                var at = day.B.FindIndex(b => !b.D);
                if (at < 0) at = day.B.Count;
                day.B.Insert(at, new Blk(room.subj, "ortak", room.min, tag, room.topic));
                day.Save(today);
                idx = at;
            }
        }
        var subj = idx >= 0 && idx < day.B.Count ? Plan.Short(day.B[idx].S) : "Serbest çalışma";
        if (room.subj.Length > 0) subj = Store.Short(room.subj);
        BeginFocus(room.end, subj, room.topic, true, "oda", idx);
    }

    void OpenFocus()
    {
        if (focus == null || focus.IsDisposed)
        {
            focus = new FocusForm(this);
            focus.Show();
        }
        focus.Front();
    }

    /// <summary>Odak bitti (done) ya da yarıda bırakıldı. Telefondaki complete() ile aynı.</summary>
    public void EndFocus(bool done, bool hard)
    {
        var mins = Math.Max(1, (Math.Min(Store.Now(), Store.FocusEnd) - Store.FocusStart) / 60_000L);
        if (done)
        {
            var label = Store.FocusSubj;
            if (Store.FocusKind == "ilerlet") Me.Set("ilr_" + Store.FocusDate, "b", "true");
            else if (Store.FocusIdx >= 0)
            {
                var date = Plan.Parse(Store.FocusDate);
                var day = DayData.Load(date);
                if (Store.FocusIdx < day.B.Count && !day.B[Store.FocusIdx].D)
                {
                    var b = day.B[Store.FocusIdx];
                    b.D = true;
                    label = Plan.Short(b.S);
                    if (b.K == "odev")
                    {
                        var list = Me.Homeworks();
                        foreach (var h in list) if (h.Id == b.H) h.B -= 1;
                        Me.SaveHomeworks(list.Where(h => h.B > 0));
                    }
                    if (hard)
                    {
                        var hl = Me.Blocks("hard");
                        var topic = Plan.TopicText(day.Topic(b.S));
                        if (topic.Length == 0) topic = Me.Str("last_" + b.S);
                        hl.Add(new Blk(b.S, "zor", 25, "", topic.Length > 0 ? topic : "Zorlandığın konu"));
                        Me.SaveBlocks("hard", hl);
                    }
                    day.Save(date);
                }
            }
            if (Store.Me == "abdullah")
            {
                var r = Me.RewardMin(mins);
                Me.Balance = Me.Balance + r * 60;
                Me.Log($"{label} bitti, +{r} dk telefon süresi");
                tray.ShowBalloonTip(4000, "Tebrikler", $"+{r} dk telefon süresi kazandın.", ToolTipIcon.Info);
            }
            Store.Add($"u_{Store.Me}_min_{Store.FocusDate}", mins);
            Store.Message($"bitirdi: {label} ({mins} dk)" + (hard ? " · zorlandı" : ""), "system");
        }
        else
        {
            var left = Math.Max(0, (Store.FocusEnd - Store.Now()) / 60_000L);
            Store.Message($"odağı yarıda bıraktı ({left} dk kala)", "escape");
        }
        Store.InFocus = false;
        Store.FocusEnd = 0;
        focus = null;
        _ = SyncAndRender();
        ShowMain();
    }

    // ---------- Arka plan ----------

    static readonly HashSet<string> Allowed = new()
    {
        "calculatorapp", "calc", "lockapp", "logonui", "consent", "credentialuibroker",
        "winword", "excel", "powerpnt", "acrord32", "acrobat", "notepad"
    };
    static readonly HashSet<string> Browsers = new() { "chrome", "msedge", "firefox", "opera", "brave" };

    async Task Tick()
    {
        syncCounter++;
        var fast = (Visible && (tab == "chat" || tab == "together")) || Store.InFocus;
        if (syncCounter >= (fast ? 4 : 20))
        {
            syncCounter = 0;
            if (await Store.SyncAsync()) AfterSync();
        }
        Guard();
    }

    void AfterSync()
    {
        foreach (var m in Store.Messages())
        {
            var id = (long?)m["id"] ?? 0;
            if (id <= Store.NotifiedMsgId || id == long.MaxValue) continue;
            Store.NotifiedMsgId = id;
            if ((string)m["from"] != Store.Partner) continue;
            var p = Store.PartnerName;
            var text = (string)m["text"] ?? "";
            switch ((string)m["kind"])
            {
                case "text": if (!(Visible && tab == "chat")) tray.ShowBalloonTip(6000, p, text, ToolTipIcon.None); break;
                case "start": tray.ShowBalloonTip(8000, $"{p} çalışmaya başladı", $"{p} {text}. Sen de çalış!", ToolTipIcon.Info); break;
                case "escape": tray.ShowBalloonTip(8000, $"{p} odaktan kaçtı", $"{p} {text}.", ToolTipIcon.Warning); break;
                case "propose": tray.ShowBalloonTip(8000, $"{p} ortak periyot önerdi", text, ToolTipIcon.Info); break;
                case "plan": tray.ShowBalloonTip(6000, "Ortak periyot", $"{p} {text}", ToolTipIcon.Info); break;
                case "nudge": tray.ShowBalloonTip(5000, $"{p} sana beşlik çaktı", "Hadi, birlikte devam!", ToolTipIcon.Info); break;
            }
        }
        Store.Save();
        if (Visible && (tab != "chat" || !chatInput.Focused || chatInput.Text.Length == 0)) Render();
        focus?.RefreshChat();
    }

    void Guard()
    {
        if (Store.InFocus && !Store.FocusRunning())
        {
            focus?.ShowDone();
            return;
        }
        var (hwnd, pid, exe) = Win.Foreground();
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var ours = pid == Environment.ProcessId || exe.Length == 0;

        if (!Store.FocusRunning())
        {
            awaySince = 0;
            Games(exe, now);
            return;
        }
        FlushFun();
        if (focus == null || focus.IsDisposed) OpenFocus();
        if (ours || Allowed.Contains(exe) || (Store.FocusKind == "ilerlet" && Browsers.Contains(exe))) { awaySince = 0; return; }

        if (Store.LockEnabled)
        {
            if (GameList().Contains(exe)) Win.Kill(exe); else Win.ShowWindow(hwnd, 6);
            focus?.Front();
            if (now - lastEscape > 5 * 60_000L)
            {
                lastEscape = now;
                Me.Balance = Me.Balance - 300;
                Me.Log($"Bilgisayarda odak sırasında {exe} açılmaya çalışıldı");
                Store.Message($"bilgisayarda odak sırasında {exe} açmaya çalıştı", "escape");
                _ = Store.SyncAsync();
            }
            return;
        }

        if (awaySince == 0) awaySince = now;
        if (now - awaySince > 60_000L && now - lastEscape > 5 * 60_000L)
        {
            lastEscape = now;
            Store.Message("bilgisayarda odak sırasında 1 dakikadır başka bir pencerede", "escape");
            _ = Store.SyncAsync();
        }
    }

    HashSet<string> GameList() => Store.Games.Split(new[] { '\n', '\r', ',' }, StringSplitOptions.RemoveEmptyEntries)
        .Select(x => x.Trim().ToLowerInvariant().Replace(".exe", "")).Where(x => x.Length > 0).ToHashSet();

    /// <summary>Abdullah'ın bilgisayarında oyunlar ortak telefon süresinden düşer; süre bitince kapanır (eFootball'a 10 dk ek süre).</summary>
    void Games(string exe, long now)
    {
        if (!Store.LockEnabled || exe.Length == 0 || !GameList().Contains(exe)) { FlushFun(); return; }
        if (funExe != exe) { FlushFun(); funExe = exe; }
        if (Me.Balance > 0) graceUsed = false;
        funSec++;
        if (funSec >= 15) FlushFun();
        if (Me.Balance - funSec > 0) return;
        if (exe.Replace(" ", "").Contains("efootball"))
        {
            if (graceUntil > now)
            {
                if (graceUntil - now < 120_000 && !graceWarned)
                {
                    graceWarned = true;
                    tray.ShowBalloonTip(8000, "Ek süren bitmek üzere", "2 dakika içinde maçı bitir.", ToolTipIcon.Warning);
                }
                return;
            }
            if (!graceUsed)
            {
                graceUsed = true;
                graceWarned = false;
                graceUntil = now + 10 * 60_000L;
                Me.Log("Süre bitti, bilgisayarda eFootball için 10 dk ek süre başladı");
                tray.ShowBalloonTip(10000, "Süren bitti", "eFootball için 10 dakika ek süren var. Eksiye yazılır.", ToolTipIcon.Warning);
                return;
            }
        }
        FlushFun();
        Win.Kill(exe);
        Me.Log($"Süre bitti, bilgisayarda {exe} kapatıldı");
        tray.ShowBalloonTip(8000, "Süren bitti", "Çalışarak yeniden süre kazanabilirsin.", ToolTipIcon.Info);
        _ = Store.SyncAsync();
        ShowMain();
    }

    void FlushFun()
    {
        if (funSec > 0)
        {
            Me.Balance = Me.Balance - funSec;
            funSec = 0;
        }
    }
}

/// <summary>Odak penceresi: sayaç, konu, partner durumu ve çalışırken sohbet.</summary>
public class FocusForm : Form
{
    readonly MainForm owner;
    readonly Label subject = C.L("", 22, C.TEXT, true, 700);
    readonly Label topic = C.L("", 12, C.LILAC, true, 700);
    readonly Label time = C.L("00:00", 60, C.TEXT, true, 700);
    readonly Label partner = C.L("", 11, C.PINK, true, 700);
    readonly FlowLayoutPanel chat = new() { FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoScroll = true, Width = 640, Height = 220, BackColor = C.CARD, Padding = new Padding(10) };
    readonly FlowLayoutPanel buttons = new() { AutoSize = true, FlowDirection = FlowDirection.LeftToRight, BackColor = C.BG };
    readonly TextBox input = new() { Font = C.F(11), Width = 530 };
    readonly System.Windows.Forms.Timer t = new() { Interval = 1000 };
    bool doneShown;

    public FocusForm(MainForm owner)
    {
        this.owner = owner;
        Text = "Odak";
        BackColor = C.BG;
        StartPosition = FormStartPosition.CenterScreen;
        Width = 720;
        Height = 780;
        if (Store.LockEnabled)
        {
            FormBorderStyle = FormBorderStyle.None;
            WindowState = FormWindowState.Maximized;
            TopMost = true;
        }
        partner.ForeColor = C.Of(Store.Partner);
        var col = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoSize = true, BackColor = C.BG, Padding = new Padding(20) };
        col.Controls.Add(C.L(Store.FocusTogether ? $"{Store.PartnerName} ile birlikte" : "Odak", 11, C.Of(Store.Me), true, 700));
        col.Controls.Add(subject);
        col.Controls.Add(topic);
        col.Controls.Add(time);
        col.Controls.Add(partner);
        col.Controls.Add(C.L($"Odaktan çıkarsan ya da yarıda bırakırsan {Store.PartnerName}'e bildirilir.", 9.5f, C.MUTED, false, 700));
        col.Controls.Add(buttons);
        col.Controls.Add(C.L("Sohbet", 10, C.MUTED, true));
        col.Controls.Add(chat);
        var row = new FlowLayoutPanel { AutoSize = true, BackColor = C.BG };
        row.Controls.Add(input);
        row.Controls.Add(C.B("Gönder", C.Of(Store.Me), C.BG, (_, _) => Send(), 100, 30));
        input.KeyDown += (_, e) => { if (e.KeyCode == Keys.Enter) { e.SuppressKeyPress = true; Send(); } };
        col.Controls.Add(row);
        Controls.Add(col);
        void Center() => col.Location = new Point(Math.Max(10, (ClientSize.Width - col.Width) / 2), Math.Max(10, (ClientSize.Height - col.Height) / 2));
        Resize += (_, _) => Center();
        Shown += (_, _) => { Tick(); RefreshChat(); Center(); };
        t.Tick += (_, _) => Tick();
        t.Start();
        RunningButtons();
    }

    void RunningButtons()
    {
        buttons.Controls.Clear();
        buttons.Controls.Add(C.B("Beşlik çak", C.DarkOf(Store.Me), C.Of(Store.Me), (_, _) => { Store.Message("beşlik çaktı", "nudge"); _ = Store.SyncAsync(); RefreshChat(); }, 160, 36));
        buttons.Controls.Add(C.B(Store.LockEnabled ? "Erken çık (veli)" : "Odağı bitir", C.CARD, C.TEXT, (_, _) =>
        {
            if (Store.LockEnabled)
            {
                TopMost = false;
                var ok = Ask.Pin(this);
                TopMost = true;
                if (!ok) return;
            }
            else if (MessageBox.Show(this, $"Bu odak tamamlanmış sayılmaz ve {Store.PartnerName}'e bildirilir.", "Odak bitirilsin mi?", MessageBoxButtons.YesNo) != DialogResult.Yes) return;
            Finish(false, false);
        }, 200, 36));
    }

    void Finish(bool done, bool hard)
    {
        t.Stop();
        Hide();
        owner.EndFocus(done, hard);
        Close();
    }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        if (e.CloseReason == CloseReason.UserClosing && Store.FocusRunning()) { e.Cancel = true; return; }
        t.Stop();
        base.OnFormClosing(e);
    }

    public void Front()
    {
        if (Store.LockEnabled)
        {
            if (WindowState != FormWindowState.Maximized) WindowState = FormWindowState.Maximized;
            TopMost = true;
        }
        Show();
        Activate();
        Win.SetForegroundWindow(Handle);
    }

    void Tick()
    {
        subject.Text = Store.FocusSubj;
        topic.Text = Store.FocusTopic;
        var left = Store.FocusEnd - Store.Now();
        if (left > 0)
        {
            var s = left / 1000;
            time.Text = $"{s / 60:00}:{s % 60:00}";
        }
        var pf = Store.PartnerFocus();
        partner.Text = pf.on ? $"{Store.PartnerName}: {pf.subj} çalışıyor" : Store.PartnerOnline() ? $"{Store.PartnerName} çevrimiçi" : $"{Store.PartnerName} şu an çevrimdışı";
    }

    public void ShowDone()
    {
        if (doneShown) return;
        doneShown = true;
        time.Text = "Bitti";
        time.ForeColor = C.Of(Store.Me);
        buttons.Controls.Clear();
        if (Store.FocusKind == "blok" || Store.FocusKind == "oda")
        {
            buttons.Controls.Add(C.B("Anladım", C.Of(Store.Me), C.BG, (_, _) => Finish(true, false), 200, 40));
            buttons.Controls.Add(C.B("Zorlandım", ColorTranslator.FromHtml("#3A2418"), C.ORANGE, (_, _) => Finish(true, true), 200, 40));
        }
        else buttons.Controls.Add(C.B("Tamam, kaydet", C.Of(Store.Me), C.BG, (_, _) => Finish(true, false), 240, 40));
        TopMost = false;
        Front();
    }

    public void RefreshChat()
    {
        if (IsDisposed) return;
        chat.SuspendLayout();
        chat.Controls.Clear();
        MainForm.AddMessages(chat, 10, 600);
        chat.ResumeLayout();
        if (chat.Controls.Count > 0) chat.ScrollControlIntoView(chat.Controls[chat.Controls.Count - 1]);
    }

    void Send()
    {
        var tx = input.Text.Trim();
        if (tx.Length == 0) return;
        input.Text = "";
        Store.Message(tx);
        RefreshChat();
        _ = Store.SyncAsync();
    }
}

/// <summary>Ortak form iskeleti: koyu, kaydırılabilir dikey düzen.</summary>
public class DarkForm : Form
{
    protected readonly FlowLayoutPanel P = new()
    {
        Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoScroll = true, Padding = new Padding(20)
    };

    public DarkForm(string title, int w = 560, int h = 760)
    {
        Text = title;
        Width = w;
        Height = h;
        BackColor = C.BG;
        ForeColor = C.TEXT;
        StartPosition = FormStartPosition.CenterParent;
        Controls.Add(P);
    }

    protected ComboBox Combo(IEnumerable<string> items, int index = 0, int width = 480)
    {
        var c = new ComboBox { Width = width, DropDownStyle = ComboBoxStyle.DropDownList, Font = C.F(10) };
        c.Items.AddRange(items.Cast<object>().ToArray());
        if (c.Items.Count > 0) c.SelectedIndex = Math.Min(index, c.Items.Count - 1);
        return c;
    }
}

/// <summary>Bugün okulda ne işlendi + ödevler.</summary>
public class EntryForm : DarkForm
{
    readonly Dictionary<string, (ComboBox mode, TextBox text)> rows = new();

    public EntryForm() : base("Konu ve ödev girişi")
    {
        Render();
    }

    void Render()
    {
        P.Controls.Clear();
        rows.Clear();
        var today = DateTime.Today;
        var day = DayData.Load(today);
        var lessons = Plan.School(Plan.Dow(today));
        if (lessons.Count > 0)
        {
            P.Controls.Add(C.L("Bugün okulda ne işlendi?", 15, C.TEXT, true));
            foreach (var s in lessons)
            {
                P.Controls.Add(C.L(s, 11, C.TEXT, true));
                var raw = day.Topic(s);
                var mode = Combo(new[] { "Konu işlendi", "Soru çözüldü", "Ders boş" }, raw == Plan.SORU ? 1 : raw == Plan.BOS ? 2 : 0, 200);
                var text = new TextBox { Width = 480, Font = C.F(10), Text = raw.StartsWith("#") ? "" : raw, PlaceholderText = "İşlenen konu" };
                mode.SelectedIndexChanged += (_, _) => text.Visible = mode.SelectedIndex == 0;
                text.Visible = mode.SelectedIndex == 0;
                P.Controls.Add(mode);
                P.Controls.Add(text);
                rows[s] = (mode, text);
            }
        }

        P.Controls.Add(C.L("Ödevler", 15, C.TEXT, true));
        var hws = Me.Homeworks();
        if (hws.Count == 0) P.Controls.Add(C.L("Kayıtlı ödev yok.", 10, C.MUTED));
        foreach (var h in hws)
        {
            var card = C.Card(C.CARD, 480);
            card.Controls.Add(C.L($"{Plan.Short(h.S)} · teslim {Plan.DayName(Plan.Parse(h.Due))} · {h.B} blok kaldı", 10.5f, C.TEXT, true, 440));
            if (h.D.Length > 0) card.Controls.Add(C.L(h.D, 10, C.SOFT, false, 440));
            var id = h.Id;
            card.Controls.Add(C.B("Sil", C.CARD, C.ORANGE, (_, _) => { SaveTopics(false); Me.SaveHomeworks(Me.Homeworks().Where(x => x.Id != id)); Render(); }, 80, 30));
            P.Controls.Add(card);
        }

        var form = C.Card(C.CARD, 480);
        form.Controls.Add(C.L("Yeni ödev", 11, C.TEXT, true));
        var subj = Combo(Plan.Dersler.Select(Plan.Short), 0, 440);
        var desc = new TextBox { Width = 440, Font = C.F(10), PlaceholderText = "Ödev ne? (ör. kitap s. 48–50)" };
        var days = Enumerable.Range(1, 7).Select(i => today.AddDays(i)).ToList();
        var due = Combo(days.Select((d, i) => i == 0 ? "Yarın (" + Plan.DayName(d) + ")" : Plan.DayName(d)), 0, 440);
        var mins = Combo(new[] { "25 dk", "50 dk", "75 dk", "100 dk" }, 1, 200);
        form.Controls.Add(subj);
        form.Controls.Add(desc);
        form.Controls.Add(C.L("Teslim günü", 9.5f, C.MUTED));
        form.Controls.Add(due);
        form.Controls.Add(C.L("Sence ne kadar sürer?", 9.5f, C.MUTED));
        form.Controls.Add(mins);
        form.Controls.Add(C.B("Ödevi ekle", C.CARD, C.TEXT, (_, _) =>
        {
            SaveTopics(false);
            var m = (mins.SelectedIndex + 1) * 25;
            var list = Me.Homeworks();
            list.Add(new Hw { Id = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds().ToString("x"), S = Plan.Dersler[subj.SelectedIndex], D = desc.Text.Trim(), Due = Plan.Key(days[due.SelectedIndex]), B = (m + 24) / 25 });
            Me.SaveHomeworks(list);
            var d2 = DayData.Load(DateTime.Today);
            if (d2.E || !Plan.NeedsEntry(Plan.Dow(DateTime.Today))) Plan.Build(DateTime.Today);
            Render();
        }, 440, 36));
        P.Controls.Add(form);

        P.Controls.Add(C.B("Kaydet", C.LIME, C.BG, (_, _) => { SaveTopics(true); Close(); }, 480));
    }

    void SaveTopics(bool finalize)
    {
        var today = DateTime.Today;
        var day = DayData.Load(today);
        foreach (var (s, r) in rows)
        {
            if (r.mode.SelectedIndex == 0)
            {
                var t = r.text.Text.Trim();
                day.T[s] = t;
                if (t.Length > 0) Me.Set("last_" + s, "s", t);
            }
            else day.T[s] = r.mode.SelectedIndex == 1 ? Plan.SORU : Plan.BOS;
        }
        if (finalize) day.E = true;
        day.Save(today);
        if (day.E || !Plan.NeedsEntry(Plan.Dow(today))) Plan.Build(today);
    }
}

/// <summary>Programımı düzenle: ders değiştir, sil, periyot ekle.</summary>
public class PlanEditForm : DarkForm
{
    public PlanEditForm() : base("Programımı düzenle") { Render(); }

    void Render()
    {
        P.Controls.Clear();
        var today = DateTime.Today;
        var day = DayData.Load(today);
        if (!day.Exists)
        {
            if (Plan.NeedsEntry(Plan.Dow(today))) day.Save(today); else Plan.Build(today);
            day = DayData.Load(today);
        }
        P.Controls.Add(C.L("Programımı düzenle", 15, C.TEXT, true));
        for (int i = 0; i < day.B.Count; i++)
        {
            var b = day.B[i];
            var idx = i;
            var card = C.Card(C.CARD, 480);
            card.Controls.Add(C.L(Plan.Title(b, day) + $" · {b.M} dk" + (b.D ? " · tamamlandı" : ""), 10.5f, b.D ? C.MUTED : C.TEXT, true, 440));
            if (!b.D)
            {
                var subj = Combo(Plan.Dersler.Select(Plan.Short), Math.Max(0, Array.IndexOf(Plan.Dersler, b.S)), 200);
                var kind = Combo(Plan.Kinds.Select(k => k.label), Math.Max(0, Array.FindIndex(Plan.Kinds, k => k.key == b.K)), 200);
                card.Controls.Add(subj);
                card.Controls.Add(kind);
                card.Controls.Add(C.B("Değiştir", C.CARD, C.TEXT, (_, _) =>
                {
                    var d = DayData.Load(today);
                    var x = d.B[idx];
                    if (!x.H.StartsWith("veli")) x.H = "veli:" + x.S + "|" + x.K;
                    x.S = Plan.Dersler[subj.SelectedIndex];
                    x.K = Plan.Kinds[kind.SelectedIndex].key;
                    x.N = "Değiştirildi";
                    d.Save(today);
                    Render();
                }, 120, 30));
                card.Controls.Add(C.B("Sil", C.CARD, C.ORANGE, (_, _) =>
                {
                    var d = DayData.Load(today);
                    var x = d.B[idx];
                    if (!x.H.StartsWith("veli")) d.T["#skip"] = ((string)d.T["#skip"] ?? "") + "," + x.S + "|" + x.K;
                    d.B.RemoveAt(idx);
                    d.Save(today);
                    Render();
                }, 120, 30));
            }
            P.Controls.Add(card);
        }
        var form = C.Card(C.CARD, 480);
        form.Controls.Add(C.L("Periyot ekle", 11, C.TEXT, true));
        var s2 = Combo(Plan.Dersler.Select(Plan.Short), 0, 440);
        var k2 = Combo(Plan.Kinds.Select(k => k.label), 0, 440);
        var m2 = Combo(new[] { "10 dk", "25 dk", "40 dk", "50 dk" }, 1, 200);
        form.Controls.Add(s2);
        form.Controls.Add(k2);
        form.Controls.Add(m2);
        form.Controls.Add(C.B("Periyodu ekle", C.LIME, C.BG, (_, _) =>
        {
            var d = DayData.Load(today);
            var min = new[] { 10, 25, 40, 50 }[m2.SelectedIndex];
            var nb = new Blk(Plan.Dersler[s2.SelectedIndex], Plan.Kinds[k2.SelectedIndex].key, min, "veli", "Sonradan eklendi");
            var firstMini = d.B.FindIndex(b => b.K == "mini" && !b.D);
            if (firstMini >= 0) d.B.Insert(firstMini, nb); else d.B.Add(nb);
            d.Save(today);
            Render();
        }, 440, 36));
        P.Controls.Add(form);
        P.Controls.Add(C.B("Bitti", C.TEXT, C.BG, (_, _) => Close(), 480));
    }
}

/// <summary>Program robotu: adımlarla ya da serbest yazarak plan.</summary>
public class RobotForm : DarkForm
{
    List<RobotItem> plan = new();
    readonly Label say = C.L("", 11, C.LILAC, true, 480);

    public RobotForm() : base("Program robotu", 600, 820)
    {
        P.Controls.Add(C.L("Program robotu", 16, C.TEXT, true));
        say.Text = $"Merhaba {Store.MyName}! Bilgileri seç ya da aşağıya kendi cümlenle yaz, sana çalışma planı hazırlayayım.";
        P.Controls.Add(say);
        var goal = Combo(Robot.Goals.Select(g => g.label), 0);
        P.Controls.Add(C.L("Ne için?", 10, C.MUTED));
        P.Controls.Add(goal);
        P.Controls.Add(C.L("Dersler", 10, C.MUTED));
        var subs = new CheckedListBox { Width = 480, Height = 170, CheckOnClick = true, BackColor = C.CARD, ForeColor = C.TEXT, BorderStyle = BorderStyle.None, Font = C.F(10) };
        subs.Items.AddRange(Plan.Dersler.Select(Plan.Short).Cast<object>().ToArray());
        P.Controls.Add(subs);
        P.Controls.Add(C.L("Sınav ya da bitiş ne zaman?", 10, C.MUTED));
        var dayOpts = new[] { (1, "Yarın"), (2, "2 gün sonra"), (3, "3 gün sonra"), (4, "4 gün sonra"), (5, "5 gün sonra"), (7, "1 hafta sonra"), (10, "10 gün sonra"), (14, "2 hafta sonra") };
        var days = Combo(dayOpts.Select(d => d.Item2), 2);
        P.Controls.Add(days);
        P.Controls.Add(C.L("Günde ne kadar?", 10, C.MUTED));
        var mins = Combo(new[] { "25 dk", "50 dk", "75 dk", "100 dk" }, 1, 200);
        P.Controls.Add(mins);
        var topics = new TextBox { Width = 480, Font = C.F(10), PlaceholderText = "Konular (isteğe bağlı), ör. Newton yasaları" };
        P.Controls.Add(topics);
        var free = new TextBox { Width = 480, Height = 60, Multiline = true, Font = C.F(10), PlaceholderText = "Ya da kendi cümlenle yaz: \"Cuma fizik sınavım var, Newton zayıfım\"" };
        P.Controls.Add(free);
        var preview = new ListBox { Width = 480, Height = 200, BackColor = C.CARD, ForeColor = C.TEXT, BorderStyle = BorderStyle.None, Font = C.F(10) };
        var add = C.B("Programa ekle", C.LILAC, C.BG, (_, _) =>
        {
            if (plan.Count == 0) return;
            var n = Robot.Apply(plan);
            say.Text = $"Ekledim! {n} blok programında. Başarılar!";
            plan = new();
            preview.Items.Clear();
            _ = Store.SyncAsync();
        }, 480);
        P.Controls.Add(C.B("Planı hazırla", C.LILAC, C.BG, async (_, _) =>
        {
            var selected = subs.CheckedIndices.Cast<int>().Select(i => Plan.Dersler[i]).ToList();
            var g = Robot.Goals[goal.SelectedIndex].key;
            var nDays = dayOpts[days.SelectedIndex].Item1;
            var perDay = (mins.SelectedIndex + 1) * 25;
            var text = free.Text.Trim();
            if (text.Length == 0)
            {
                if (selected.Count == 0) { say.Text = "Önce en az bir ders seç ya da aşağıya yaz."; return; }
                var until = DateTime.Today.AddDays(nDays);
                text = $"Hedef: {Robot.Goals[goal.SelectedIndex].label}. Dersler: {string.Join(", ", selected.Select(Plan.Short))}. " +
                       (g == "hafta" ? "Önümüzdeki 7 gün. " : $"Bitiş/sınav tarihi: {Plan.Key(until)} ({Plan.DayName(until)}). ") +
                       $"Günde {perDay} dakika." + (topics.Text.Trim().Length > 0 ? " Konular: " + topics.Text.Trim() : "");
            }
            say.Text = "Robot düşünüyor...";
            var hist = new JsonArray { new JsonObject { ["rol"] = "ogrenci", ["metin"] = text } };
            var r = await Store.CallAsync(new JsonObject { ["act"] = "robot", ["history"] = hist, ["ctx"] = Robot.Context() });
            var ai = Robot.ParseAi(r["plan"]?.AsArray());
            var msg = (string)r["mesaj"] ?? "";
            if (((bool?)r["ok"] ?? false) && (ai.Count > 0 || msg.Length > 0))
            {
                say.Text = msg.Length > 0 ? msg : "Planın hazır.";
                plan = ai;
            }
            else if (selected.Count > 0)
            {
                plan = Robot.LocalPlan(g, selected, nDays, perDay, topics.Text);
                say.Text = "Planın hazır. Önce konuları tekrar ettim, sona doğru soru çözümü koydum.";
            }
            else
            {
                say.Text = "Şu an yapay zekâya bağlanamadım. Dersleri seçip tekrar dene.";
                plan = new();
            }
            preview.Items.Clear();
            foreach (var it in plan)
                preview.Items.Add($"{Plan.DayName(it.Date)} {it.Date:dd.MM} · {Plan.Short(it.Subj)} · {Plan.Kinds.FirstOrDefault(k => k.key == it.Kind).label ?? it.Kind} · {it.Min} dk · {it.Note}");
        }, 480));
        P.Controls.Add(preview);
        P.Controls.Add(add);
    }
}

/// <summary>Soru gönder: metin ve/veya fotoğraf + doğru şık.</summary>
public class AskForm : DarkForm
{
    string img = "";

    public AskForm() : base("Soru gönder", 560, 760)
    {
        P.Controls.Add(C.L("Soru gönder", 15, C.TEXT, true));
        P.Controls.Add(C.L($"Kitaptaki ya da testteki sorunun fotoğrafını seç, doğru şıkkı işaretle. {Store.PartnerName} çözsün.", 10, C.MUTED, false, 480));
        var subj = Combo(Plan.Dersler.Select(Plan.Short));
        P.Controls.Add(subj);
        var text = new TextBox { Width = 480, Height = 80, Multiline = true, Font = C.F(10), PlaceholderText = "Soru metni (fotoğraf varsa isteğe bağlı)" };
        P.Controls.Add(text);
        var pic = new PictureBox { Width = 480, Height = 260, SizeMode = PictureBoxSizeMode.Zoom, BackColor = C.CARD };
        P.Controls.Add(C.B("Fotoğraf seç", C.CARD, C.TEXT, (_, _) =>
        {
            using var dlg = new OpenFileDialog { Filter = "Resimler|*.jpg;*.jpeg;*.png;*.bmp" };
            if (dlg.ShowDialog(this) != DialogResult.OK) return;
            try
            {
                using var src = Image.FromFile(dlg.FileName);
                var b64 = Encode(src);
                if (b64 == null) { MessageBox.Show(this, "Fotoğraf çok büyük, başka bir fotoğraf dene.", "Odak"); return; }
                img = b64;
                using var ms = new MemoryStream(Convert.FromBase64String(b64));
                pic.Image = Image.FromStream(ms);
            }
            catch { MessageBox.Show(this, "Fotoğraf açılamadı.", "Odak"); }
        }, 480));
        P.Controls.Add(pic);
        P.Controls.Add(C.L("Doğru şık", 10, C.MUTED));
        var correct = Combo(new[] { "A", "B", "C", "D", "E" }, 0, 120);
        P.Controls.Add(correct);
        P.Controls.Add(C.B("Gönder", C.LIME, C.BG, (_, _) =>
        {
            if (text.Text.Trim().Length == 0 && img.Length == 0) { MessageBox.Show(this, "Soru metni yaz ya da fotoğraf seç.", "Odak"); return; }
            Store.Op(new JsonObject
            {
                ["t"] = "q_add", ["subj"] = Plan.Dersler[subj.SelectedIndex], ["text"] = text.Text.Trim(),
                ["img"] = img, ["correct"] = (string)correct.SelectedItem
            });
            Close();
        }, 480));
    }

    /// <summary>Telefondaki gibi: en fazla 45.000 karakterlik JPEG.</summary>
    static string Encode(Image src)
    {
        var maxSide = 900;
        long quality = 70;
        var codec = System.Drawing.Imaging.ImageCodecInfo.GetImageEncoders().First(c => c.MimeType == "image/jpeg");
        while (true)
        {
            var scale = Math.Min(1.0, (double)maxSide / Math.Max(src.Width, src.Height));
            using var bmp = new Bitmap(src, new Size(Math.Max(1, (int)(src.Width * scale)), Math.Max(1, (int)(src.Height * scale))));
            using var ms = new MemoryStream();
            var ps = new System.Drawing.Imaging.EncoderParameters(1);
            ps.Param[0] = new System.Drawing.Imaging.EncoderParameter(System.Drawing.Imaging.Encoder.Quality, quality);
            bmp.Save(ms, codec, ps);
            var b64 = Convert.ToBase64String(ms.ToArray());
            if (b64.Length < 45000) return b64;
            if (maxSide < 300) return null;
            if (quality > 45) quality -= 10; else maxSide = (int)(maxSide * 0.8);
        }
    }
}

/// <summary>Kurulum ve ayarlar.</summary>
public class SetupForm : Form
{
    public SetupForm()
    {
        Text = "Odak · Ayarlar";
        Width = 520;
        Height = 640;
        BackColor = C.BG;
        ForeColor = C.TEXT;
        StartPosition = FormStartPosition.CenterScreen;
        var p = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoScroll = true, Padding = new Padding(20) };
        Controls.Add(p);
        p.Controls.Add(C.L("Odak · Birlikte", 16, C.TEXT, true));
        p.Controls.Add(C.L("Sen kimsin?", 11, C.TEXT, true));
        var abd = new RadioButton { Text = "Abdullah", ForeColor = C.TEXT, Font = C.F(11), AutoSize = true, Checked = Store.Me != "cemre" };
        var cem = new RadioButton { Text = "Cemre", ForeColor = C.TEXT, Font = C.F(11), AutoSize = true, Checked = Store.Me == "cemre" };
        p.Controls.Add(abd);
        p.Controls.Add(cem);
        p.Controls.Add(C.L("Sunucu adresi (/exec ile biter)", 10, C.MUTED));
        var url = new TextBox { Width = 440, Font = C.F(10), Text = Store.Url };
        p.Controls.Add(url);
        p.Controls.Add(C.L("Oda kodu", 10, C.MUTED));
        var code = new TextBox { Width = 440, Font = C.F(10), Text = Store.Code };
        p.Controls.Add(code);

        var lockBox = C.Card(C.CARD, 440);
        lockBox.Controls.Add(C.L("Bilgisayar kilidi (sadece Abdullah)", 11, C.TEXT, true, 400));
        lockBox.Controls.Add(C.L("Açıkken odak sırasında pencere tam ekran olur, başka pencereler küçültülür, aşağıdaki oyunlar kapatılır.", 9.5f, C.SOFT, false, 400));
        var lockOn = new CheckBox { Text = "Kilidi aç", ForeColor = C.TEXT, AutoSize = true, Checked = Store.LockOn };
        lockBox.Controls.Add(lockOn);
        lockBox.Controls.Add(C.L("Veli şifresi (erken çıkış ve kapatma için)", 9.5f, C.MUTED, false, 400));
        var pin = new TextBox { Width = 400, UseSystemPasswordChar = true, Text = Store.Pin };
        lockBox.Controls.Add(pin);
        lockBox.Controls.Add(C.L("Oyunlar (her satıra bir program, ör. eFootball.exe)", 9.5f, C.MUTED, false, 400));
        var games = new TextBox { Width = 400, Height = 80, Multiline = true, ScrollBars = ScrollBars.Vertical, Text = Store.Games.Replace("\n", "\r\n") };
        lockBox.Controls.Add(games);
        p.Controls.Add(lockBox);
        void Toggle() => lockBox.Visible = abd.Checked;
        abd.CheckedChanged += (_, _) => Toggle();
        Toggle();

        var status = C.L("", 10, C.ORANGE, false, 440);
        p.Controls.Add(C.B("Kaydet", C.LIME, C.BG, async (_, _) =>
        {
            var wasLocked = Store.LockEnabled;
            if (wasLocked && (!lockOn.Checked || pin.Text != Store.Pin) && !Ask.Pin(this)) return;
            Store.Me = abd.Checked ? "abdullah" : "cemre";
            Store.Url = url.Text.Trim();
            Store.Code = code.Text.Trim();
            Store.LockOn = abd.Checked && lockOn.Checked;
            Store.Pin = pin.Text;
            Store.Games = games.Text.Replace("\r", "").Trim();
            if (Store.LockOn && Store.Pin.Length < 4) { status.Text = "Kilit için en az 4 haneli veli şifresi gerekli."; return; }
            Store.Save();
            status.Text = "Bağlanıyor...";
            if (!await Store.SyncAsync()) { status.Text = "Bağlanamadı: " + Store.LastError; return; }
            Close();
        }, 440));
        p.Controls.Add(status);
    }
}

/// <summary>Ortak periyot önerisi.</summary>
public class ProposeForm : Form
{
    public ProposeForm()
    {
        Text = "Ortak periyot öner";
        Width = 460;
        Height = 520;
        BackColor = C.BG;
        ForeColor = C.TEXT;
        StartPosition = FormStartPosition.CenterParent;
        var p = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, WrapContents = false, Padding = new Padding(20) };
        Controls.Add(p);
        p.Controls.Add(C.L($"{Store.PartnerName} onaylarsa o saatte birlikte aynı konuya çalışırsınız.", 10, C.LILAC, false, 400));
        p.Controls.Add(C.L("Gün", 10, C.MUTED));
        var days = Enumerable.Range(0, 7).Select(i => DateTime.Today.AddDays(i)).ToList();
        var day = new ComboBox { Width = 400, DropDownStyle = ComboBoxStyle.DropDownList };
        day.Items.AddRange(days.Select((d, i) => (object)(i == 0 ? "Bugün" : i == 1 ? "Yarın" : Store.DayName(d))).ToArray());
        day.SelectedIndex = 0;
        p.Controls.Add(day);
        p.Controls.Add(C.L("Saat", 10, C.MUTED));
        var time = new DateTimePicker { Format = DateTimePickerFormat.Custom, CustomFormat = "HH:mm", ShowUpDown = true, Width = 120, Value = DateTime.Today.AddHours(19) };
        p.Controls.Add(time);
        p.Controls.Add(C.L("Süre", 10, C.MUTED));
        var min = new ComboBox { Width = 120, DropDownStyle = ComboBoxStyle.DropDownList };
        min.Items.AddRange(new object[] { "25", "40", "50" });
        min.SelectedIndex = 0;
        p.Controls.Add(min);
        p.Controls.Add(C.L("Ders", 10, C.MUTED));
        var subj = new ComboBox { Width = 400, DropDownStyle = ComboBoxStyle.DropDownList };
        subj.Items.AddRange(Store.Dersler.Select(x => (object)Store.Short(x)).ToArray());
        subj.SelectedIndex = 0;
        p.Controls.Add(subj);
        p.Controls.Add(C.L("Konu", 10, C.MUTED));
        var topic = new TextBox { Width = 400 };
        p.Controls.Add(topic);
        var status = C.L("", 10, C.ORANGE, false, 400);
        p.Controls.Add(C.B("Öneriyi gönder", C.LILAC, C.BG, (_, _) =>
        {
            var sp = new SharedPlan
            {
                Id = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds().ToString("x"), By = Store.Me,
                Date = days[day.SelectedIndex].ToString("yyyy-MM-dd"), Time = time.Value.ToString("HH:mm"),
                Min = int.Parse((string)min.SelectedItem), Subj = Store.Dersler[subj.SelectedIndex], Topic = topic.Text.Trim(), Status = "bekliyor"
            };
            if (sp.EndMs() <= DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()) { status.Text = "Bu saat geçti."; return; }
            sp.Save();
            Store.Message($"ortak periyot önerdi: {sp.Label()}, {sp.What()}", "propose");
            Close();
        }, 400));
        p.Controls.Add(status);
    }
}
