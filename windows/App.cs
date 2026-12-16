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
        using var mutex = new Mutex(true, "OdakTekKopya", out bool first);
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
    public static readonly Color BG = ColorTranslator.FromHtml("#0E1116");
    public static readonly Color CARD = ColorTranslator.FromHtml("#171B23");
    public static readonly Color LINE = ColorTranslator.FromHtml("#2E3543");
    public static readonly Color TEXT = ColorTranslator.FromHtml("#F2F4F7");
    public static readonly Color MUTED = ColorTranslator.FromHtml("#9AA3B2");
    public static readonly Color SOFT = ColorTranslator.FromHtml("#C3C9D4");
    public static readonly Color LIME = ColorTranslator.FromHtml("#C6F24E");
    public static readonly Color BLUE = ColorTranslator.FromHtml("#7AA7FF");
    public static readonly Color ORANGE = ColorTranslator.FromHtml("#FFB899");

    public static Font F(float size, bool bold = false) => new("Segoe UI", size, bold ? FontStyle.Bold : FontStyle.Regular);

    public static Label L(string text, float size = 11, Color? color = null, bool bold = false, int width = 380)
    {
        return new Label
        {
            Text = text, Font = F(size, bold), ForeColor = color ?? TEXT, AutoSize = true,
            MaximumSize = new Size(width, 0), Margin = new Padding(0, 4, 0, 4), BackColor = Color.Transparent
        };
    }

    public static Button B(string text, Color bg, Color fg, EventHandler click, int width = 380, int height = 46)
    {
        var b = new Button
        {
            Text = text, Font = F(11, true), BackColor = bg, ForeColor = fg, FlatStyle = FlatStyle.Flat,
            Width = width, Height = height, Margin = new Padding(0, 6, 0, 6), Cursor = Cursors.Hand
        };
        b.FlatAppearance.BorderSize = bg == BG ? 1 : 0;
        b.FlatAppearance.BorderColor = LINE;
        b.Click += click;
        return b;
    }

    public static Panel Card(Color bg, int width = 380)
    {
        return new FlowLayoutPanel
        {
            FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoSize = true, BackColor = bg,
            Padding = new Padding(14, 10, 14, 10), Margin = new Padding(0, 6, 0, 6), MinimumSize = new Size(width, 0),
            MaximumSize = new Size(width, 0)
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
            using var dot = new SolidBrush(LIME);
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

static class Pin
{
    public static bool Ask(IWin32Window owner)
    {
        var f = new Form
        {
            Text = "Veli şifresi", Width = 340, Height = 190, BackColor = C.BG, ForeColor = C.TEXT,
            FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterScreen,
            MaximizeBox = false, MinimizeBox = false, TopMost = true
        };
        var box = new TextBox { UseSystemPasswordChar = true, Left = 20, Top = 20, Width = 280, Font = C.F(12) };
        var ok = new Button { Text = "Tamam", Left = 20, Top = 70, Width = 280, Height = 40, DialogResult = DialogResult.OK, BackColor = C.LIME, ForeColor = C.BG, FlatStyle = FlatStyle.Flat, Font = C.F(11, true) };
        f.Controls.Add(box);
        f.Controls.Add(ok);
        f.AcceptButton = ok;
        var r = f.ShowDialog(owner);
        var pin = Store.Str("pin");
        return r == DialogResult.OK && pin.Length > 0 && box.Text == pin;
    }
}

/// <summary>Ana pencere + arka plan bekçisi.</summary>
public class MainForm : Form
{
    readonly FlowLayoutPanel body = new()
    {
        Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoScroll = true,
        Padding = new Padding(22, 18, 10, 18), BackColor = C.BG
    };
    readonly NotifyIcon tray = new();
    readonly System.Windows.Forms.Timer watch = new() { Interval = 1000 };
    readonly System.Windows.Forms.Timer sync = new() { Interval = 30_000 };
    FocusForm focus;
    bool allowClose;
    long lastPenalty;
    int funSec;
    string funExe = "";
    bool warned;
    string lastRender = "";
    static readonly string Flag = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Odak", "running.flag");

    public MainForm()
    {
        Text = "Odak";
        Width = 460;
        Height = 760;
        BackColor = C.BG;
        ForeColor = C.TEXT;
        StartPosition = FormStartPosition.CenterScreen;
        Icon = C.MakeIcon();
        Controls.Add(body);

        tray.Icon = Icon;
        tray.Text = "Odak";
        tray.Visible = true;
        var menu = new ContextMenuStrip();
        menu.Items.Add("Odak'ı aç", null, (_, _) => ShowMain());
        menu.Items.Add("Çıkış (veli şifresi)", null, (_, _) =>
        {
            if (Pin.Ask(this))
            {
                Store.Log("Odak veli şifresiyle kapatıldı");
                _ = Store.SyncAsync().ContinueWith(_ => BeginInvoke(new Action(() => { allowClose = true; Close(); })));
            }
        });
        tray.ContextMenuStrip = menu;
        tray.DoubleClick += (_, _) => ShowMain();

        try
        {
            if (File.Exists(Flag)) Store.Log("Odak bilgisayarda beklenmedik şekilde kapanmıştı");
            File.WriteAllText(Flag, DateTime.Now.ToString("o"));
        }
        catch { }

        watch.Tick += (_, _) => Watch();
        sync.Tick += async (_, _) => { await Store.SyncAsync(); Render(); };
        watch.Start();
        sync.Start();

        Load += async (_, _) =>
        {
            if (!Store.Paired) ShowSetup();
            await Store.SyncAsync();
            Render(true);
        };
    }

    void ShowMain()
    {
        Show();
        WindowState = FormWindowState.Normal;
        Activate();
        Render(true);
    }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        if (!allowClose && e.CloseReason == CloseReason.UserClosing)
        {
            e.Cancel = true;
            Hide();
            return;
        }
        try { File.Delete(Flag); } catch { }
        tray.Visible = false;
        base.OnFormClosing(e);
    }

    // ---------- Kurulum ----------

    void ShowSetup()
    {
        var f = new Form
        {
            Text = "Odak kurulumu", Width = 480, Height = 380, BackColor = C.BG, ForeColor = C.TEXT,
            StartPosition = FormStartPosition.CenterScreen, FormBorderStyle = FormBorderStyle.FixedDialog,
            MaximizeBox = false, TopMost = true
        };
        var p = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, Padding = new Padding(20), WrapContents = false };
        p.Controls.Add(C.L("Telefondaki Odak ile eşleştir", 14, C.TEXT, true, 420));
        p.Controls.Add(C.L("Telefonda Veli paneli > Bilgisayar bağlantısı bölümüne girdiğin adresi ve aile kodunu yaz.", 10, C.SOFT, false, 420));
        var url = new TextBox { Width = 420, Font = C.F(11), PlaceholderText = "Sunucu adresi (/exec ile biter)", Text = Store.Url };
        var key = new TextBox { Width = 420, Font = C.F(11), PlaceholderText = "Aile kodu", Text = Store.Key };
        var status = C.L("", 10, C.ORANGE, false, 420);
        p.Controls.Add(url);
        p.Controls.Add(key);
        p.Controls.Add(C.B("Eşleştir", C.LIME, C.BG, async (_, _) =>
        {
            Store.Url = url.Text.Trim();
            Store.Key = key.Text.Trim();
            Store.SaveConfig();
            status.Text = "Bağlanıyor...";
            var ok = await Store.SyncAsync();
            if (!ok) { status.Text = "Bağlanamadı: " + Store.LastError; return; }
            if (Store.Str("pin").Length == 0) { status.Text = "Bağlandı ama telefon verisi yok. Önce telefonda eşleştir."; return; }
            Store.Log("Bilgisayar eşleştirildi");
            f.Close();
            Render(true);
        }, 420));
        p.Controls.Add(status);
        f.Controls.Add(p);
        f.ShowDialog(this);
    }

    // ---------- Ekran ----------

    void Render(bool force = false)
    {
        if (!Visible && !force) return;
        var today = Plan.Today;
        var dayStr = Store.Str("day_" + today);
        var sig = dayStr + Store.Balance / 60 + Store.Bool("inFocus") + Store.Int("streak") + Store.LastSync.Minute + Store.Str("graceUntil");
        if (!force && sig == lastRender) return;
        lastRender = sig;

        body.SuspendLayout();
        body.Controls.Clear();
        var now = DateTime.Now;
        var dow = Plan.Dow(now);
        body.Controls.Add(C.L(now.ToString("dddd, d MMMM", Store.TR), 10, C.MUTED));
        var name = Store.Str("name", "Abdullah");
        var streak = Store.Int("streak");
        body.Controls.Add(C.L($"Selam {name}" + (streak > 0 ? $"  ·  {streak} gün seri" : ""), 18, C.TEXT, true));

        var bal = C.Card(C.LIME);
        bal.Controls.Add(C.L("Kazanılmış telefon ve bilgisayar süren", 10, C.BG, true));
        bal.Controls.Add(C.L(Store.BalanceText(), 26, C.BG, true));
        var gu = Store.Long("graceUntil");
        var nowMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        if (Store.Balance < 0) bal.Controls.Add(C.L("eFootball ek süresinden borç. Sonraki kazancından düşülür.", 9, C.BG));
        else if (gu > nowMs) bal.Controls.Add(C.L($"eFootball ek süresi: {(gu - nowMs) / 60000 + 1} dk kaldı", 9, C.BG, true));
        body.Controls.Add(bal);

        var day = Plan.Day(today);
        var entered = day != null && ((bool?)day["e"] ?? false);
        var blocks = day?["b"]?.AsArray();
        if (Plan.NeedsEntry(dow) && !entered)
        {
            var c = C.Card(C.CARD);
            c.Controls.Add(C.L("Bugün okulda ne işlendi?", 13, C.TEXT, true));
            c.Controls.Add(C.L("Konuları ve ödevleri telefondaki Odak'tan gir. Program hazırlanınca burada da görünür.", 10, C.SOFT));
            body.Controls.Add(c);
        }
        else if (blocks == null || blocks.Count == 0)
        {
            body.Controls.Add(C.L("Bugünün programı telefonda hazırlanınca burada görünür.", 10, C.SOFT));
        }
        else
        {
            var done = blocks.Count(b => (bool?)b!["d"] ?? false);
            body.Controls.Add(C.L($"Bugünkü program  ·  {done} / {blocks.Count} tamam", 13, C.TEXT, true));
            int next = -1;
            for (int i = 0; i < blocks.Count; i++)
            {
                var b = blocks[i]!.AsObject();
                var d = (bool?)b["d"] ?? false;
                if (!d && next < 0) next = i;
                var row = C.Card(C.CARD);
                if (i == next) row.BackColor = ColorTranslator.FromHtml("#1E2410");
                row.Controls.Add(C.L((d ? "Tamam  ·  " : "") + Plan.Title(b, day), 11, d ? C.MUTED : C.TEXT, true, 350));
                row.Controls.Add(C.L(Plan.Sub(b), 9, C.MUTED, false, 350));
                body.Controls.Add(row);
            }
            if (next >= 0)
            {
                var nb = blocks[next]!.AsObject();
                var mins = (int?)nb["m"] ?? 25;
                var idx = next;
                body.Controls.Add(C.B(Plan.Short((string)nb["s"] ?? "") + " odağını başlat", C.TEXT, C.BG, (_, _) =>
                {
                    Plan.StartBlock(idx, mins);
                    Watch();
                }));
            }
            else body.Controls.Add(C.L("Bugünün tüm blokları bitti. Harika iş.", 11, C.LIME, true));
        }

        if (Plan.IlerletDay(dow))
        {
            var ilrDone = Store.Bool("ilr_" + today);
            body.Controls.Add(C.L(ilrDone ? "ilerlet.com dersi: katıldın" : "ilerlet.com dersi 19:00–21:20", 10, C.BLUE, true));
            var t = now.TimeOfDay;
            if (!ilrDone && t > new TimeSpan(18, 30, 0) && t < new TimeSpan(21, 20, 0))
                body.Controls.Add(C.B("ilerlet.com dersini başlat", C.BLUE, C.BG, (_, _) => { Plan.StartIlerlet(); Watch(); }));
        }

        var foot = Store.LastSync == DateTime.MinValue ? "Henüz eşitlenmedi" : "Son eşitleme: " + Store.LastSync.ToString("HH:mm");
        if (Store.LastError.Length > 0) foot += "  ·  " + Store.LastError;
        body.Controls.Add(C.L(foot, 9, C.MUTED));
        body.Controls.Add(C.B("Veli paneli", C.BG, C.TEXT, (_, _) => { if (Pin.Ask(this)) new ParentForm().ShowDialog(this); Render(true); }));
        body.ResumeLayout();
    }

    // ---------- Bekçi ----------

    static readonly HashSet<string> Calc = new() { "calculatorapp", "calc", "win32calc" };
    static readonly HashSet<string> Browsers = new() { "chrome", "msedge", "firefox", "opera", "brave" };
    static readonly HashSet<string> SystemOk = new() { "lockapp", "logonui", "consent", "credentialuibroker" };

    void Watch()
    {
        var inFocus = Store.Bool("inFocus");
        if (inFocus)
        {
            if (focus == null || focus.IsDisposed)
            {
                focus = new FocusForm(this);
                focus.Show();
            }
        }
        else if (focus != null && !focus.IsDisposed)
        {
            focus.Close();
            focus = null;
            Render(true);
        }

        var (hwnd, pid, exe) = Win.Foreground();
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var funList = Store.ExeList("fun_win");

        if (Store.LockActive())
        {
            FlushFun();
            if (pid == Environment.ProcessId || exe.Length == 0) return;
            if (SystemOk.Contains(exe) || Calc.Contains(exe) || Store.ExeList("allow_win").Contains(exe)) return;
            if (Store.Str("fKind") == "ilerlet" && Browsers.Contains(exe)) return;
            if (funList.Contains(exe)) Win.Kill(exe);
            else Win.ShowWindow(hwnd, 6); // simge durumuna küçült
            if (now - lastPenalty > 60_000)
            {
                lastPenalty = now;
                Store.Balance = Store.Balance - 300;
                Store.Add("esc_" + Plan.Today, "i", 1);
                Store.Log("Odak sırasında " + exe + " açılmaya çalışıldı");
            }
            focus?.Front();
            return;
        }

        if (exe.Length > 0 && funList.Contains(exe))
        {
            if (funExe != exe) { FlushFun(); funExe = exe; }
            if (Store.Balance > 0 && Store.Bool("graceUsed")) Store.SetBool("graceUsed", false);
            funSec++;
            if (funSec >= 15) FlushFun();
            if (Store.Balance - funSec <= 0)
            {
                if (GraceOk(exe, now))
                {
                    var left = Store.Long("graceUntil") - now;
                    if (left > 0 && left <= 120_000 && !warned)
                    {
                        warned = true;
                        tray.ShowBalloonTip(8000, "Ek süren bitmek üzere", "2 dakika içinde maçı bitir, sonra eFootball kapanacak.", ToolTipIcon.Warning);
                    }
                    return;
                }
                FlushFun();
                Win.Kill(exe);
                Store.Log(Store.Balance < 0 ? $"Ek süre bitti, {exe} kapatıldı (borç {Store.BalanceText()})" : $"Süre bitti, {exe} kapatıldı");
                _ = Store.SyncAsync();
                tray.ShowBalloonTip(8000, "Süren bitti", "Çalışarak yeniden süre kazanabilirsin.", ToolTipIcon.Info);
                ShowMain();
            }
        }
        else FlushFun();
    }

    void FlushFun()
    {
        if (funSec > 0)
        {
            Store.Balance = Store.Balance - funSec;
            funSec = 0;
        }
        if (Store.Balance > 0) funExe = "";
    }

    bool GraceOk(string exe, long now)
    {
        if (!exe.Replace(" ", "").Contains("efootball")) return false;
        if (Store.Long("graceUntil") > now) return true;
        if (Store.Bool("graceUsed")) return false;
        Store.SetBool("graceUsed", true);
        Store.SetLong("graceUntil", now + 10 * 60_000L);
        warned = false;
        Store.Log("Süre bitti, eFootball için 10 dk ek süre başladı");
        _ = Store.SyncAsync();
        tray.ShowBalloonTip(10000, "Telefon ve bilgisayar süren bitti", "eFootball için 10 dakika ek süren var. Bu süre eksiye yazılır.", ToolTipIcon.Warning);
        return true;
    }
}

/// <summary>Tam ekran odak penceresi.</summary>
public class FocusForm : Form
{
    readonly MainForm owner;
    readonly Label subject = C.L("", 26, C.TEXT, true, 900);
    readonly Label sub = C.L("", 13, C.MUTED, false, 900);
    readonly Label time = C.L("00:00", 72, C.TEXT, true, 900);
    readonly Label info = C.L("", 12, C.SOFT, false, 900);
    readonly FlowLayoutPanel buttons = new() { AutoSize = true, FlowDirection = FlowDirection.TopDown, WrapContents = false, BackColor = C.BG };
    readonly System.Windows.Forms.Timer t = new() { Interval = 1000 };
    string mode = "";

    public FocusForm(MainForm owner)
    {
        this.owner = owner;
        FormBorderStyle = FormBorderStyle.None;
        WindowState = FormWindowState.Maximized;
        TopMost = true;
        ShowInTaskbar = false;
        BackColor = C.BG;
        var col = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoSize = true, BackColor = C.BG };
        col.Controls.Add(C.L("Odak modu  ·  telefon ve bilgisayar kilitli", 11, C.LIME, true, 900));
        col.Controls.Add(subject);
        col.Controls.Add(sub);
        col.Controls.Add(time);
        col.Controls.Add(info);
        col.Controls.Add(buttons);
        Controls.Add(col);
        Resize += (_, _) => col.Location = new Point(Math.Max(20, (ClientSize.Width - col.Width) / 2), Math.Max(20, (ClientSize.Height - col.Height) / 2));
        Shown += (_, _) => { Tick(); col.Location = new Point(Math.Max(20, (ClientSize.Width - col.Width) / 2), Math.Max(20, (ClientSize.Height - col.Height) / 2)); };
        t.Tick += (_, _) => Tick();
        t.Start();
    }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        if (e.CloseReason == CloseReason.UserClosing && Store.Bool("inFocus")) { e.Cancel = true; return; }
        t.Stop();
        base.OnFormClosing(e);
    }

    public void Front()
    {
        if (WindowState != FormWindowState.Maximized) WindowState = FormWindowState.Maximized;
        TopMost = true;
        Activate();
        Win.SetForegroundWindow(Handle);
    }

    (string kind, string title, string subt, long total) Info()
    {
        if (Store.Str("fKind") == "ilerlet") return ("ilerlet", "ilerlet.com dersi", "Tarayıcı açık, diğer programlar kapalı", 140 * 60_000L);
        var day = Plan.Day(Store.Str("fDate", Plan.Today));
        var arr = day?["b"]?.AsArray();
        var idx = Store.Int("fIdx", -1);
        if (arr == null || idx < 0 || idx >= arr.Count) return ("tekrar", "Odak", "", 25 * 60_000L);
        var b = arr[idx]!.AsObject();
        var title = Plan.Title(b, day);
        var parts = title.Split(" · ", 2);
        return ((string)b["k"] ?? "tekrar", Plan.Short((string)b["s"] ?? ""), parts.Length > 1 ? parts[1] : "", ((int?)b["m"] ?? 25) * 60_000L);
    }

    void Tick()
    {
        var (kind, title, subt, total) = Info();
        var mins = (int)(total / 60_000L);
        subject.Text = title;
        sub.Text = subt;
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var paused = Store.Long("fPause");
        var left = paused > 0 ? paused : Store.Long("fEnd") - now;
        string m;
        if (left > 0 || paused > 0)
        {
            var s = Math.Max(0, left / 1000);
            time.Text = $"{s / 60:00}:{s % 60:00}";
            info.Text = $"Bitirince +{Plan.RewardMin(kind, mins)} dk süre ve +{Plan.RewardXp(kind)} XP. " + (paused > 0 ? "Yemek molasındasın." : "");
            m = paused > 0 ? "paused" : "run";
        }
        else
        {
            time.Text = "Bitti";
            info.Text = $"+{Plan.RewardMin(kind, mins)} dk süre ve +{Plan.RewardXp(kind)} XP kazandın. Bu konu nasıldı?";
            m = kind == "mini" || kind == "ilerlet" ? "done-simple" : "done";
        }
        if (m == mode) return;
        mode = m;
        buttons.Controls.Clear();
        switch (m)
        {
            case "run":
                buttons.Controls.Add(C.B("Yemek molası", C.BG, C.TEXT, (_, _) =>
                {
                    var l = Math.Max(1000, Store.Long("fEnd") - DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
                    Store.SetLong("fPause", l);
                    Store.SetLong("fEnd", 0);
                    Store.Log("Yemek molası verildi");
                    _ = Store.SyncAsync();
                    Tick();
                }, 420));
                buttons.Controls.Add(C.B("Erken çık (veli şifresi, 20 XP düşer)", C.BG, C.MUTED, (_, _) => EarlyExit(), 420));
                break;
            case "paused":
                buttons.Controls.Add(C.B("Devam et", C.LIME, C.BG, (_, _) =>
                {
                    Store.SetLong("fEnd", DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() + Store.Long("fPause"));
                    Store.SetLong("fPause", 0);
                    _ = Store.SyncAsync();
                    Tick();
                }, 420));
                buttons.Controls.Add(C.B("Erken çık (veli şifresi, 20 XP düşer)", C.BG, C.MUTED, (_, _) => EarlyExit(), 420));
                break;
            case "done":
                buttons.Controls.Add(C.B("Anladım", C.TEXT, C.BG, (_, _) => Finish(false), 420));
                buttons.Controls.Add(C.B("Zorlandım", ColorTranslator.FromHtml("#3A2418"), C.ORANGE, (_, _) => Finish(true), 420));
                break;
            default:
                buttons.Controls.Add(C.B("Tamam", C.LIME, C.BG, (_, _) => Finish(false), 420));
                break;
        }
    }

    void EarlyExit()
    {
        TopMost = false;
        var ok = Pin.Ask(this);
        TopMost = true;
        if (!ok) return;
        Store.SetBool("inFocus", false);
        Store.SetLong("fEnd", 0);
        Store.SetLong("fPause", 0);
        Store.Add("xp", "i", -20);
        Store.Log("Odak veli şifresiyle erken bitirildi");
        _ = Store.SyncAsync();
        Close();
    }

    void Finish(bool hard)
    {
        Plan.Complete(hard);
        Close();
    }
}

/// <summary>Veli ayarları: oyunlar, izinli programlar, bonus, kayıtlar.</summary>
public class ParentForm : Form
{
    public ParentForm()
    {
        Text = "Veli paneli";
        Width = 520;
        Height = 760;
        BackColor = C.BG;
        ForeColor = C.TEXT;
        StartPosition = FormStartPosition.CenterParent;
        var p = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoScroll = true, Padding = new Padding(20) };
        Controls.Add(p);

        p.Controls.Add(C.L("Oyunlar (sadece kazanılmış süreyle açılır)", 12, C.TEXT, true, 450));
        p.Controls.Add(C.L("Her satıra bir program adı yaz, ör. eFootball.exe, steam.exe, RobloxPlayerBeta.exe", 9, C.MUTED, false, 450));
        var fun = new TextBox { Multiline = true, Width = 450, Height = 110, Font = C.F(10), ScrollBars = ScrollBars.Vertical, Text = Store.Str("fun_win").Replace("\n", "\r\n") };
        p.Controls.Add(fun);
        p.Controls.Add(C.B("Şu an açık programlardan ekle", C.BG, C.TEXT, (_, _) =>
        {
            var names = Process.GetProcesses().Where(x => { try { return x.MainWindowHandle != IntPtr.Zero && x.Id != Environment.ProcessId; } catch { return false; } })
                .Select(x => x.ProcessName + ".exe").Distinct().OrderBy(x => x).ToArray();
            var f = new Form { Text = "Açık programlar", Width = 360, Height = 460, StartPosition = FormStartPosition.CenterParent };
            var list = new CheckedListBox { Dock = DockStyle.Fill, CheckOnClick = true };
            list.Items.AddRange(names);
            var add = new Button { Text = "Ekle", Dock = DockStyle.Bottom, Height = 40 };
            add.Click += (_, _) =>
            {
                foreach (var it in list.CheckedItems) fun.AppendText((fun.Text.Length > 0 && !fun.Text.EndsWith("\n") ? "\r\n" : "") + it + "\r\n");
                f.Close();
            };
            f.Controls.Add(list);
            f.Controls.Add(add);
            f.ShowDialog(this);
        }, 450));

        p.Controls.Add(C.L("Odakta açık kalacak programlar", 12, C.TEXT, true, 450));
        p.Controls.Add(C.L("Ör. WINWORD.exe, Acrobat.exe. Hesap makinesi her zaman açık.", 9, C.MUTED, false, 450));
        var allow = new TextBox { Multiline = true, Width = 450, Height = 80, Font = C.F(10), ScrollBars = ScrollBars.Vertical, Text = Store.Str("allow_win").Replace("\n", "\r\n") };
        p.Controls.Add(allow);

        p.Controls.Add(C.B("Kaydet", C.LIME, C.BG, (_, _) =>
        {
            Store.SetStr("fun_win", fun.Text.Replace("\r", "").Trim());
            Store.SetStr("allow_win", allow.Text.Replace("\r", "").Trim());
            Store.Log("Bilgisayar program listeleri güncellendi");
            _ = Store.SyncAsync();
            Close();
        }, 450));
        p.Controls.Add(C.B("Bonus süre ver (+15 dk)", C.BG, C.TEXT, (_, _) =>
        {
            Store.Balance = Store.Balance + 900;
            Store.Log("Veli 15 dk bonus verdi");
            _ = Store.SyncAsync();
            MessageBox.Show(this, "15 dakika eklendi.", "Odak");
        }, 450));
        p.Controls.Add(C.B("Eşleme ayarlarını sıfırla", C.BG, C.MUTED, (_, _) =>
        {
            Store.Url = "";
            Store.Key = "";
            Store.SaveConfig();
            MessageBox.Show(this, "Odak'ı yeniden açınca eşleme ekranı gelecek.", "Odak");
        }, 450));

        p.Controls.Add(C.L("Son olaylar", 12, C.TEXT, true, 450));
        try
        {
            var logs = JsonNode.Parse(Store.Str("log", "[]"))!.AsArray();
            foreach (var l in logs.Take(25))
                p.Controls.Add(C.L($"{(string)l!["t"]}   {(string)l["x"]}", 9, C.SOFT, false, 450));
        }
        catch { }
    }
}
