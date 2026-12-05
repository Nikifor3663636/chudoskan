using System.ComponentModel;
using System.Drawing.Imaging;
using System.Drawing.Printing;
using System.Management;
using System.Runtime.InteropServices;
using ChudoScan.Print.Core;

namespace ChudoScan.Print;

/// <summary>RAW-друк у чергу Windows (winspool.drv): байти EZPL ідуть на Godex як є.</summary>
public static class RawPrinter
{
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private sealed class DocInfo
    {
        public string DocName = "ChudoScan";
        public string? OutputFile;
        public string DataType = "RAW";
    }

    [DllImport("winspool.drv", EntryPoint = "OpenPrinterW", SetLastError = true, CharSet = CharSet.Unicode)]
    private static extern bool OpenPrinter(string name, out IntPtr handle, IntPtr defaults);

    [DllImport("winspool.drv", SetLastError = true)]
    private static extern bool ClosePrinter(IntPtr handle);

    [DllImport("winspool.drv", EntryPoint = "StartDocPrinterW", SetLastError = true, CharSet = CharSet.Unicode)]
    private static extern int StartDocPrinter(IntPtr handle, int level, [In] DocInfo info);

    [DllImport("winspool.drv", SetLastError = true)]
    private static extern bool EndDocPrinter(IntPtr handle);

    [DllImport("winspool.drv", SetLastError = true)]
    private static extern bool StartPagePrinter(IntPtr handle);

    [DllImport("winspool.drv", SetLastError = true)]
    private static extern bool EndPagePrinter(IntPtr handle);

    [DllImport("winspool.drv", SetLastError = true)]
    private static extern bool WritePrinter(IntPtr handle, IntPtr bytes, int count, out int written);

    public static readonly TimeSpan Timeout = TimeSpan.FromSeconds(60);

    /// <summary>Друк з таймаутом 60 с: завислий драйвер не зупиняє програму.</summary>
    public static async Task SendAsync(string printer, byte[] data, CancellationToken ct)
    {
        var work = Task.Run(() => Send(printer, data), ct);
        var done = await Task.WhenAny(work, Task.Delay(Timeout, ct));
        if (done != work) throw new TimeoutException("Принтер не прийняв завдання за 60 с");
        await work;
    }

    private static void Send(string printer, byte[] data)
    {
        if (!OpenPrinter(printer, out var h, IntPtr.Zero)) throw Fail($"Не вдалося відкрити принтер «{printer}»");
        var buf = Marshal.AllocHGlobal(data.Length);
        try
        {
            Marshal.Copy(data, 0, buf, data.Length);
            if (StartDocPrinter(h, 1, new DocInfo()) == 0) throw Fail("Принтер не прийняв документ");
            try
            {
                if (!StartPagePrinter(h)) throw Fail("Принтер не прийняв сторінку");
                if (!WritePrinter(h, buf, data.Length, out var written) || written != data.Length) throw Fail("Не вдалося передати дані на принтер");
                EndPagePrinter(h);
            }
            finally
            {
                EndDocPrinter(h);
            }
        }
        finally
        {
            Marshal.FreeHGlobal(buf);
            ClosePrinter(h);
        }
    }

    private static Exception Fail(string message) => new IOException($"{message} ({new Win32Exception(Marshal.GetLastWin32Error()).Message})");
}

public static class DriverPrinter
{
    public static void Test(GodexPrinter target)
    {
        var label = target.Kind == "label_40x24";
        var width = label ? 320 : 832;
        var height = label ? 192 : 1176;
        using var bitmap = new Bitmap(width, height);
        using var graphics = Graphics.FromImage(bitmap);
        using var font = new Font("Segoe UI", label ? 17 : 28, FontStyle.Bold, GraphicsUnit.Pixel);
        graphics.Clear(Color.White);
        graphics.DrawRectangle(Pens.Black, 8, 8, width - 17, height - 17);
        graphics.DrawString("ЧудоСкан — тест друку", font, Brushes.Black, 18, 18);
        var bits = new byte[width / 8 * height];
        for (var y = 0; y < height; y++)
            for (var x = 0; x < width; x++)
                if (bitmap.GetPixel(x, y).R < 128)
                    bits[y * (width / 8) + x / 8] |= (byte)(0x80 >> (x % 8));
        Send(target, new DriverRaster(label, [new RasterPage(width, height, 1, bits)]));
    }

    public static void Send(GodexPrinter target, DriverRaster raster)
    {
        if ((target.Kind == "label_40x24") != raster.Label)
            throw new InvalidDataException("Формат завдання не відповідає формату принтера.");
        using var document = new PrintDocument { DocumentName = "ChudoScan", PrintController = new StandardPrintController() };
        document.PrinterSettings.PrinterName = target.Name;
        if (!document.PrinterSettings.IsValid) throw new InvalidPrinterException(document.PrinterSettings);
        var width = raster.Label ? 157 : 827;
        var height = raster.Label ? 94 : 1169;
        var paper = document.PrinterSettings.PaperSizes.Cast<PaperSize>()
            .FirstOrDefault(size => Math.Abs(size.Width - width) <= 3 && Math.Abs(size.Height - height) <= 3)
            ?? new PaperSize(raster.Label ? "40 × 24 mm" : "A4", width, height);
        document.DefaultPageSettings.PaperSize = paper;
        document.DefaultPageSettings.Margins = new Margins(0, 0, 0, 0);

        var index = 0;
        var copied = 0;
        Bitmap? image = null;
        document.QueryPageSettings += (_, e) =>
            e.PageSettings.Landscape = !raster.Label && raster.Pages[index].Width > raster.Pages[index].Height;
        document.PrintPage += (_, e) =>
        {
            var page = raster.Pages[index];
            image ??= ToBitmap(page);
            var graphics = e.Graphics ?? throw new IOException("Драйвер принтера не відкрив сторінку.");
            // PrintDocument's origin is the printable area. Fit to it without cropping the barcode.
            var printable = e.PageSettings.PrintableArea;
            var areaWidth = Math.Min(e.PageBounds.Width, printable.Width);
            var areaHeight = Math.Min(e.PageBounds.Height, printable.Height);
            if (areaWidth <= 0 || areaHeight <= 0) throw new IOException("Драйвер не повідомив область друку.");
            var scale = Math.Min(areaWidth / image.Width, areaHeight / image.Height);
            var renderedWidth = image.Width * scale;
            var renderedHeight = image.Height * scale;
            graphics.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.NearestNeighbor;
            graphics.DrawImage(image, (areaWidth - renderedWidth) / 2, (areaHeight - renderedHeight) / 2, renderedWidth, renderedHeight);
            if (++copied == page.Copies)
            {
                copied = 0;
                index++;
                image.Dispose();
                image = null;
            }
            e.HasMorePages = index < raster.Pages.Count;
        };
        try { document.Print(); }
        finally { image?.Dispose(); }
    }

    private static Bitmap ToBitmap(RasterPage page)
    {
        var image = new Bitmap(page.Width, page.Height, PixelFormat.Format1bppIndexed);
        try
        {
            var palette = image.Palette;
            palette.Entries[0] = Color.White;
            palette.Entries[1] = Color.Black;
            image.Palette = palette;
            var bits = image.LockBits(new Rectangle(0, 0, page.Width, page.Height), ImageLockMode.WriteOnly, PixelFormat.Format1bppIndexed);
            try
            {
                var row = (page.Width + 7) / 8;
                for (var y = 0; y < page.Height; y++)
                    Marshal.Copy(page.Bits, y * row, bits.Scan0 + y * bits.Stride, row);
            }
            finally { image.UnlockBits(bits); }
            return image;
        }
        catch
        {
            image.Dispose();
            throw;
        }
    }
}

/// <summary>Принтери Windows (Win32_Printer) → рядки для ядра.</summary>
public static class WmiPrinters
{
    public static IReadOnlyList<WmiPrinter> Read()
    {
        var list = new List<WmiPrinter>();
        try
        {
            using var searcher = new ManagementObjectSearcher("SELECT Name, Default, WorkOffline, PrinterStatus, DetectedErrorState, DriverName, PortName FROM Win32_Printer");
            foreach (var o in searcher.Get().Cast<ManagementObject>())
            {
                using (o)
                {
                    var row = new WmiPrinter(
                        o["Name"] as string ?? "",
                        o["Default"] as bool? ?? false,
                        o["WorkOffline"] as bool? ?? false,
                        Convert.ToInt32(o["PrinterStatus"] ?? 3),
                        Convert.ToInt32(o["DetectedErrorState"] ?? 2),
                        o["DriverName"] as string ?? "",
                        o["PortName"] as string ?? "");
                    if (Printers.IsWindowsQueue(row)) list.Add(row with { LabelPaper = HasLabelPaper(row.Name) });
                }
            }
        }
        catch (Exception e)
        {
            Log.Error("WMI: не вдалося прочитати принтери", e);
        }
        return list;
    }

    private static bool HasLabelPaper(string queue)
    {
        try
        {
            var paper = new PrinterSettings { PrinterName = queue }.DefaultPageSettings.PaperSize;
            return paper.Width is > 0 and <= 400 && paper.Height is > 0 and <= 400;
        }
        catch (Exception e) when (e is InvalidPrinterException or Win32Exception)
        {
            return false;
        }
    }
}
