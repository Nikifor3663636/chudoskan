using System.Diagnostics;
using System.Drawing.Drawing2D;
using ChudoScan.Print.Core;

namespace ChudoScan.Print;

/// <summary>Вікно «ЧудоСкан Друк»: смуга стану, Godex, черга, дії; значок у треї.</summary>
public sealed class MainForm : Form
{
    private static readonly Color Background = Color.FromArgb(247, 245, 242);
    private static readonly Color Ink = Color.FromArgb(28, 28, 31);
    private static readonly Color Muted = Color.FromArgb(84, 91, 103);
    private static readonly Color Line = Color.FromArgb(231, 225, 218);
    private static readonly Color Orange = Color.FromArgb(255, 117, 0);
    private static readonly Color Green = Color.FromArgb(30, 127, 71);
    private static readonly Color Blue = Color.FromArgb(31, 91, 194);
    private static readonly Color Red = Color.FromArgb(180, 38, 32);
    private static readonly Color Amber = Color.FromArgb(143, 86, 0);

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
    private readonly Label _status = Copy("", 13, FontStyle.Bold);
    private readonly Label _code = Copy("", 32, FontStyle.Bold);
    private readonly Label _note = Copy("", color: Muted);
    private readonly Label _printer = Copy("", 14, FontStyle.Bold);
    private readonly Label _printerState = Copy("", color: Muted);
    private readonly ComboBox _paper = new() { DropDownStyle = ComboBoxStyle.DropDownList, Dock = DockStyle.Top, AccessibleName = "Принтер для паперу A4" };
    private readonly TableLayoutPanel _printPage = Stack();
    private readonly TableLayoutPanel _staffPage = Stack();
    private readonly Label _staffTitle = Copy("Співробітники", 14, FontStyle.Bold);
    private readonly Label _staffNote = Copy("", color: Muted);
    private readonly ListView _staff = new()
    {
        View = View.Details, FullRowSelect = true, HeaderStyle = ColumnHeaderStyle.Nonclickable, BorderStyle = BorderStyle.None,
        Dock = DockStyle.Top, Height = 330, MultiSelect = false, ShowItemToolTips = true, AccessibleName = "Співробітники магазину",
    };
    private Button _printTab = null!, _staffTab = null!;
    private ShopStaff? _shownStaff;
    private bool _filling;
    private readonly ComboBox _printers = new() { DropDownStyle = ComboBoxStyle.DropDownList, Dock = DockStyle.Top };
    private readonly Label _queue = Copy("0", 20, FontStyle.Bold);
    private readonly Label _printed = Copy("0", 20, FontStyle.Bold);
    private readonly Label _message = Copy("", color: Muted);
    private readonly TableLayoutPanel _totals = new() { AutoSize = true, ColumnCount = 2, Dock = DockStyle.Fill, Margin = new Padding(0, 0, 0, 12) };
    private readonly LinkLabel _disconnect = new() { Text = "Відключити від магазину", AutoSize = true };
    private readonly Bitmap _logo = LoadLogo();
    private OverallState? _shownState;
    private bool _exiting;

    public MainForm(AgentService agent)
    {
        _agent = agent;
        Text = "ЧудоСкан Друк";
        // Логотип програми (ApplicationIcon) — у заголовку вікна й на панелі задач; значок у треї показує стан.
        Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        ClientSize = new Size(560, 640);
        MinimumSize = new Size(460, 480);
        StartPosition = FormStartPosition.CenterScreen;
        AutoScaleMode = AutoScaleMode.Dpi;
        Font = new Font("Segoe UI", 10f);
        BackColor = Background;
        ForeColor = Ink;
        AutoScroll = true;

        var content = Stack();
        content.Padding = new Padding(24, 18, 24, 20);
        var header = new FlowLayoutPanel { AutoSize = true, Dock = DockStyle.Fill, WrapContents = false, Margin = new Padding(0, 0, 0, 14) };
        header.Controls.Add(new PictureBox { Image = _logo, SizeMode = PictureBoxSizeMode.Zoom, Size = new Size(132, 36), AccessibleName = "Чудо Острів", Margin = new Padding(0, 0, 12, 0) });
        var heading = Copy("Друк цінників та етикеток", 16, FontStyle.Bold);
        heading.Margin = new Padding(0, 6, 0, 0);
        header.Controls.Add(heading);
        AddRow(content, header);

        AddRow(content, Card(_status, _code, _note));

        var tabs = new FlowLayoutPanel { AutoSize = true, Dock = DockStyle.Fill, WrapContents = false, Margin = new Padding(0, 0, 0, 4) };
        _printTab = ActionButton("Друк", () => { ShowTab(false); return Task.CompletedTask; });
        _staffTab = ActionButton("Співробітники", () => { ShowTab(true); return Task.CompletedTask; });
        tabs.Controls.Add(_printTab);
        tabs.Controls.Add(_staffTab);
        AddRow(content, tabs);
        _printPage.Dock = _staffPage.Dock = DockStyle.Fill;
        AddRow(content, _printPage);
        AddRow(content, _staffPage);

        AddRow(_printPage, Card(Copy("Друк на папір A4", 14, FontStyle.Bold), _paper,
            Copy("Цей принтер отримає цінники й списки A4 від усіх співробітників магазину.", color: Muted)));
        _paper.SelectionChangeCommitted += async (_, _) => await RunAsync(() =>
        {
            if (_paper.SelectedItem is PaperOption p) { _agent.SelectPaper(p.Name); Say($"Папір A4 друкує «{p.Name}»."); }
            return Task.CompletedTask;
        });
        AddRow(_printPage, Card(_printer, _printers, _printerState));

        _staff.Columns.Add("Співробітник", 190);
        _staff.Columns.Add("Посада", 110);
        _staff.Columns.Add("Доступ", 90);
        _staff.Columns.Add("Останній друк", 90);
        _staff.SizeChanged += (_, _) => FitStaff();
        AddRow(_staffPage, Card(_staffTitle, _staffNote, _staff));
        _printers.SelectedIndexChanged += (_, _) => ShowPrinter();

        _totals.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
        _totals.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
        var queueCard = Card(_queue, Copy("У черзі", color: Muted));
        queueCard.Margin = new Padding(0, 0, 6, 0);
        var printedCard = Card(_printed, Copy("Надруковано сьогодні", color: Muted));
        printedCard.Margin = new Padding(6, 0, 0, 0);
        _totals.Controls.Add(queueCard, 0, 0);
        _totals.Controls.Add(printedCard, 1, 0);
        AddRow(_printPage, _totals);

        var actions = new FlowLayoutPanel { AutoSize = true, Dock = DockStyle.Fill, WrapContents = true, Margin = new Padding(0) };
        actions.Controls.Add(ActionButton("Тест вибраного принтера", async () =>
        {
            if (_printers.SelectedItem is QueueOption queue) Say(await _agent.TestPrinterAsync(queue.Printer.Name));
            else Say("Виберіть принтер Windows.");
        }, primary: true));
        actions.Controls.Add(ActionButton("Перевірити зв’язок", () => { _agent.Retry(); Say("Перевіряю…"); return Task.CompletedTask; }));
        actions.Controls.Add(ActionButton("Журнал", () => { OpenLog(); return Task.CompletedTask; }));
        AddRow(_printPage, actions);
        _message.Visible = false;
        AddRow(content, _message);

        _disconnect.LinkColor = Red;
        _disconnect.ActiveLinkColor = Red;
        _disconnect.Margin = new Padding(0, 8, 0, 8);
        _disconnect.LinkClicked += async (_, _) => await DisconnectAsync();
        AddRow(content, _disconnect);
        AddRow(content, Copy($"{_agent.PcName} · версія {AgentService.Version}", 9, color: Muted));
        Controls.Add(content);

        ShowTab(false);

        _tray.Text = "ЧудоСкан Друк";
        _tray.Visible = true;
        _tray.MouseClick += (_, e) => { if (e.Button == MouseButtons.Left) ShowWindow(); };
        var menu = new ContextMenuStrip();
        menu.Items.Add("Відкрити", null, (_, _) => ShowWindow());
        menu.Items.Add("Тест вибраного принтера", null, async (_, _) => await RunAsync(async () =>
        {
            if (_printers.SelectedItem is QueueOption queue) Say(await _agent.TestPrinterAsync(queue.Printer.Name));
            else Say("Виберіть принтер Windows.");
        }));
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
        var (color, title) = s.State switch
        {
            OverallState.Ok => (Green, "Працює"),
            OverallState.Warn => (Amber, "Працює, але є попередження"),
            OverallState.Pairing => (Blue, "Підключіть комп'ютер"),
            OverallState.Error => (Red, "Потрібна увага"),
            _ => (Muted, "Немає зв'язку"),
        };
        _status.ForeColor = color;
        _status.Text = title;
        if (s.State == OverallState.Pairing && s.Code != null)
        {
            _code.Text = $"{s.Code[..3]} {s.Code[3..]}";
            _code.Visible = true;
            var left = s.CodeExpires is { } exp ? PairingCode.MinutesLeft(exp, AgentService.Clock.Now()) : 0;
            _note.Text = $"Введіть код у застосунку: «Профіль → Принтери → Підключити комп'ютер». Дійсний ще {left} хв.";
        }
        else
        {
            _code.Visible = false;
            _note.Text = s.State switch
            {
                OverallState.Ok => s.ShopId != null ? $"Магазин: {(s.Staff is { Address.Length: > 0 } shop ? shop.Address : s.ShopId)}" : s.Text,
                OverallState.Offline => "Перевірте інтернет — програма підключиться сама.",
                _ => s.Text,
            };
        }
        var selected = (_printers.SelectedItem as QueueOption)?.Printer.Name;
        var options = s.Printers.Select(p => new QueueOption(p)).ToArray();
        if (!_printers.Items.Cast<QueueOption>().SequenceEqual(options))
        {
            _printers.Items.Clear();
            _printers.Items.AddRange(options);
            var index = Array.FindIndex(options, option => option.Printer.Name == selected);
            if (options.Length > 0) _printers.SelectedIndex = Math.Max(index, 0);
        }
        _printer.Text = $"Принтери Windows ({options.Length})";
        ShowPrinter();
        ShowPaper(s);
        ShowStaff(s);
        _queue.Text = s.Queue.ToString("N0");
        _printed.Text = s.PrintedToday.ToString("N0");
        _totals.Visible = s.Paired;
        _disconnect.Visible = s.Paired;

        _tray.Icon?.Dispose();
        _tray.Icon = DrawIcon(color);
        _tray.Text = Truncate($"ЧудоСкан Друк — {title}", 63);
        if (s.State == OverallState.Error && _shownState != OverallState.Error)
            _tray.ShowBalloonTip(5000, "ЧудоСкан Друк: потрібна увага", s.Text, ToolTipIcon.Warning);
        _shownState = s.State;
    }

    private void ShowTab(bool staff)
    {
        _printPage.Visible = !staff;
        _staffPage.Visible = staff;
        foreach (var (tab, on) in new[] { (_printTab, !staff), (_staffTab, staff) })
        {
            tab.BackColor = on ? Orange : Color.White;
            tab.FlatAppearance.BorderColor = on ? Orange : Line;
        }
    }

    private void ShowPaper(AgentStatus s)
    {
        if (_paper.DroppedDown) return;
        var options = s.Printers.Where(p => p.Kind == "a4").Select(p => new PaperOption(p.Name)).ToArray();
        if (!_paper.Items.Cast<PaperOption>().SequenceEqual(options))
        {
            _paper.Items.Clear();
            _paper.Items.AddRange(options);
        }
        _paper.Enabled = options.Length > 0;
        _paper.SelectedIndex = Array.FindIndex(options, p => p.Name == s.Paper);
    }

    private void ShowStaff(AgentStatus s)
    {
        var people = s.Staff?.People ?? [];
        _staffTab.Text = people.Count > 0 ? $"Співробітники ({people.Count})" : "Співробітники";
        _staffNote.Text = !s.Paired ? "Спершу підключіть комп'ютер до магазину."
            : s.Staff is null ? "Список ще не завантажено."
            : people.Count == 0 ? "У магазині ще ніхто не зареєструвався."
            : "Хто зареєструвався в цьому магазині, з'являється тут сам протягом хвилини. Друкувати можна після підтвердження.";
        if (ReferenceEquals(_shownStaff, s.Staff)) return;
        _shownStaff = s.Staff;
        _staff.BeginUpdate();
        _staff.Items.Clear();
        foreach (var p in people)
        {
            var row = new ListViewItem(p.Name) { ForeColor = p.Approved ? Ink : Amber };
            row.SubItems.Add(p.JobTitle);
            row.SubItems.Add(p.Approved ? "Підключено" : "Очікує");
            row.SubItems.Add(p.LastPrint is { } at ? at.ToLocalTime().ToString("dd.MM HH:mm") : "—");
            row.ToolTipText = p.Approved ? $"Завдань друку сьогодні: {p.Today}" : "Адмін магазину ще не підтвердив реєстрацію";
            _staff.Items.Add(row);
        }
        _staff.EndUpdate();
        FitStaff();
    }

    /// <summary>Колонки — на всю ширину списку, без горизонтального прокручування.</summary>
    private void FitStaff()
    {
        if (_filling || _staff.Columns.Count < 4) return;
        _filling = true;
        var width = Math.Max(200, _staff.ClientSize.Width - 4);
        double[] share = [0.38, 0.21, 0.20, 0.21];
        for (var i = 0; i < share.Length; i++) _staff.Columns[i].Width = (int)(width * share[i]);
        _filling = false;
    }

    private sealed record PaperOption(string Name)
    {
        public override string ToString() => Name;
    }

    private void ShowPrinter()
    {
        var printer = (_printers.SelectedItem as QueueOption)?.Printer;
        _printerState.Text = printer is null ? "Перевірте підключення принтера у Windows."
            : printer.Text + (printer.Shared ? " · спільний принтер" : "");
    }

    private sealed record QueueOption(GodexPrinter Printer)
    {
        public override string ToString() => $"{Printer.Name} · {(Printer.Kind == "a4" ? "A4" : "40 × 24 мм")}";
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

    private static Label Copy(string text, float size = 10, FontStyle style = FontStyle.Regular, Color? color = null) =>
        new() { Text = text, AutoSize = true, Font = new Font("Segoe UI", size, style), ForeColor = color ?? Ink, Margin = new Padding(0, 0, 0, 4) };

    private static TableLayoutPanel Stack()
    {
        var stack = new TableLayoutPanel { AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink, ColumnCount = 1, Dock = DockStyle.Top, Margin = new Padding(0) };
        stack.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        return stack;
    }

    private static void AddRow(TableLayoutPanel stack, Control control)
    {
        stack.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        stack.Controls.Add(control, 0, stack.RowCount++);
    }

    private static TableLayoutPanel Card(params Control[] labels)
    {
        var card = Stack();
        card.BackColor = Color.White;
        card.Padding = new Padding(16, 12, 16, 10);
        card.Margin = new Padding(0, 0, 0, 12);
        card.SizeChanged += (_, _) =>
        {
            var width = Math.Max(1, card.ClientSize.Width - card.Padding.Horizontal);
            foreach (var label in labels) label.MaximumSize = new Size(width, 0);
            var diameter = Math.Min(28 * card.DeviceDpi / 96, Math.Min(card.Width, card.Height));
            if (diameter < 2) return;
            using var outline = new GraphicsPath();
            outline.AddArc(0, 0, diameter, diameter, 180, 90);
            outline.AddArc(card.Width - diameter, 0, diameter, diameter, 270, 90);
            outline.AddArc(card.Width - diameter, card.Height - diameter, diameter, diameter, 0, 90);
            outline.AddArc(0, card.Height - diameter, diameter, diameter, 90, 90);
            outline.CloseFigure();
            card.Region = new Region(outline);
        };
        foreach (var label in labels) AddRow(card, label);
        return card;
    }

    private Button ActionButton(string text, Func<Task> action, bool primary = false)
    {
        var button = new Button
        {
            Text = text, AutoSize = true, MinimumSize = new Size(0, 36),
            Padding = new Padding(8, 2, 8, 2), Margin = new Padding(0, 0, 8, 8),
            FlatStyle = FlatStyle.Flat, BackColor = primary ? Orange : Color.White,
            ForeColor = Ink, UseVisualStyleBackColor = false,
        };
        button.FlatAppearance.BorderColor = primary ? Orange : Line;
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
