using System.Diagnostics;
using System.Security.Cryptography;
using ChudoScan.Print.Core;

namespace ChudoScan.Print;

internal static class AutoUpdate
{
    private static readonly string Folder = Path.Combine(AppPaths.Root, "updates");

    // Only the signed hash and version are read from the feed. URLs and switches are fixed here.
    public static async Task<PrintUpdate?> DownloadAsync(CancellationToken ct)
    {
        using var http = LegacyTls.CreateHttpClient();
        http.Timeout = TimeSpan.FromMinutes(10);
        http.DefaultRequestHeaders.UserAgent.ParseAdd($"ChudoScanPrint/{AgentService.Version}");
        http.MaxResponseContentBufferSize = 65536;
        using var key = RSA.Create();
        using var reader = new StreamReader(typeof(AutoUpdate).Assembly.GetManifestResourceStream("PrintUpdateKey")!);
        key.ImportSubjectPublicKeyInfo(Convert.FromBase64String(reader.ReadToEnd()), out _);
        var data = await http.GetByteArrayAsync(PrintUpdate.Feed, ct);
#if NET6_0
        const bool legacy = true;
#else
        const bool legacy = false;
#endif
        var update = PrintUpdate.Read(data, key, Version.Parse(AgentService.Version), legacy, Environment.Is64BitProcess);
        if (update == null) return null;
        Directory.CreateDirectory(Folder);
        var path = Path.Combine(Folder, update.FileName);
        var temp = path + ".part";
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
        deadline.CancelAfter(TimeSpan.FromMinutes(15));
        using var response = await http.GetAsync(update.Url, HttpCompletionOption.ResponseHeadersRead, deadline.Token);
        response.EnsureSuccessStatusCode();
        using (var source = await response.Content.ReadAsStreamAsync(deadline.Token))
        using (var dest = new FileStream(temp, FileMode.Create, FileAccess.ReadWrite, FileShare.None, 81920, true))
        {
            var buffer = new byte[81920];
            int n;
            while ((n = await source.ReadAsync(buffer.AsMemory(), deadline.Token)) > 0)
            {
                if (dest.Position + n > 200 * 1024 * 1024) throw new InvalidDataException("Завеликий файл оновлення.");
                await dest.WriteAsync(buffer.AsMemory(0, n), deadline.Token);
            }
            dest.Position = 0;
            update.Verify(dest);
        }
        File.Move(temp, path, true);
        return update;
    }

    public static void Install(PrintUpdate update)
    {
        var path = Path.Combine(Folder, update.FileName);
        using var file = File.OpenRead(path);
        update.Verify(file);
        var start = new ProcessStartInfo(path) { UseShellExecute = false, WorkingDirectory = Folder };
        foreach (var arg in new[] { "/VERYSILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/NOCLOSEAPPLICATIONS",
            "/AUTOUPDATE=1", "/DIR=" + AppContext.BaseDirectory.TrimEnd(Path.DirectorySeparatorChar),
            "/LOG=" + Path.Combine(Folder, "install.log") })
            start.ArgumentList.Add(arg);
        using var setup = Process.Start(start) ?? throw new IOException("Не вдалося запустити оновлення.");
    }

    public static void Cleanup()
    {
        if (!Directory.Exists(Folder)) return;
        foreach (var path in Directory.EnumerateFiles(Folder, "ChudoScanPrint-*.exe*"))
        {
            if (path.EndsWith(".part") || Path.GetFileName(path).StartsWith($"ChudoScanPrint-{AgentService.Version}-"))
                try { File.Delete(path); } catch (IOException) { /* Inno Setup still running */ }
        }
    }
}
