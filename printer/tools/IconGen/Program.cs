// Генератор логотипа «ЧудоСкан Друк»: рисует знак в каждом размере (чётко и на 16 px),
// собирает ChudoScanPrint.ico (PNG-кадры) и картинки установщика (BMP).
// Запуск: dotnet run --project printer/tools/IconGen -- <папка_вывода>
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;

var outDir = args.Length > 0 ? args[0] : ".";
Directory.CreateDirectory(outDir);

int[] sizes = [16, 20, 24, 32, 40, 48, 64, 96, 128, 256];
// 256 — PNG (так прийнято), менші — класичний DIB: його читають і Windows, і System.Drawing.Icon.
var frames = sizes.Select(s => (s, s >= 256 ? Png(Draw(s)) : Dib(Draw(s)))).ToList();
WriteIco(Path.Combine(outDir, "ChudoScanPrint.ico"), frames);

// Inno Setup: маленька картинка в шапці (55×58 → беремо 58 і 110 для 200 % DPI), велика — ліворуч на першому екрані.
SaveBmp(Small(58), Path.Combine(outDir, "wizard-small.bmp"));
SaveBmp(Small(110), Path.Combine(outDir, "wizard-small-2x.bmp"));
SaveBmp(Large(164, 314), Path.Combine(outDir, "wizard-large.bmp"));
SaveBmp(Large(328, 628), Path.Combine(outDir, "wizard-large-2x.bmp"));
Console.WriteLine($"OK → {Path.GetFullPath(outDir)}");

static Color C(string hex) => ColorTranslator.FromHtml(hex);

static GraphicsPath Round(RectangleF r, float radius)
{
    var p = new GraphicsPath();
    var d = Math.Min(radius * 2, Math.Min(r.Width, r.Height));
    p.AddArc(r.X, r.Y, d, d, 180, 90);
    p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
    p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
    p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
    p.CloseFigure();
    return p;
}

/// Знак у квадраті size×size (координати задані в сітці 256 і масштабуються).
static Bitmap Draw(int size)
{
    var bmp = new Bitmap(size, size, PixelFormat.Format32bppArgb);
    using var g = Graphics.FromImage(bmp);
    g.SmoothingMode = SmoothingMode.AntiAlias;
    g.PixelOffsetMode = PixelOffsetMode.HighQuality;
    g.Clear(Color.Transparent);
    var k = size / 256f;
    RectangleF R(float x, float y, float w, float h) => new(x * k, y * k, w * k, h * k);
    var small = size <= 24;

    // Фон: синій квадрат із заокругленням, легкий градієнт.
    using (var bg = Round(R(8, 8, 240, 240), 56))
    using (var brush = new LinearGradientBrush(R(0, 0, 256, 256), C("#5E8DF6"), C("#3B66D4"), 90f))
        g.FillPath(brush, bg);

    // Аркуш, що заходить у принтер (зверху).
    using (var paper = Round(R(78, 46, 100, 70), 10))
    using (var b = new SolidBrush(C("#DCE6FF"))) g.FillPath(b, paper);

    // Корпус принтера.
    using (var body = Round(R(40, 96, 176, 88), small ? 18 : 24))
    using (var b = new SolidBrush(Color.White)) g.FillPath(b, body);

    // Щілина виходу.
    using (var slot = Round(R(64, 152, 128, 12), 6))
    using (var b = new SolidBrush(C("#2C4FA8"))) g.FillPath(b, slot);

    // Індикатор «онлайн».
    if (!small)
        using (var b = new SolidBrush(C("#2BB673"))) g.FillEllipse(b, R(176, 114, 18, 18));

    // Помаранчева етикетка, що виходить знизу.
    using (var label = Round(R(76, 158, 104, 74), small ? 8 : 12))
    using (var b = new SolidBrush(C("#FF7500"))) g.FillPath(b, label);

    // Штрихкод на етикетці (лише там, де його видно).
    if (size >= 32)
    {
        float[] bars = [92, 100, 104, 114, 120, 126, 136, 140, 148, 156];
        float[] widths = [4, 2, 6, 3, 2, 6, 2, 5, 3, 6];
        using var w = new SolidBrush(Color.White);
        for (var i = 0; i < bars.Length; i++) g.FillRectangle(w, R(bars[i], 178, widths[i], 38));
    }
    return bmp;
}

/// Шапка установника: знак на білому.
static Bitmap Small(int size)
{
    var bmp = new Bitmap(size, size, PixelFormat.Format24bppRgb);
    using var g = Graphics.FromImage(bmp);
    g.Clear(Color.White);
    g.InterpolationMode = InterpolationMode.HighQualityBicubic;
    using var logo = Draw(size);
    g.DrawImage(logo, 0, 0, size, size);
    return bmp;
}

/// Ліва панель установника: синій градієнт і знак у центрі.
static Bitmap Large(int w, int h)
{
    var bmp = new Bitmap(w, h, PixelFormat.Format24bppRgb);
    using var g = Graphics.FromImage(bmp);
    g.SmoothingMode = SmoothingMode.AntiAlias;
    using (var brush = new LinearGradientBrush(new Rectangle(0, 0, w, h), C("#4A79EB"), C("#2C4FA8"), 90f))
        g.FillRectangle(brush, 0, 0, w, h);
    var s = (int)(w * 0.7);
    using var logo = Draw(s);
    g.InterpolationMode = InterpolationMode.HighQualityBicubic;
    g.DrawImage(logo, (w - s) / 2, (int)(h * 0.22), s, s);
    return bmp;
}

static byte[] Png(Bitmap b)
{
    using var ms = new MemoryStream();
    b.Save(ms, ImageFormat.Png);
    b.Dispose();
    return ms.ToArray();
}

/// Кадр ICO у форматі DIB: BITMAPINFOHEADER (висота ×2), 32 bpp BGRA знизу вгору, маска AND.
static byte[] Dib(Bitmap b)
{
    int n = b.Width;
    var maskRow = ((n + 31) / 32) * 4;
    using var ms = new MemoryStream();
    using var w = new BinaryWriter(ms);
    w.Write(40); w.Write(n); w.Write(n * 2); w.Write((short)1); w.Write((short)32);
    w.Write(0); w.Write(n * n * 4 + maskRow * n); w.Write(0); w.Write(0); w.Write(0); w.Write(0);
    for (var y = n - 1; y >= 0; y--)
        for (var x = 0; x < n; x++)
        {
            var c = b.GetPixel(x, y);
            w.Write(c.B); w.Write(c.G); w.Write(c.R); w.Write(c.A);
        }
    for (var y = n - 1; y >= 0; y--)
    {
        var row = new byte[maskRow];
        for (var x = 0; x < n; x++)
            if (b.GetPixel(x, y).A == 0) row[x / 8] |= (byte)(0x80 >> (x % 8));
        w.Write(row);
    }
    b.Dispose();
    return ms.ToArray();
}

static void SaveBmp(Bitmap b, string path)
{
    b.Save(path, ImageFormat.Bmp);
    b.Dispose();
}

/// ICO з PNG-кадрами (Windows Vista+).
static void WriteIco(string path, List<(int Size, byte[] Png)> frames)
{
    using var fs = File.Create(path);
    using var w = new BinaryWriter(fs);
    w.Write((short)0); w.Write((short)1); w.Write((short)frames.Count);
    var offset = 6 + 16 * frames.Count;
    foreach (var (size, png) in frames)
    {
        w.Write((byte)(size >= 256 ? 0 : size)); w.Write((byte)(size >= 256 ? 0 : size));
        w.Write((byte)0); w.Write((byte)0);
        w.Write((short)1); w.Write((short)32);
        w.Write(png.Length); w.Write(offset);
        offset += png.Length;
    }
    foreach (var (_, png) in frames) w.Write(png);
}
