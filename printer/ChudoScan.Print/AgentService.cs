using System.Text.Json.Nodes;
using ChudoScan.Print.Core;

namespace ChudoScan.Print;

/// <summary>Що показує вікно й значок.</summary>
public sealed record AgentStatus(
    OverallState State,
    string Text,
    bool Connected,
    bool Paired,
    string? ShopId,
    string? Code,
    DateTimeOffset? CodeExpires,
    IReadOnlyList<GodexPrinter> Printers,
    int Queue,
    int PrintedToday,
    string? LastError,
    ShopStaff? Staff = null,
    string? Paper = null);

/// <summary>
/// Підключення ПК до магазину (devicePairing → devices/{uid}), пульс agents/{uid} кожні 60 с, друк printJobs
/// по одному, обслуговування черги кожні 5 хв. Вхід — анонімний користувач Firebase. Дані — Firestore (опитування
/// кожні 5 с) або Supabase (Realtime + резервне опитування кожні 15 с) — див. <see cref="IAgentStore"/>.
/// </summary>
public sealed class AgentService : IDisposable
{
    private static readonly TimeSpan HeartbeatEvery = TimeSpan.FromSeconds(60);
    private static readonly TimeSpan MaintenanceEvery = TimeSpan.FromMinutes(5);

    private readonly AgentAuthClient _auth;
    private readonly IAgentStore _store;
    private readonly CancellationTokenSource _stop = new();
    private readonly SemaphoreSlim _printLock = new(1, 1);
    private Task? _loop;
    private CancellationTokenSource _wake = new();

    private bool _connected;
    private string? _shopId;
    private string? _code;
    private DateTimeOffset? _codeExpires;
    private IReadOnlyList<GodexPrinter> _printers = [];
    private readonly SemaphoreSlim _updateGate = new(1, 1);
    private long _idleSince = Environment.TickCount64;

    // No new job may be claimed between the idle check and application exit.
    public bool TryInstall(Action install)
    {
        if (!_updateGate.Wait(0)) return false;
        try
        {
            if (_queue > 0 || Environment.TickCount64 - _idleSince < 30000)
            {
                _updateGate.Release();
                return false;
            }
            install();
            return true;
        }
        catch { _updateGate.Release(); throw; }
    }

    private async Task RunPrintAsync(Func<Task> action, CancellationToken ct)
    {
        await _updateGate.WaitAsync(ct);
        try { await action(); }
        finally { _idleSince = Environment.TickCount64; _updateGate.Release(); }
    }
    private volatile ShopStaff? _staff;
    private bool _staffFailed;
    private volatile bool _beatNow;
    private string? _paper = ReadPaper();
    private int _queue;
    private int _printedToday;
    private DateOnly _today = DateOnly.FromDateTime(DateTime.Now);
    private string? _lastError;
    /// <summary>Остання відмова сервера, поки коду підключення немає; показуємо замість порожнього «Підключіть комп'ютер».</summary>
    private string? _pairingError;

    /// <summary>Час сервера (за заголовком Date) — для строку дії коду підключення.</summary>
    public static ServerClock Clock { get; } = new();

    public string PcName { get; } = Environment.MachineName;
    public static string Version { get; } = typeof(AgentService).Assembly.GetName().Version?.ToString(3) ?? "1.0.0";
    public event Action<AgentStatus>? StatusChanged;
    public AgentStatus Status { get; private set; } = new(OverallState.Offline, "Підключаюся…", false, false, null, null, null, [], 0, 0, null);

    public AgentService(AppSettings settings)
    {
        var http = LegacyTls.CreateHttpClient();
        http.Timeout = TimeSpan.FromSeconds(30);
        http.DefaultRequestHeaders.UserAgent.ParseAdd($"ChudoScanPrint/{Version}");
        _auth = new AgentAuthClient(http, settings);
        _store = settings.IsSupabase
            ? new SupabaseAgentStore(http, _auth, settings)
            : new FirestoreAgentStore(new FirestoreGateway(http, _auth, settings), _auth);
        _store.JobsChanged += () => { try { _wake.Cancel(); } catch (ObjectDisposedException) { } };
        Log.Info($"Сховище: {(settings.IsSupabase ? "Supabase" : "Firestore")}");
    }

    private TimeSpan PollEvery => _store.PollEvery;

    public void Start() => _loop = Task.Run(() => RunAsync(_stop.Token));

    /// <summary>«Спробувати ще»: не чекати наступного циклу.</summary>
    public void Retry()
    {
        _lastError = null;
        _wake.Cancel();
    }

    // ---------- Головний цикл ----------

    private async Task RunAsync(CancellationToken ct)
    {
        Log.Info($"Старт, версія {Version}, ПК {PcName}, {Environment.OSVersion.VersionString}{(LegacyTls.Enabled ? ", TLS 1.2 явно" : "")}");
        while (!ct.IsCancellationRequested)
        {
            try
            {
                RefreshPrinters();
                await _store.PrepareAsync(ct);
                var device = await DeviceAsync(ct);
                SetConnected(true);
                if (device == null) await PairAsync(ct);
                else await WorkAsync(device, ct);
            }
            catch (OperationCanceledException) when (ct.IsCancellationRequested)
            {
                break;
            }
            catch (PermissionDeniedException e)
            {
                // devices/{uid} видалили або правила не пускають — знову код.
                // Якщо відмовили й у створенні коду, без паузи це був би цикл кожні 1–2 с без коду на екрані.
                if (_pairingError != e.Message) Log.Info($"Доступ до магазину закрито — показуємо код підключення ({e.Message})");
                _pairingError = e.Message;
                _shopId = null;
                _code = null;
                _codeExpires = null;
                Publish();
                await SleepAsync(PollEvery, ct);
            }
            catch (Exception e) when (e is HttpRequestException or TaskCanceledException or TimeoutException)
            {
                Log.Error("Немає зв'язку", e);
                SetConnected(false);
                await SleepAsync(TimeSpan.FromSeconds(15), ct);
            }
            catch (Exception e)
            {
                Log.Error("Помилка", e);
                _lastError = e.Message;
                Publish();
                await SleepAsync(TimeSpan.FromSeconds(15), ct);
            }
        }
    }

    /// <summary>Магазин підключеного ПК; null — ще не підключено.</summary>
    private async Task<string?> DeviceAsync(CancellationToken ct)
    {
        try
        {
            return await _store.DeviceShopAsync(ct);
        }
        catch (PermissionDeniedException)
        {
            return null; // ще не підключено
        }
    }

    /// <summary>Код підключення: новий кожні 15 хв, поки адмін не введе його в застосунку.</summary>
    private async Task PairAsync(CancellationToken ct)
    {
        _shopId = null;
        while (!ct.IsCancellationRequested)
        {
            var now = Clock.Now();
            if (_code == null || _codeExpires == null || PairingCode.IsExpired(_codeExpires.Value, now)) await NewCodeAsync(ct);
            Publish();
            await SleepAsync(PollEvery, ct);
            RefreshPrinters();
            var device = await DeviceAsync(ct);
            SetConnected(true);
            if (device != null)
            {
                if (_code != null) await TryAsync(() => _store.DeletePairingAsync(_code, ct));
                _code = null;
                _codeExpires = null;
                _pairingError = null;
                Log.Info($"ПК підключено до магазину {device}");
                return;
            }
        }
    }

    private async Task NewCodeAsync(CancellationToken ct)
    {
        if (_code != null) await TryAsync(() => _store.DeletePairingAsync(_code, ct));
        for (var attempt = 0; attempt < 5; attempt++)
        {
            var code = PairingCode.New();
            // За часом сервера: інакше ПК, чий годинник поспішає > 1 хв або відстає > 15 хв, не отримає коду.
            var expires = PairingCode.ExpiresAt(Clock.Now());
            // false — такий код уже зайнятий іншим ПК.
            if (!await _store.CreatePairingAsync(code, PcName, expires, ct)) continue;
            _code = code;
            _codeExpires = expires;
            _pairingError = null;
            var skew = Clock.Offset;
            Log.Info(skew.Duration() >= TimeSpan.FromMinutes(1)
                ? $"Новий код підключення (годинник ПК {(skew < TimeSpan.Zero ? "поспішає" : "відстає")} на {(int)skew.Duration().TotalMinutes} хв — рахуємо за часом сервера)"
                : "Новий код підключення");
            return;
        }
        throw new InvalidOperationException("Не вдалося створити код підключення");
    }

    /// <summary>Підключено: пульс, друк, обслуговування черги.</summary>
    private async Task WorkAsync(string shopId, CancellationToken ct)
    {
        if (_shopId != shopId) _staff = null;
        _shopId = shopId;
        var nextBeat = DateTimeOffset.MinValue;
        var nextMaintenance = DateTimeOffset.MinValue;
        while (!ct.IsCancellationRequested)
        {
            var now = DateTimeOffset.UtcNow;
            if (now >= nextBeat || _beatNow)
            {
                _beatNow = false;
                RefreshPrinters();
                if (await DeviceAsync(ct) == null)
                {
                    Log.Info("devices/{uid} видалено — ПК відключено від магазину");
                    _shopId = null;
                    return;
                }
                await HeartbeatAsync(true, ct);
                await RefreshStaffAsync(ct);
                nextBeat = now + HeartbeatEvery;
            }
            if (now >= nextMaintenance)
            {
                await MaintainAsync(ct);
                nextMaintenance = now + MaintenanceEvery;
            }
            var job = await _store.NextQueuedAsync(ct);
            SetConnected(true);
            if (job != null) await RunPrintAsync(() => PrintJobAsync(job, ct), ct);
            else await SleepAsync(PollEvery, ct);
        }
    }

    /// <summary>Список співробітників — разом з пульсом; збій не заважає друку, лишається попередній список.</summary>
    private async Task RefreshStaffAsync(CancellationToken ct)
    {
        try
        {
            _staff = await _store.StaffAsync(ct) ?? _staff;
            _staffFailed = false;
        }
        catch (Exception e) when (!ct.IsCancellationRequested)
        {
            if (!_staffFailed) Log.Error("Список співробітників", e);
            _staffFailed = true;
        }
        Publish();
    }

    private Task HeartbeatAsync(bool online, CancellationToken ct) =>
        _store.HeartbeatAsync(new AgentBeat(_shopId ?? "", PcName, online, Version, _queue, _lastError ?? "", _printers), ct);

    /// <summary>Забрати завдання, передати його вибраній черзі Windows, записати результат.</summary>
    private async Task PrintJobAsync(PrintJob job, CancellationToken ct)
    {
        if (!await _store.ClaimAsync(job, ct)) return; // уже взято
        string? error = null;
        if (job.ShopId != _shopId)
        {
            error = "Завдання іншого магазину";
        }
        else
        {
            var windows = job.Language == DriverRaster.Language;
            var target = string.IsNullOrWhiteSpace(job.Printer) && job.Language == "EZPL"
                ? _printers.FirstOrDefault(p => !p.WindowsDriver)
                : _printers.FirstOrDefault(p => p.Name.Equals(job.Printer, StringComparison.OrdinalIgnoreCase));
            var data = job.Data;
            if (target == null) error = "Обраної черги немає у Windows. Перевірте принтер і драйвер.";
            else if (data == null || data.Length == 0) error = "Порожнє завдання";
            else if (windows != target.WindowsDriver || !windows && job.Language != "EZPL")
                error = "Формат завдання не підтримується цією чергою. Оновіть застосунок на телефоні.";
            else
            {
                await _printLock.WaitAsync(ct);
                try
                {
                    if (windows) await Task.Run(() => DriverPrinter.Send(target, DriverRaster.Decode(data)), ct);
                    else await RawPrinter.SendAsync(target.Name, data, ct);
                }
                catch (Exception e) when (e is IOException or TimeoutException or InvalidDataException or
                    System.ComponentModel.Win32Exception or System.Drawing.Printing.InvalidPrinterException or
                    System.Runtime.InteropServices.ExternalException or ArgumentException)
                {
                    error = $"ПК {PcName}: {e.Message}";
                }
                finally
                {
                    _printLock.Release();
                }
            }
        }
        await _store.FinishAsync(job, error is { Length: > 500 } ? error[..500] : error, ct);
        if (error == null)
        {
            CountPrinted();
            _lastError = null;
            Log.Info($"Надруковано завдання {job.Id}");
        }
        else
        {
            _lastError = error;
            Log.Error($"Завдання {job.Id}: {error}");
        }
        Publish();
    }

    /// <summary>
    /// Кожні 5 хв: лічильник черги; Firestore — ще й завислі знову в чергу або error, старі done/error — видалити
    /// (у Supabase це робить pg_cron на сервері).
    /// </summary>
    private async Task MaintainAsync(CancellationToken ct)
    {
        var all = await _store.AllJobsAsync(200, ct);
        var now = DateTimeOffset.UtcNow;
        _queue = all.Count(j => j.Status == "queued");
        if (_store.SelfMaintain)
        {
            foreach (var j in all)
            {
                switch (JobMaintenance.Decide(new JobInfo(j.Id, j.Status, j.Attempts, j.At, j.StartedAt, j.DoneAt), now))
                {
                    case JobFix.Requeue: await _store.RequeueAsync(j, ct); break;
                    case JobFix.Fail: await _store.FailAsync(j, JobMaintenance.StuckError, ct); break;
                    case JobFix.Delete: await TryAsync(() => _store.DeleteJobAsync(j, ct)); break;
                }
            }
        }
        Publish();
    }
    // ---------- Дії з вікна ----------

    public async Task<string> TestPrinterAsync(string name)
    {
        string result = "";
        await RunPrintAsync(async () => { result = await SendTestAsync(name); }, _stop.Token);
        return result;
    }

    private async Task<string> SendTestAsync(string name)
    {
        RefreshPrinters();
        var target = _printers.FirstOrDefault(p => p.Name == name)
            ?? throw new InvalidOperationException("Чергу не знайдено. Перевірте кабель і драйвер.");
        await _printLock.WaitAsync();
        try
        {
            if (target.WindowsDriver) await Task.Run(() => DriverPrinter.Test(target));
            else await RawPrinter.SendAsync(target.Name, TestLabel.Bytes(DateTimeOffset.Now), CancellationToken.None);
        }
        finally
        {
            _printLock.Release();
        }
        Log.Info($"Тестовий друк на «{target.Name}»");
        return $"Тестове завдання надіслано на «{target.Name}»";
    }

    /// <summary>Принтер для паперу A4 для всіх співробітників: зберегти й одразу повідомити серверу.</summary>
    public void SelectPaper(string name)
    {
        Directory.CreateDirectory(AppPaths.Root);
        File.WriteAllText(AppPaths.Paper, name);
        _paper = name;
        Log.Info($"Папір A4 друкує «{name}»");
        RefreshPrinters();
        Publish();
        _beatNow = true;
        _wake.Cancel();
    }

    private static string? ReadPaper()
    {
        try { return File.Exists(AppPaths.Paper) ? File.ReadAllText(AppPaths.Paper).Trim() : null; }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Error("Принтер для паперу", e); return null; }
    }

    /// <summary>«Відключити від магазину»: прибрати agents/{uid} і devices/{uid} — далі знову код.</summary>
    public async Task DisconnectAsync()
    {
        using var cts = new CancellationTokenSource(FirestoreGateway.Timeout);
        await _store.DisconnectAsync(cts.Token);
        Log.Info("ПК відключено від магазину користувачем");
        _shopId = null;
        Retry();
    }

    // ---------- Допоміжне ----------

    private void RefreshPrinters() => _printers = Printers.ForPaper(Printers.Windows(WmiPrinters.Read()), _paper);

    private void CountPrinted()
    {
        var today = DateOnly.FromDateTime(DateTime.Now);
        if (today != _today) { _today = today; _printedToday = 0; }
        _printedToday++;
    }

    private void SetConnected(bool v)
    {
        if (_connected == v) return;
        _connected = v;
        Publish();
    }

    private void Publish()
    {
        var paired = _shopId != null;
        var (state, text) = Overall.Of(_connected, paired, _printers, _lastError);
        if (state == OverallState.Pairing && _code == null && _pairingError != null)
            text = "Сервер не дав створити код підключення. Натисніть «Перевірити зв’язок»; якщо не допоможе — " +
                   "закрийте програму, перейменуйте %LOCALAPPDATA%\\ChudoScan\\auth.dat і запустіть знову.";
        if (DateOnly.FromDateTime(DateTime.Now) != _today) { _today = DateOnly.FromDateTime(DateTime.Now); _printedToday = 0; }
        Status = new AgentStatus(state, text, _connected, paired, _shopId, paired ? null : _code, paired ? null : _codeExpires, _printers, _queue, _printedToday, _lastError,
            paired ? _staff : null, _printers.FirstOrDefault(p => p.Kind == "a4" && p.IsDefault)?.Name);
        StatusChanged?.Invoke(Status);
    }

    private async Task SleepAsync(TimeSpan delay, CancellationToken ct)
    {
        using var linked = CancellationTokenSource.CreateLinkedTokenSource(ct, _wake.Token);
        try
        {
            await Task.Delay(delay, linked.Token);
        }
        catch (OperationCanceledException) when (!ct.IsCancellationRequested)
        {
            _wake.Dispose();
            _wake = new CancellationTokenSource(); // «Спробувати ще»
        }
    }

    private static async Task TryAsync(Func<Task> action)
    {
        try { await action(); }
        catch (Exception e) when (e is not OperationCanceledException) { Log.Error("Необов'язкова дія не вдалася", e); }
    }

    public void Dispose()
    {
        try
        {
            using var cts = new CancellationTokenSource(TimeSpan.FromSeconds(5));
            if (_shopId != null) HeartbeatAsync(false, cts.Token).Wait(cts.Token);
        }
        catch
        {
            // вихід — без помилок
        }
        _stop.Cancel();
        try { _loop?.Wait(TimeSpan.FromSeconds(3)); } catch { /* зупинка */ }
        _stop.Dispose();
        _wake.Dispose();
        _printLock.Dispose();
        (_store as IDisposable)?.Dispose();
    }
}
