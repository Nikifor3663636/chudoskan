using System.Diagnostics;
using System.Drawing.Drawing2D;
using ChudoScan.Print.Core;

namespace ChudoScan.Print;

/// <summary>Вікно «ЧудоСкан Друк»: стан, вкладки «Друк» і «Співробітники», дії внизу; значок у треї.</summary>
public sealed class MainForm : Form
{
    private readonly CancellationTokenSource _updateStop = new();
    private DateTime _nextCheck = DateTime.UtcNow.AddMinutes(1);
    private PrintUpdate? _pending;
    private bool _checking;

    private void UpdateNotice(string message)
    {
        Log.Info(message);
        if (Visible) Say(message);
        else _tray.ShowBalloonTip(5000, "ЧудоСкан Друк", message, ToolTipIcon.Info);
    }

    private async Task CheckUpdatesAsync(bool manual)
    {
        if (_checking || _exiting || IsDisposed) return;
        if (!manual && DateTime.UtcNow < _nextCheck) return;
        _checking = true;
        try
        {
            if (_pending == null)
            {
                if (manual) UpdateNotice("Перевіряю оновлення…");
                var token = _updateStop.Token;
                _pending = await Task.Run(() => AutoUpdate.DownloadAsync(token), token);
                if (token.IsCancellationRequested || IsDisposed) return;
                if (_pending == null)
                {
                    _nextCheck = DateTime.UtcNow.AddHours(6);
                    if (manual) UpdateNotice("Встановлено актуальну версію.");
                    return;
                }
                UpdateNotice($"Оновлення {_pending.Version} готове. Програма перезапуститься після друку.");
                _nextCheck = DateTime.UtcNow.AddSeconds(15);
                return;
            }
            var update = _pending;
            if (_agent.TryInstall(() => AutoUpdate.Install(update))) ExitApp();
            else if (manual) UpdateNotice("Чекаю завершення друку.");
        }
        catch (Exception e)
        {
            if (IsDisposed || _exiting) return;
            _pending = null;
            _nextCheck = DateTime.UtcNow.AddMinutes(30);
            Log.Error("Оновлення", e);
            if (manual) UpdateNotice("Не вдалося оновити. Повторю спробу через 30 хвилин.");
        }
        finally { _checking = false; }
    }
    private readonly AgentService _agent;
    private readonly NotifyIcon _tray = new();
    private readonly System.Windows.Forms.Timer _tick = new() { Interval = 30_000 };
    private readonly StatusMark _mark = new();
    private readonly Label _status = Copy("", Ui.Heading);
    private readonly Label _note = Copy("", Ui.Body, Ui.Muted);
    private readonly CodeDigits _code = new();
    private readonly Stat _queue = new("У черзі");
    private readonly Stat _printed = new("Надруковано сьогодні");
    private readonly TableLayoutPanel _totals = Columns(2);
    private readonly Label _printersNote = Copy("", Ui.Small, Ui.Muted);
    private readonly Card _printers = new() { Padding = new Padding(18, 4, 18, 4) };
    private readonly Label _staffNote = Copy("", Ui.Small, Ui.Muted);
    private readonly Card _staff = new() { Padding = new Padding(18, 4, 18, 4) };
    private readonly TabButton _printTab = new("Друк");
    private readonly TabButton _staffTab = new("Співробітники");
    private readonly TableLayoutPanel _printPage = Stack();
    private readonly TableLayoutPanel _staffPage = Stack();
    private readonly Panel _scroll = new() { Dock = DockStyle.Fill, AutoScroll = true };
    private readonly Label _message = Copy("", Ui.Small, Ui.Muted);
    private readonly PillButton _disconnect = new("Відключити від магазину", quiet: true) { TextColor = Ui.Red };
    private readonly Bitmap _logo = LoadLogo();
    private IReadOnlyList<GodexPrinter>? _shownPrinters;
    private string? _shownPaper;
    private ShopStaff? _shownStaff;
    private bool _staffShown;
    private OverallState? _shownState;
    private bool _exiting;

    public MainForm(AgentService agent)
    {
        _agent = agent;
        Text = "ЧудоСкан Друк";
        // Логотип програми (ApplicationIcon) — у заголовку вікна й на панелі задач; значок у треї показує стан.
        Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        SuspendLayout();
        AutoScaleDimensions = new SizeF(96, 96);
        AutoScaleMode = AutoScaleMode.Dpi;
        ClientSize = new Size(640, 700);
        MinimumSize = new Size(520, 480);
        StartPosition = FormStartPosition.CenterScreen;
        Font = Ui.Body;
        BackColor = Ui.Page;
        ForeColor = Ui.Ink;

        // Шапка: логотип і назва.
        var header = Columns(2, first: SizeType.AutoSize);
        header.Margin = new Padding(0, 0, 0, 16);
        header.Controls.Add(new PictureBox { Image = _logo, SizeMode = PictureBoxSizeMode.Zoom, Size = new Size(132, 36), AccessibleName = "Чудо Острів", Margin = new Padding(0, 0, 14, 0) }, 0, 0);
        var heading = Copy("Друк цінників та етикеток", Ui.Heading);
        heading.Anchor = AnchorStyles.Left;
        header.Controls.Add(heading, 1, 0);

        // Стан: знак ліворуч, текст праворуч; під час підключення — код.
        var state = Columns(2, first: SizeType.AutoSize);
        var words = Stack();
        AddRow(words, _status);
        _note.Margin = new Padding(1, 0, 0, 2);
        AddRow(words, _note);
        AddRow(words, _code);
        words.Anchor = AnchorStyles.Left | AnchorStyles.Right;
        words.Dock = DockStyle.None;
        state.Controls.Add(_mark, 0, 0);
        state.Controls.Add(words, 1, 0);

        _totals.Controls.Add(new Card(_queue) { Margin = new Padding(0, 0, 6, 12) }, 0, 0);
        _totals.Controls.Add(new Card(_printed) { Margin = new Padding(6, 0, 0, 12) }, 1, 0);
        AddRow(_printPage, _totals);
        AddRow(_printPage, Section("Принтери", _printersNote));
        AddRow(_printPage, _printers);
        AddRow(_staffPage, Section("Співробітники магазину", _staffNote));
        AddRow(_staffPage, _staff);

        var content = Stack();
        content.Padding = new Padding(24, 20, 24, 8);
        AddRow(content, header);
        AddRow(content, new Card(state));
        AddRow(content, new TabStrip(_printTab, _staffTab));
        AddRow(content, _printPage);
        AddRow(content, _staffPage);
        _scroll.Controls.Add(content);

        // Низ вікна — завжди на місці, список прокручується над ним.
        var actions = new FlowLayoutPanel { AutoSize = true, Dock = DockStyle.Fill, Margin = new Padding(0) };
        actions.Controls.Add(Action(new PillButton("Перевірити зв’язок"), () => { _agent.Retry(); Say("Перевіряю зв’язок…"); return Task.CompletedTask; }));
        actions.Controls.Add(Action(new PillButton("Журнал"), () => { OpenLog(); return Task.CompletedTask; }));
        actions.Controls.Add(Action(_disconnect, DisconnectAsync));
        var footer = Stack();
        footer.Dock = DockStyle.Bottom;
        footer.Padding = new Padding(24, 10, 24, 12);
        _message.Visible = false;
        _message.ForeColor = Ui.Ink;
        _message.Margin = new Padding(0, 0, 0, 8);
        AddRow(footer, _message);
        AddRow(footer, actions);
        var version = Copy($"{_agent.PcName} · версія {AgentService.Version}", Ui.Small, Ui.Muted);
        version.Margin = new Padding(0, 8, 0, 0);
        AddRow(footer, version);
        footer.Paint += (_, e) => { using var pen = new Pen(Ui.Line); e.Graphics.DrawLine(pen, 0, 0, footer.Width, 0); };

        Controls.Add(_scroll);
        Controls.Add(footer);
        _printTab.CheckedChanged += (_, _) => ShowTab();
        _staffTab.CheckedChanged += (_, _) => ShowTab();
        _printTab.Checked = true;
        ShowTab();
        ResumeLayout(true);

        _tray.Text = "ЧудоСкан Друк";
        _tray.Visible = true;
        _tray.MouseClick += (_, e) => { if (e.Button == MouseButtons.Left) ShowWindow(); };
        var menu = new ContextMenuStrip();
        menu.Items.Add("Відкрити", null, (_, _) => ShowWindow());
        menu.Items.Add("Тест принтера", null, (_, _) => { ShowWindow(); _printTab.Checked = true; });
        menu.Items.Add("Перевірити оновлення", null, async (_, _) => await CheckUpdatesAsync(true));
        menu.Items.Add("Журнал", null, (_, _) => OpenLog());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Вийти", null, (_, _) => ExitApp());
        _tray.ContextMenuStrip = menu;

        _agent.StatusChanged += s => { if (IsHandleCreated) BeginInvoke(() => Render(s)); };
        _tick.Tick += (_, _) => Render(_agent.Status);
        _tick.Tick += async (_, _) => await CheckUpdatesAsync(false);
        _tick.Start();
        Render(_agent.Status);
    }

    /// <summary>Хрестик ховає вікно; програма працює у треї.</summary>
    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        if (!_exiting && e.CloseReason == CloseReason.UserClosing)
        {
            e.Cancel = true;
            Hide();
            return;
        }
        _tray.Visible = false;
        base.OnFormClosing(e);
    }

    public void ShowWindow()
    {
        Show();
        if (WindowState == FormWindowState.Minimized) WindowState = FormWindowState.Normal;
        Activate();
    }

    private void ExitApp()
    {
        _exiting = true;
        _tray.Visible = false;
        Close();
        Application.Exit();
    }

    private void Render(AgentStatus s)
    {
        var (color, tint, title) = s.State switch
        {
            OverallState.Ok => (Ui.Green, Ui.GreenTint, "Працює"),
            OverallState.Warn => (Ui.Amber, Ui.AmberTint, "Працює, але є попередження"),
            OverallState.Pairing => (Ui.Blue, Ui.BlueTint, "Підключіть комп'ютер"),
            OverallState.Error => (Ui.Red, Ui.RedTint, "Потрібна увага"),
            _ => (Ui.Muted, Ui.Soft, "Немає зв'язку"),
        };
        _mark.Set(s.State, color, tint);
        _status.ForeColor = color;
        _status.Text = title;
        var pairing = s.State == OverallState.Pairing && s.Code != null;
        _code.Visible = pairing;
        _code.Text = pairing ? s.Code! : "";
        if (pairing)
        {
            var left = s.CodeExpires is { } exp ? PairingCode.MinutesLeft(exp, AgentService.Clock.Now()) : 0;
            _note.Text = $"Введіть код у застосунку: «Профіль → Принтери → Підключити комп'ютер». Дійсний ще {left} хв.";
        }
        else
        {
            _note.Text = s.State switch
            {
                OverallState.Ok when s.ShopId != null => s.Staff is { Address.Length: > 0 } shop ? $"Магазин: {shop.Address}" : $"Магазин: {s.ShopId}",
                OverallState.Offline => "Перевірте інтернет — програма підключиться сама.",
                _ => s.Text,
            };
        }
        ShowPrinters(s);
        ShowStaff(s);
        _queue.Set(s.Queue);
        _printed.Set(s.PrintedToday);
        _totals.Visible = s.Paired;
        _disconnect.Visible = s.Paired;

        _tray.Icon?.Dispose();
        _tray.Icon = DrawIcon(color);
        _tray.Text = Truncate($"ЧудоСкан Друк — {title}", 63);
        if (s.State == OverallState.Error && _shownState != OverallState.Error)
            _tray.ShowBalloonTip(5000, "ЧудоСкан Друк: потрібна увага", s.Text, ToolTipIcon.Warning);
        _shownState = s.State;
    }

    private void ShowTab()
    {
        _printPage.Visible = _printTab.Checked;
        _staffPage.Visible = _staffTab.Checked;
        _scroll.AutoScrollPosition = Point.Empty;
    }

    /// <summary>Рядки перебудовуємо лише коли щось змінилось — інакше блимало б і губився б фокус.</summary>
    private void ShowPrinters(AgentStatus s)
    {
        _printersNote.Text = s.Printers.Count == 0 ? "Підключіть принтер до цього комп'ютера й додайте його у Windows."
            : s.Printers.Count(p => p.Kind == "a4") > 1 ? "На основний ідуть цінники й списки A4 від усіх співробітників."
            : "Ці принтери бачать телефони всіх співробітників магазину.";
        if (_shownPrinters != null && _shownPaper == s.Paper && _shownPrinters.SequenceEqual(s.Printers)) return;
        (_shownPrinters, _shownPaper) = (s.Printers, s.Paper);
        _printers.Visible = s.Printers.Count > 0;
        _printers.SetRows(s.Printers.Select((p, i) => new PrinterRow(p, p.Name == s.Paper, i < s.Printers.Count - 1,
            async name => await RunAsync(async () => { Say("Друкую тест…"); Say(await _agent.TestPrinterAsync(name)); }),
            async name => await RunAsync(() => { _agent.SelectPaper(name); Say($"Папір A4 друкує «{Printers.Title(name)}»."); return Task.CompletedTask; }))));
    }

    private void ShowStaff(AgentStatus s)
    {
        var people = s.Staff?.People ?? [];
        var waiting = people.Count(p => !p.Approved);
        _staffTab.Text = people.Count > 0 ? $"Співробітники · {people.Count}" : "Співробітники";
        _staffNote.Text = !s.Paired ? "Спершу підключіть комп'ютер до магазину."
            : s.Staff is null ? "Список ще не завантажено."
            : people.Count == 0 ? "У магазині ще ніхто не зареєструвався."
            : "Нові співробітники з'являються тут самі протягом хвилини."
              + (waiting > 0 ? $" Очікують: {waiting}." : "");
        if (_staffShown && ReferenceEquals(_shownStaff, s.Staff)) return;
        var same = _staffShown && _shownStaff != null && s.Staff != null && _shownStaff.People.SequenceEqual(s.Staff.People);
        (_shownStaff, _staffShown) = (s.Staff, true);
        if (same) return;
        _staff.Visible = people.Count > 0;
        var scroll = _scroll.AutoScrollPosition;
        _staff.SetRows(people.Select((p, i) => new StaffRow(p, i < people.Count - 1)));
        _scroll.AutoScrollPosition = new Point(0, -scroll.Y);
    }

    /// <summary>Значок за станом: кольорове коло з літерою «Ч».</summary>
    public static Icon DrawIcon(Color color)
    {
        using var bmp = new Bitmap(32, 32);
        using (var gfx = Graphics.FromImage(bmp))
        {
            gfx.SmoothingMode = SmoothingMode.AntiAlias;
            gfx.TextRenderingHint = System.Drawing.Text.TextRenderingHint.AntiAliasGridFit;
            using var brush = new SolidBrush(color);
            gfx.FillEllipse(brush, 1, 1, 30, 30);
            using var font = new Font("Segoe UI", 15f, FontStyle.Bold, GraphicsUnit.Pixel);
            var size = gfx.MeasureString("Ч", font);
            gfx.DrawString("Ч", font, Brushes.White, (32 - size.Width) / 2, (32 - size.Height) / 2);
        }
        var h = bmp.GetHicon();
        using var tmp = Icon.FromHandle(h);
        var icon = (Icon)tmp.Clone();
        DestroyIcon(h);
        return icon;
    }

    [System.Runtime.InteropServices.DllImport("user32.dll")]
    private static extern bool DestroyIcon(IntPtr handle);

    private async Task DisconnectAsync()
    {
        var ok = MessageBox.Show(this, "Відключити цей комп'ютер від магазину? Друк через його принтери зупиниться, з'явиться новий код.",
            "ЧудоСкан Друк", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
        if (ok != DialogResult.Yes) return;
        await RunAsync(async () => { await _agent.DisconnectAsync(); Say("Комп'ютер відключено від магазину."); });
    }

    private static Bitmap LoadLogo()
    {
        using var stream = typeof(MainForm).Assembly.GetManifestResourceStream("ChudoScan.Print.BrandLogo.png")!;
        using var image = Image.FromStream(stream);
        return new Bitmap(image);
    }

    private static Label Copy(string text, Font font, Color? color = null) =>
        new() { Text = text, AutoSize = true, Font = font, ForeColor = color ?? Ui.Ink, Margin = new Padding(0, 0, 0, 2) };

    private static TableLayoutPanel Stack()
    {
        var stack = new TableLayoutPanel { AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink, ColumnCount = 1, Dock = DockStyle.Top, Margin = new Padding(0) };
        stack.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        return stack;
    }

    /// <summary>Один рядок із колонок; <paramref name="first"/> = AutoSize — перша за вмістом, решта на всю ширину.</summary>
    private static TableLayoutPanel Columns(int count, SizeType first = SizeType.Percent)
    {
        var row = new TableLayoutPanel { AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink, ColumnCount = count, RowCount = 1, Dock = DockStyle.Fill, Margin = new Padding(0), BackColor = Color.Transparent };
        for (var i = 0; i < count; i++) row.ColumnStyles.Add(i == 0 && first == SizeType.AutoSize ? new ColumnStyle(SizeType.AutoSize) : new ColumnStyle(SizeType.Percent, 100f / count));
        return row;
    }

    private static TableLayoutPanel Section(string title, Label note)
    {
        var section = Stack();
        section.Dock = DockStyle.Fill;
        section.Margin = new Padding(2, 4, 0, 10);
        AddRow(section, Copy(title, Ui.Heading));
        note.Margin = new Padding(2, 0, 0, 0); // рівно під заголовком
        AddRow(section, note);
        return section;
    }

    private static void AddRow(TableLayoutPanel stack, Control control)
    {
        stack.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        if (control is TableLayoutPanel) control.Dock = DockStyle.Fill;
        stack.Controls.Add(control, 0, stack.RowCount++);
    }

    private PillButton Action(PillButton button, Func<Task> action)
    {
        button.Click += async (_, _) => await RunAsync(action);
        return button;
    }

    private async Task RunAsync(Func<Task> action)
    {
        try
        {
            await action();
        }
        catch (Exception e)
        {
            Log.Error("Дія з вікна", e);
            Say(e.Message);
        }
    }

    private void Say(string text)
    {
        _message.Text = text;
        _message.Visible = true;
    }

    private static void OpenLog()
    {
        Directory.CreateDirectory(AppPaths.Logs);
        Process.Start(new ProcessStartInfo { FileName = File.Exists(Log.Current) ? Log.Current : AppPaths.Logs, UseShellExecute = true });
    }

    private static string Truncate(string s, int max) => s.Length <= max ? s : s[..max];

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _updateStop.Cancel();
            _tick.Dispose();
            _logo.Dispose();
            _tray.Icon?.Dispose();
            _tray.Dispose();
        }
        base.Dispose(disposing);
    }
}
