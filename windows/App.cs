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
        return t != null && Store.Pin.Length > 0 && t == Store.Pin;
    }
}

/// <summary>Ana pencere: Bugün, Birlikte, Sohbet. Arka planda eşitleme, bildirim ve bekçi.</summary>
public class MainForm : Form
{
    readonly FlowLayoutPanel body = new()
    {
        Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoScroll = true,
        Padding = new Padding(22, 16, 10, 16), BackColor = C.BG
    };
    readonly FlowLayoutPanel nav = new() { Dock = DockStyle.Top, Height = 52, BackColor = C.BG, Padding = new Padding(16, 8, 0, 0) };
    readonly Panel chatBar = new() { Dock = DockStyle.Bottom, Height = 0, BackColor = C.BG };
    readonly TextBox chatInput = new() { Font = C.F(11), Left = 16, Top = 10, Width = 440 };
    readonly NotifyIcon tray = new();
    readonly System.Windows.Forms.Timer tick = new() { Interval = 1000 };
    int syncCounter;
    string tab = "home";
    FocusForm focus;
    bool allowClose;
    long awaySince;
    long lastEscape;

    public MainForm()
    {
        Text = "Odak · Birlikte";
        Width = 600;
        Height = 820;
        BackColor = C.BG;
        ForeColor = C.TEXT;
        StartPosition = FormStartPosition.CenterScreen;
        Icon = C.MakeIcon();
        Controls.Add(body);
        Controls.Add(chatBar);
        Controls.Add(nav);

        chatBar.Controls.Add(chatInput);
        var send = new Button { Text = "Gönder", Left = 464, Top = 8, Width = 96, Height = 32, BackColor = C.LIME, ForeColor = C.BG, FlatStyle = FlatStyle.Flat, Font = C.F(10, true) };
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

    void ShowMain()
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
        foreach (var (k, label) in new[] { ("home", "Bugün"), ("together", "Birlikte"), ("chat", "Sohbet"), ("settings", "Ayarlar") })
        {
            var b = new Button
            {
                Text = label, Width = 120, Height = 34, FlatStyle = FlatStyle.Flat, Font = C.F(10, k == tab),
                BackColor = k == tab ? C.CARD : C.BG, ForeColor = k == tab ? C.LIME : C.MUTED, Cursor = Cursors.Hand
            };
            b.FlatAppearance.BorderSize = 0;
            b.Click += (_, _) => { tab = k; Render(); };
            nav.Controls.Add(b);
        }
    }

    public void Render()
    {
        if (tab == "settings") { tab = "home"; new SetupForm().ShowDialog(this); }
        Nav();
        chatBar.Height = tab == "chat" ? 50 : 0;
        body.SuspendLayout();
        body.Controls.Clear();
        switch (tab)
        {
            case "together": Together(); break;
            case "chat": Chat(); break;
            default: Home(); break;
        }
        body.ResumeLayout();
        if (tab == "chat")
        {
            body.ScrollControlIntoView(body.Controls[body.Controls.Count - 1]);
            chatInput.Focus();
        }
    }

    void Home()
    {
        body.Controls.Add(C.L(DateTime.Now.ToString("dddd, d MMMM", Store.TR), 10, C.MUTED));
        body.Controls.Add(C.L($"Selam {Store.MyName}", 20, C.TEXT, true));
        var st = Store.Streak();
        if (st > 0) body.Controls.Add(C.L($"{st} gün birlikte çalıştınız", 11, C.Of(Store.Partner), true));

        var pc = C.Card(C.DarkOf(Store.Partner));
        var pf = Store.PartnerFocus();
        var p = Store.PartnerName;
        pc.Controls.Add(C.L(pf.on ? $"{p} şu an odakta: {pf.subj} · {(pf.end - Store.Now()) / 60000 + 1} dk kaldı" : Store.PartnerOnline() ? $"{p} çevrimiçi" : $"{p} şu an çevrimdışı", 11, C.Of(Store.Partner), true));
        body.Controls.Add(pc);

        // Bugünkü program (telefondan)
        var mine = Store.Obj($"u_{Store.Me}_today");
        var card = C.Card(C.CARD);
        card.Controls.Add(C.L("Bugünkü programın (telefondan)", 12, C.TEXT, true));
        var blocks = mine != null && (string)mine["date"] == Store.Today ? mine["blocks"]?.AsArray() : null;
        if (blocks == null || blocks.Count == 0)
            card.Controls.Add(C.L("Program telefonda hazırlanınca burada görünür. Konu ve ödev girişi telefondan yapılır.", 10, C.MUTED));
        else
            foreach (var b in blocks)
            {
                var done = (bool?)b!["d"] ?? false;
                card.Controls.Add(C.L((done ? "Tamam · " : "· ") + (string)b["t"], 10.5f, done ? C.LIME : C.SOFT));
            }
        body.Controls.Add(card);

        foreach (var sp in SharedPlan.Upcoming().Where(x => x.Date == Store.Today))
        {
            var c = C.Card(C.CARD);
            c.Controls.Add(C.L((sp.Status == "onay" ? "Bugün ortak periyot " : "Ortak periyot önerisi ") + sp.Time, 11, C.LILAC, true));
            c.Controls.Add(C.L(sp.What() + $" · {sp.Min} dk", 10.5f));
            body.Controls.Add(c);
        }

        body.Controls.Add(C.B("Bilgisayarda 25 dk odak başlat", C.TEXT, C.BG, (_, _) => StartSolo(25)));
        body.Controls.Add(C.B($"{p} ile birlikte başlat", C.LIME, C.BG, (_, _) => { tab = "together"; Render(); }));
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
            card.Controls.Add(C.L("İkiniz aynı anda başlayın. Sayaç iki cihazda aynı çalışır.", 10.5f, C.SOFT));
            card.Controls.Add(C.B("25 dk başlat", C.LIME, C.BG, (_, _) => StartRoom(25, null), 490));
            card.Controls.Add(C.B("50 dk başlat", C.TEXT, C.BG, (_, _) => StartRoom(50, null), 490));
        }
        body.Controls.Add(card);

        // Ortak periyotlar
        var pc = C.Card(C.CARD);
        pc.Controls.Add(C.L("Ortak periyotlar", 12, C.TEXT, true));
        var plans = SharedPlan.Upcoming();
        if (plans.Count == 0) pc.Controls.Add(C.L($"Bir saat öner, {Store.PartnerName} onaylarsa o saatte aynı ders ve konuya birlikte çalışırsınız.", 10, C.SOFT));
        foreach (var sp in plans)
        {
            var status = sp.Status == "onay" ? "onaylandı" : sp.By == Store.Me ? $"{Store.PartnerName} onayı bekleniyor" : "onayın bekleniyor";
            pc.Controls.Add(C.L($"{sp.Label()} · {sp.What()}  ({status})", 10.5f, sp.Status == "onay" ? C.LILAC : C.SOFT, true, 490));
            if (sp.Status == "bekliyor" && sp.By == Store.Partner)
            {
                var plan = sp;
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
            {
                var plan = sp;
                pc.Controls.Add(C.B("Ortak periyodu başlat", C.LILAC, C.BG, (_, _) => StartRoom(plan.Min, plan), 490, 36));
            }
        }
        pc.Controls.Add(C.B("Ortak periyot öner", C.LILAC, C.BG, (_, _) => { new ProposeForm().ShowDialog(this); _ = SyncAndRender(); }, 490));
        body.Controls.Add(pc);

        // Hedef ve seri
        var goal = Store.Long("goal_week");
        if (goal <= 0) goal = 600;
        var monday = DateTime.Today.AddDays(-(((int)DateTime.Today.DayOfWeek + 6) % 7));
        long me = 0, part = 0;
        for (var d = monday; d <= DateTime.Today; d = d.AddDays(1)) { me += Store.MinutesOn(Store.Me, d); part += Store.MinutesOn(Store.Partner, d); }
        var g = C.Card(C.CARD);
        g.Controls.Add(C.L($"Haftalık ortak hedef: {(me + part) / 60} / {goal / 60} saat", 12, C.TEXT, true));
        var bar = new ProgressBar { Width = 490, Height = 10, Maximum = (int)goal, Value = (int)Math.Min(goal, me + part) };
        g.Controls.Add(bar);
        g.Controls.Add(C.L($"{Store.MyName}: {me / 60} sa {me % 60} dk  ·  {Store.PartnerName}: {part / 60} sa {part % 60} dk", 10, C.SOFT));
        g.Controls.Add(C.L($"Birlikte seri: {Store.Streak()} gün", 11, C.Of(Store.Partner), true));
        body.Controls.Add(g);
    }

    void Chat()
    {
        body.Controls.Add(C.L(Store.PartnerName + (Store.PartnerOnline() ? "  ·  çevrimiçi" : ""), 18, C.TEXT, true));
        var five = C.B("Beşlik çak", C.DarkOf(Store.Me), C.Of(Store.Me), (_, _) => { Store.Message("beşlik çaktı", "nudge"); _ = SyncAndRender(); }, 160, 34);
        body.Controls.Add(five);
        AddMessages(body, 120, 520);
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

    async Task SyncAndRender()
    {
        await Store.SyncAsync();
        AfterSync();
    }

    // ---------- Odak ----------

    void StartSolo(int min)
    {
        Store.FocusStart = Store.Now();
        Store.FocusEnd = Store.FocusStart + min * 60_000L;
        Store.FocusSubj = "Serbest çalışma";
        Store.FocusTopic = "";
        Store.FocusTogether = false;
        Store.InFocus = true;
        Store.Message($"bilgisayarda çalışmaya başladı ({min} dk)", "start");
        _ = SyncAndRender();
        OpenFocus();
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
        if (announce) Store.Message("bilgisayardan ortak odağa katıldı", "start");
        Store.FocusStart = Store.Now();
        Store.FocusEnd = r.Value.end;
        Store.FocusSubj = r.Value.subj.Length > 0 ? Store.Short(r.Value.subj) : "Serbest çalışma";
        Store.FocusTopic = r.Value.topic;
        Store.FocusTogether = true;
        Store.InFocus = true;
        _ = SyncAndRender();
        OpenFocus();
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

    public void EndFocus(bool done)
    {
        var mins = Math.Max(1, (Math.Min(Store.Now(), Store.FocusEnd) - Store.FocusStart) / 60_000L);
        if (done)
        {
            Store.Add($"u_{Store.Me}_min_{Store.Today}", mins);
            if (Store.Me == "abdullah") Store.Add("u_abdullah_pcmin", mins);
            Store.Message($"bilgisayarda bitirdi: {Store.FocusSubj} ({mins} dk)", "system");
        }
        else
        {
            var left = Math.Max(0, (Store.FocusEnd - Store.Now()) / 60_000L);
            Store.Message($"bilgisayarda odağı yarıda bıraktı ({left} dk kala)", "escape");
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
        // Yeni haberler: bildirim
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
        if (Visible && !chatInput.Focused) Render();
        else if (Visible && tab == "chat") Render();
        focus?.RefreshChat();
    }

    /// <summary>Odak sırasında başka pencereye geçişi izler. Kilit sadece Abdullah'ın bilgisayarında.</summary>
    void Guard()
    {
        if (Store.InFocus && !Store.FocusRunning())
        {
            focus?.ShowDone();
            return;
        }
        if (!Store.FocusRunning()) { awaySince = 0; return; }
        if (focus == null || focus.IsDisposed) OpenFocus();

        var (hwnd, pid, exe) = Win.Foreground();
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var ours = pid == Environment.ProcessId || exe.Length == 0;
        if (ours || Allowed.Contains(exe)) { awaySince = 0; return; }

        if (Store.LockEnabled)
        {
            var games = Store.Games.Split(new[] { '\n', '\r', ',' }, StringSplitOptions.RemoveEmptyEntries)
                .Select(x => x.Trim().ToLowerInvariant().Replace(".exe", "")).ToHashSet();
            if (games.Contains(exe)) Win.Kill(exe); else Win.ShowWindow(hwnd, 6);
            focus?.Front();
            if (now - lastEscape > 5 * 60_000L)
            {
                lastEscape = now;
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
}

/// <summary>Odak penceresi: sayaç, ortak konu, partner durumu ve çalışırken sohbet.</summary>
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
        Height = 760;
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
        var send = C.B("Gönder", C.Of(Store.Me), C.BG, (_, _) => Send(), 100, 30);
        row.Controls.Add(send);
        input.KeyDown += (_, e) => { if (e.KeyCode == Keys.Enter) { e.SuppressKeyPress = true; Send(); } };
        col.Controls.Add(row);
        Controls.Add(col);
        Resize += (_, _) => col.Location = new Point(Math.Max(10, (ClientSize.Width - col.Width) / 2), Math.Max(10, (ClientSize.Height - col.Height) / 2));
        Shown += (_, _) => { Tick(); RefreshChat(); col.Location = new Point(Math.Max(10, (ClientSize.Width - col.Width) / 2), Math.Max(10, (ClientSize.Height - col.Height) / 2)); };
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
            t.Stop();
            Hide();
            owner.EndFocus(false);
            Close();
        }, 200, 36));
    }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        if (e.CloseReason == CloseReason.UserClosing && Store.FocusRunning())
        {
            e.Cancel = true;
            return;
        }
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
        buttons.Controls.Add(C.B("Tamam, kaydet", C.Of(Store.Me), C.BG, (_, _) =>
        {
            t.Stop();
            Hide();
            owner.EndFocus(true);
            Close();
        }, 240, 40));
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
