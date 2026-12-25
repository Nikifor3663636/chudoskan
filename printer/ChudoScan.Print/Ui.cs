using System.ComponentModel;
using System.Drawing.Drawing2D;
using ChudoScan.Print.Core;

namespace ChudoScan.Print;

/// <summary>Кольори й малювання вікна. Розміри — у пікселях за 96 dpi, далі <see cref="Px"/>.</summary>
internal static class Ui
{
    public static readonly Color Page = Color.FromArgb(247, 245, 242);
    public static readonly Color Ink = Color.FromArgb(28, 28, 31);
    public static readonly Color Muted = Color.FromArgb(94, 99, 110);
    public static readonly Color Line = Color.FromArgb(233, 228, 221);
    public static readonly Color Soft = Color.FromArgb(242, 239, 234);
    public static readonly Color Orange = Color.FromArgb(255, 117, 0);
    public static readonly Color OrangeTint = Color.FromArgb(255, 240, 226);
    public static readonly Color OrangeInk = Color.FromArgb(164, 70, 0);
    public static readonly Color Green = Color.FromArgb(30, 127, 71);
    public static readonly Color GreenTint = Color.FromArgb(229, 244, 235);
    public static readonly Color Blue = Color.FromArgb(31, 91, 194);
    public static readonly Color BlueTint = Color.FromArgb(230, 238, 252);
    public static readonly Color Red = Color.FromArgb(180, 38, 32);
    public static readonly Color RedTint = Color.FromArgb(252, 233, 231);
    public static readonly Color Amber = Color.FromArgb(143, 86, 0);
    public static readonly Color AmberTint = Color.FromArgb(255, 243, 217);

    public static readonly Font Body = new("Segoe UI", 10f);
    public static readonly Font Small = new("Segoe UI", 9f);
    public static readonly Font SmallBold = new("Segoe UI Semibold", 9f);
    public static readonly Font Strong = new("Segoe UI Semibold", 10.5f);
    public static readonly Font Heading = new("Segoe UI Semibold", 13f);
    public static readonly Font Number = new("Segoe UI Semibold", 20f);
    public static readonly Font Code = new("Segoe UI Semibold", 26f);

    public const TextFormatFlags OneLine = TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix | TextFormatFlags.NoPadding;

    public static int Px(this Control c, int v) => (int)Math.Round(v * c.DeviceDpi / 96.0);

    public static int Width(string text, Font font) => TextRenderer.MeasureText(text, font, new Size(int.MaxValue, int.MaxValue),
        TextFormatFlags.SingleLine | TextFormatFlags.NoPrefix | TextFormatFlags.NoPadding).Width;

    public static GraphicsPath Round(Rectangle r, int radius)
    {
        var d = Math.Max(1, Math.Min(radius * 2, Math.Min(r.Width, r.Height)));
        var path = new GraphicsPath();
        path.AddArc(r.X, r.Y, d, d, 180, 90);
        path.AddArc(r.Right - d, r.Y, d, d, 270, 90);
        path.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
        path.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
        path.CloseFigure();
        return path;
    }

    public static void Fill(Graphics g, Rectangle r, int radius, Color fill, Color? border = null)
    {
        if (r.Width < 2 || r.Height < 2) return;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        using var path = Round(new Rectangle(r.X, r.Y, r.Width - 1, r.Height - 1), radius);
        using var brush = new SolidBrush(fill);
        g.FillPath(brush, path);
        if (border is not { } b) return;
        using var pen = new Pen(b);
        g.DrawPath(pen, path);
    }

    /// <summary>Мітка-пігулка; повертає її ширину. <paramref name="right"/> — права межа.</summary>
    public static int ChipRight(this Control c, Graphics g, string text, int right, int middle, Color ink, Color tint, bool dot = false)
    {
        var width = ChipWidth(c, text, dot);
        Chip(c, g, text, right - width, middle, ink, tint, dot);
        return width;
    }

    public static int ChipWidth(this Control c, string text, bool dot = false) => Width(text, SmallBold) + c.Px(dot ? 34 : 20);

    public static void Chip(this Control c, Graphics g, string text, int left, int middle, Color ink, Color tint, bool dot = false)
    {
        var h = c.Px(24);
        var r = new Rectangle(left, middle - h / 2, ChipWidth(c, text, dot), h);
        Fill(g, r, h / 2, tint);
        var x = r.X + c.Px(10);
        if (dot)
        {
            using var brush = new SolidBrush(ink);
            var s = c.Px(8);
            g.FillEllipse(brush, x, middle - s / 2f, s, s);
            x += c.Px(14);
        }
        TextRenderer.DrawText(g, text, SmallBold, new Rectangle(x, r.Y, r.Right - x, r.Height), ink, OneLine | TextFormatFlags.VerticalCenter);
    }

    /// <summary>Принтер A4 або рулон етикеток — лініями, без шрифтів значків (у Windows 7 їх немає).</summary>
    public static void PrinterIcon(Graphics g, Rectangle r, bool label, Color color)
    {
        g.SmoothingMode = SmoothingMode.AntiAlias;
        var u = r.Width / 24f;
        using var pen = new Pen(color, 1.8f * u) { LineJoin = LineJoin.Round, StartCap = LineCap.Round, EndCap = LineCap.Round };
        RectangleF Box(float x, float y, float w, float h) => new(r.X + x * u, r.Y + y * u, w * u, h * u);
        void Rect(RectangleF b) => g.DrawRectangle(pen, b.X, b.Y, b.Width, b.Height);
        if (label)
        {
            Rect(Box(3, 6, 18, 12));
            foreach (var (x, w) in new[] { (7f, 1.2f), (10f, 2.2f), (13.5f, 1.2f), (16.5f, 1.6f) })
            {
                using var bar = new Pen(color, w * u);
                g.DrawLine(bar, r.X + x * u, r.Y + 9.5f * u, r.X + x * u, r.Y + 14.5f * u);
            }
            return;
        }
        Rect(Box(7, 3, 10, 5));
        Rect(Box(3, 8, 18, 9));
        using (var paper = new SolidBrush(Color.White)) g.FillRectangle(paper, Box(7, 13, 10, 8));
        Rect(Box(7, 13, 10, 8));
    }
}

/// <summary>Елемент, що малює себе сам і знає свою висоту для будь-якого масштабу екрана.</summary>
internal abstract class Painted : Control
{
    protected Painted()
    {
        SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer |
                 ControlStyles.ResizeRedraw | ControlStyles.SupportsTransparentBackColor, true);
        SetStyle(ControlStyles.Selectable, false);
        AutoSize = true;
        Dock = DockStyle.Fill;
        Margin = new Padding(0);
        BackColor = Color.Transparent;
    }

    protected abstract int LogicalHeight { get; }
    protected virtual int PreferredWidth => this.Px(120);
    public override Size GetPreferredSize(Size proposed) => new(PreferredWidth, this.Px(LogicalHeight));
}

/// <summary>Біла картка з рамкою; вміст — рядки зверху вниз.</summary>
internal sealed class Card : TableLayoutPanel
{
    public Card(params Control[] rows)
    {
        DoubleBuffered = true;
        ResizeRedraw = true;
        AutoSize = true;
        AutoSizeMode = AutoSizeMode.GrowAndShrink;
        ColumnCount = 1;
        ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        Dock = DockStyle.Fill;
        BackColor = Color.White;
        Padding = new Padding(18, 14, 18, 14);
        Margin = new Padding(0, 0, 0, 12);
        SetRows(rows);
    }

    public void SetRows(IEnumerable<Control> rows)
    {
        SuspendLayout();
        var old = Controls.Cast<Control>().ToList();
        Controls.Clear();
        RowStyles.Clear();
        RowCount = 0;
        foreach (var row in rows)
        {
            RowStyles.Add(new RowStyle(SizeType.AutoSize));
            Controls.Add(row, 0, RowCount++);
        }
        foreach (var c in old.Where(c => c.Parent == null)) c.Dispose();
        ResumeLayout(true);
    }

    protected override void OnPaintBackground(PaintEventArgs e)
    {
        e.Graphics.Clear(Ui.Page);
        Ui.Fill(e.Graphics, ClientRectangle, this.Px(16), Color.White, Ui.Line);
    }
}

/// <summary>Кнопка-пігулка: основна (помаранчева), звичайна або тиха.</summary>
internal sealed class PillButton : Button
{
    private readonly bool _primary, _quiet;
    private bool _over, _down;

    public PillButton(string text, bool primary = false, bool quiet = false)
    {
        _primary = primary; _quiet = quiet;
        SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.SupportsTransparentBackColor, true);
        FlatStyle = FlatStyle.Flat;
        BackColor = Color.Transparent;
        AutoSize = true;
        Cursor = Cursors.Hand;
        Font = Ui.SmallBold;
        Margin = new Padding(0, 0, 8, 0);
        Text = text;
    }

    [DesignerSerializationVisibility(DesignerSerializationVisibility.Hidden)]
    public Color TextColor { get; set; } = Ui.Ink;

    public override Size GetPreferredSize(Size proposed) => new(Ui.Width(Text, Font) + this.Px(_quiet ? 20 : 30), this.Px(34));
    protected override void OnMouseEnter(EventArgs e) { _over = true; Invalidate(); base.OnMouseEnter(e); }
    protected override void OnMouseLeave(EventArgs e) { _over = _down = false; Invalidate(); base.OnMouseLeave(e); }
    protected override void OnMouseDown(MouseEventArgs e) { _down = true; Invalidate(); base.OnMouseDown(e); }
    protected override void OnMouseUp(MouseEventArgs e) { _down = false; Invalidate(); base.OnMouseUp(e); }

    protected override void OnPaint(PaintEventArgs e)
    {
        InvokePaintBackground(this, e);
        var fill = _primary ? (_down ? Color.FromArgb(226, 100, 0) : _over ? Color.FromArgb(255, 136, 36) : Ui.Orange)
            : _down ? Ui.Line : _over ? Ui.Soft : _quiet ? Color.Transparent : Color.White;
        var focus = Focused && ShowFocusCues;
        Ui.Fill(e.Graphics, ClientRectangle, Height / 2, fill, focus ? (_primary ? Ui.Ink : Ui.Orange) : _primary || _quiet ? null : Ui.Line);
        TextRenderer.DrawText(e.Graphics, Text, Font, ClientRectangle, Enabled ? TextColor : Ui.Muted,
            Ui.OneLine | TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
    }
}

/// <summary>Перемикач вкладок: сегменти на спільній підкладці.</summary>
internal sealed class TabButton : RadioButton
{
    public TabButton(string text)
    {
        SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.SupportsTransparentBackColor, true);
        BackColor = Color.Transparent;
        AutoSize = true;
        Cursor = Cursors.Hand;
        Font = Ui.Strong;
        Margin = new Padding(0);
        Text = text;
    }

    public override Size GetPreferredSize(Size proposed) => new(Ui.Width(Text, Font) + this.Px(36), this.Px(36));

    protected override void OnPaint(PaintEventArgs e)
    {
        InvokePaintBackground(this, e);
        if (Checked) Ui.Fill(e.Graphics, ClientRectangle, Height / 2, Color.White, Focused && ShowFocusCues ? Ui.Orange : Ui.Line);
        TextRenderer.DrawText(e.Graphics, Text, Font, ClientRectangle, Checked ? Ui.Ink : Ui.Muted,
            Ui.OneLine | TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
    }
}

/// <summary>Підкладка під <see cref="TabButton"/>.</summary>
internal sealed class TabStrip : FlowLayoutPanel
{
    public TabStrip(params Control[] tabs)
    {
        DoubleBuffered = true;
        AutoSize = true;
        AutoSizeMode = AutoSizeMode.GrowAndShrink;
        WrapContents = false;
        Padding = new Padding(4);
        Margin = new Padding(0, 0, 0, 12);
        BackColor = Ui.Soft;
        Controls.AddRange(tabs);
    }

    protected override void OnPaintBackground(PaintEventArgs e)
    {
        e.Graphics.Clear(Ui.Page);
        Ui.Fill(e.Graphics, ClientRectangle, Height / 2, Ui.Soft);
    }
}

/// <summary>Стан програми: кольорове коло зі знаком, заголовок і пояснення в картці.</summary>
internal sealed class StatusMark : Painted
{
    private Color _ink = Ui.Muted, _tint = Ui.Soft;
    private OverallState _state;

    public StatusMark() { Dock = DockStyle.None; Anchor = AnchorStyles.Left | AnchorStyles.Top; Margin = new Padding(0, 0, 14, 0); }
    protected override int LogicalHeight => 44;
    protected override int PreferredWidth => this.Px(44);
    public void Set(OverallState state, Color ink, Color tint) { (_state, _ink, _tint) = (state, ink, tint); Invalidate(); }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        using (var brush = new SolidBrush(_tint)) g.FillEllipse(brush, 0, 0, Width - 1, Height - 1);
        var u = Width / 44f;
        using var pen = new Pen(_ink, 3f * u) { StartCap = LineCap.Round, EndCap = LineCap.Round, LineJoin = LineJoin.Round };
        switch (_state)
        {
            case OverallState.Ok:
                g.DrawLines(pen, [new PointF(14 * u, 22.5f * u), new PointF(20 * u, 28.5f * u), new PointF(30.5f * u, 16.5f * u)]);
                break;
            case OverallState.Pairing:
                g.DrawLine(pen, 22 * u, 14 * u, 22 * u, 30 * u);
                g.DrawLine(pen, 14 * u, 22 * u, 30 * u, 22 * u);
                break;
            case OverallState.Offline:
                g.DrawLine(pen, 16 * u, 16 * u, 28 * u, 28 * u);
                g.DrawLine(pen, 28 * u, 16 * u, 16 * u, 28 * u);
                break;
            default:
                g.DrawLine(pen, 22 * u, 13 * u, 22 * u, 24 * u);
                using (var dot = new SolidBrush(_ink)) g.FillEllipse(dot, 20 * u, 28 * u, 4 * u, 4 * u);
                break;
        }
    }
}

/// <summary>Код підключення: шість цифр в окремих клітинках.</summary>
internal sealed class CodeDigits : Painted
{
    public CodeDigits() => Margin = new Padding(0, 14, 0, 4);
    protected override int LogicalHeight => 60;
    protected override int PreferredWidth => this.Px(320);
    protected override void OnTextChanged(EventArgs e) { AccessibleName = Text; Invalidate(); base.OnTextChanged(e); }

    protected override void OnPaint(PaintEventArgs e)
    {
        int gap = this.Px(8), middle = this.Px(20);
        var w = Math.Min(this.Px(48), (Width - 4 * gap - middle) / 6);
        var x = 0;
        for (var i = 0; i < Text.Length; i++)
        {
            var r = new Rectangle(x, 0, w, Height);
            Ui.Fill(e.Graphics, r, this.Px(12), Ui.BlueTint);
            TextRenderer.DrawText(e.Graphics, Text[i].ToString(), Ui.Code, r, Ui.Blue, TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);
            x += w + (i == 2 ? middle : gap);
        }
    }
}

/// <summary>Число з підписом.</summary>
internal sealed class Stat(string caption) : Painted
{
    private string _value = "0";
    protected override int LogicalHeight => 36;
    public void Set(int value)
    {
        _value = value.ToString("N0");
        AccessibleName = $"{caption}: {_value}";
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        TextRenderer.DrawText(e.Graphics, _value, Ui.Number, ClientRectangle, Ui.Ink, Ui.OneLine | TextFormatFlags.VerticalCenter);
        var x = Ui.Width(_value, Ui.Number) + this.Px(12);
        TextRenderer.DrawText(e.Graphics, caption, Ui.Body, new Rectangle(x, this.Px(3), Width - x, Height - this.Px(3)), Ui.Muted, Ui.OneLine | TextFormatFlags.VerticalCenter);
    }
}

/// <summary>Рядок принтера: значок, назва, стан, «Зробити основним» і «Тест».</summary>
internal sealed class PrinterRow : Painted
{
    private readonly GodexPrinter _p;
    private readonly bool _divider;
    private readonly PillButton _test = new("Тест");
    private readonly PillButton? _main;
    private bool Label => _p.Kind != "a4";

    public PrinterRow(GodexPrinter p, bool main, bool divider, Action<string> test, Action<string> choose)
    {
        _p = p; _divider = divider; IsMain = main;
        AccessibleName = $"{p.Name}, {p.Text}";
        _test.AccessibleName = $"Тест друку: {p.Name}";
        _test.Click += (_, _) => test(p.Name);
        Controls.Add(_test);
        if (!Label && !main)
        {
            _main = new PillButton("Зробити основним", quiet: true) { TextColor = Ui.OrangeInk, AccessibleName = $"Зробити основним для A4: {p.Name}" };
            _main.Click += (_, _) => choose(p.Name);
            Controls.Add(_main);
        }
    }

    private bool IsMain { get; }
    protected override int LogicalHeight => 72;

    protected override void OnLayout(LayoutEventArgs e)
    {
        base.OnLayout(e);
        var right = Width;
        foreach (var b in new[] { _test, _main })
        {
            if (b == null) continue;
            var size = b.GetPreferredSize(Size.Empty);
            b.SetBounds(right - size.Width, (Height - size.Height) / 2, size.Width, size.Height);
            right -= size.Width + this.Px(6);
        }
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        var tile = new Rectangle(0, (Height - this.Px(44)) / 2, this.Px(44), this.Px(44));
        Ui.Fill(g, tile, this.Px(12), IsMain ? Ui.OrangeTint : Ui.Soft);
        var pad = this.Px(10);
        Ui.PrinterIcon(g, Rectangle.Inflate(tile, -pad, -pad), Label, IsMain ? Ui.OrangeInk : Ui.Ink);

        var x = tile.Right + this.Px(14);
        var right = (_main ?? _test).Left - this.Px(10);
        if (IsMain) right -= this.ChipRight(g, "Основний для A4", right, Height / 2, Ui.OrangeInk, Ui.OrangeTint) + this.Px(10);
        TextRenderer.DrawText(g, Printers.Title(_p.Name), Ui.Strong, new Rectangle(x, this.Px(12), right - x, this.Px(24)), Ui.Ink, Ui.OneLine | TextFormatFlags.VerticalCenter);

        var color = _p.State switch { PrinterState.Ok => Ui.Green, PrinterState.Offline => Ui.Muted, _ => Ui.Red };
        var middle = this.Px(48);
        g.SmoothingMode = SmoothingMode.AntiAlias;
        using (var dot = new SolidBrush(color)) g.FillEllipse(dot, x, middle - this.Px(4), this.Px(8), this.Px(8));
        var tx = x + this.Px(14);
        void Part(string text, Color ink)
        {
            if (tx >= right) return;
            TextRenderer.DrawText(g, text, Ui.Small, new Rectangle(tx, middle - this.Px(10), right - tx, this.Px(20)), ink, Ui.OneLine | TextFormatFlags.VerticalCenter);
            tx += Ui.Width(text, Ui.Small);
        }
        Part(_p.Text, color);
        Part(Label ? " · етикетки 40 × 24" : " · папір A4", Ui.Muted);
        if (_p.Shared) Part(" · спільний", Ui.Muted);

        if (!_divider) return;
        using var pen = new Pen(Ui.Line);
        g.DrawLine(pen, x, Height - 1, Width, Height - 1);
    }
}

/// <summary>Рядок співробітника: ініціали, ім'я, посада, останній друк або «Очікує підтвердження».</summary>
internal sealed class StaffRow : Painted
{
    private readonly StaffPerson _p;
    private readonly bool _divider;

    public StaffRow(StaffPerson p, bool divider)
    {
        _p = p; _divider = divider;
        AccessibleRole = AccessibleRole.ListItem;
        AccessibleName = $"{p.Name}, {p.JobTitle}, {(p.Approved ? "підключено" : "очікує підтвердження")}, {Detail}";
    }

    protected override int LogicalHeight => 62;
    private string Detail => !_p.Approved ? "друк — після підтвердження" : ShopStaff.PrintText(_p, DateTimeOffset.Now);

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        var d = this.Px(40);
        var circle = new Rectangle(0, (Height - d) / 2, d, d);
        Ui.Fill(g, circle, d / 2, _p.Approved ? Ui.OrangeTint : Ui.Soft);
        TextRenderer.DrawText(g, ShopStaff.Initials(_p.Name), Ui.SmallBold, circle, _p.Approved ? Ui.OrangeInk : Ui.Muted,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding | TextFormatFlags.NoPrefix);

        var chip = _p.Approved
            ? this.ChipRight(g, "Підключено", Width, Height / 2, Ui.Green, Ui.GreenTint, dot: true)
            : this.ChipRight(g, "Очікує", Width, Height / 2, Ui.Amber, Ui.AmberTint, dot: true);
        var x = circle.Right + this.Px(14);
        var w = Width - chip - this.Px(12) - x;
        TextRenderer.DrawText(g, _p.Name, Ui.Strong, new Rectangle(x, this.Px(9), w, this.Px(22)), Ui.Ink, Ui.OneLine | TextFormatFlags.VerticalCenter);
        var sub = string.Join(" · ", new[] { _p.JobTitle, Detail }.Where(s => s.Length > 0));
        TextRenderer.DrawText(g, sub, Ui.Small, new Rectangle(x, this.Px(32), w, this.Px(20)), Ui.Muted, Ui.OneLine | TextFormatFlags.VerticalCenter);

        if (!_divider) return;
        using var pen = new Pen(Ui.Line);
        g.DrawLine(pen, x, Height - 1, Width, Height - 1);
    }
}
