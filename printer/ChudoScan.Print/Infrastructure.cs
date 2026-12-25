using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using ChudoScan.Print.Core;

namespace ChudoScan.Print;

/// <summary>
/// appsettings.json поруч з програмою (без секретів): Web API key і projectId Firebase (вхід),
/// backend = firestore | supabase (де дані), URL і publishable key Supabase.
/// </summary>
public sealed record AppSettings(string FirebaseApiKey, string ProjectId, string Backend = "supabase",
    string SupabaseUrl = AppSettings.DefaultSupabaseUrl, string SupabaseKey = AppSettings.DefaultSupabaseKey)
{
    public const string DefaultSupabaseUrl = "https://wbboztsxzuxfocdqjyzk.supabase.co";
    public const string DefaultSupabaseKey = "sb_publishable_pXZn08SVg5og-I9_PuX5LA_qdTmydyk";

    public bool IsSupabase => Backend.Equals("supabase", StringComparison.OrdinalIgnoreCase);

    public static AppSettings Load() => Parse(Path.Combine(AppContext.BaseDirectory, "appsettings.json"));

    public static AppSettings Parse(string path)
    {
        if (!File.Exists(path)) return new AppSettings("", "chudoostriv");
        using var doc = JsonDocument.Parse(File.ReadAllText(path));
        string Str(string name, string fallback) =>
            doc.RootElement.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String && !string.IsNullOrWhiteSpace(v.GetString()) ? v.GetString()! : fallback;
        return new AppSettings(Str("firebaseApiKey", ""), Str("projectId", "chudoostriv"), Str("backend", "supabase").Trim().ToLowerInvariant(),
            Str("supabaseUrl", DefaultSupabaseUrl), Str("supabaseKey", DefaultSupabaseKey));
    }
}

/// <summary>Папка програми: %LOCALAPPDATA%\ChudoScan.</summary>
public static class AppPaths
{
    public static string Root { get; } = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "ChudoScan");
    public static string Logs => Path.Combine(Root, "logs");
    public static string Auth => Path.Combine(Root, "auth.dat");
    /// <summary>Черга Windows для паперу A4, вибрана у вікні.</summary>
    public static string Paper => Path.Combine(Root, "paper-printer.txt");
}

/// <summary>Журнал: %LOCALAPPDATA%\ChudoScan\logs, до 5 файлів по 5 МБ. Токени сюди не пишемо.</summary>
public static class Log
{
    private const long MaxBytes = 5 * 1024 * 1024;
    private const int Files = 5;
    private static readonly object Gate = new();
    public static string Current => Path.Combine(AppPaths.Logs, "chudoscan.log");

    public static void Info(string message) => Write("INFO", message);
    public static void Error(string message, Exception? e = null) => Write("ERROR", e == null ? message : $"{message}: {e.GetType().Name}: {e.Message}");

    private static void Write(string level, string message)
    {
        try
        {
            lock (Gate)
            {
                Directory.CreateDirectory(AppPaths.Logs);
                var info = new FileInfo(Current);
                if (info.Exists && info.Length > MaxBytes) Rotate();
                File.AppendAllText(Current, $"{DateTime.Now:yyyy-MM-dd HH:mm:ss} {level} {message}{Environment.NewLine}", Encoding.UTF8);
            }
        }
        catch
        {
            // Журнал не повинен ламати друк.
        }
    }

    private static void Rotate()
    {
        for (var i = Files - 1; i >= 1; i--)
        {
            var from = i == 1 ? Current : $"{Current}.{i - 1}";
            var to = $"{Current}.{i}";
            if (!File.Exists(from)) continue;
            File.Delete(to);
            File.Move(from, to);
        }
    }
}

/// <summary>
/// Збережений вхід під DPAPI (лише цей користувач Windows). Provider = supabase — сесія Supabase Auth
/// (Email/Password — логін ПК для повторного входу); firebase — старий анонімний вхід (до переходу).
/// </summary>
public sealed record StoredAuth(string Uid, string RefreshToken, string Provider = "firebase", string? Email = null, string? Password = null)
{
    public bool IsSupabase => Provider == "supabase";

    public static StoredAuth? Load()
    {
        try
        {
            if (!File.Exists(AppPaths.Auth)) return null;
            var plain = ProtectedData.Unprotect(File.ReadAllBytes(AppPaths.Auth), null, DataProtectionScope.CurrentUser);
            return JsonSerializer.Deserialize<StoredAuth>(plain);
        }
        catch (Exception e)
        {
            Log.Error("Не вдалося прочитати збережений вхід", e);
            return null;
        }
    }

    public void Save()
    {
        Directory.CreateDirectory(AppPaths.Root);
        var data = ProtectedData.Protect(JsonSerializer.SerializeToUtf8Bytes(this), null, DataProtectionScope.CurrentUser);
        File.WriteAllBytes(AppPaths.Auth, data);
    }
}

/// <summary>
/// Вхід ПК. Дані в Supabase — Supabase Auth: ПК, що входив анонімно у Firebase, один раз обмінює
/// токен Firebase на постійний логін (функція auth-migrate) — uid і підключення не змінюються.
/// Новий ПК отримує власний логін (auth-migrate {pc: "new"}), далі його підключають кодом.
/// Резерв Firestore — анонімний вхід Firebase, як було.
/// </summary>
public sealed class AgentAuthClient(HttpClient http, AppSettings settings)
{
    private StoredAuth? _auth = StoredAuth.Load();
    private string? _idToken;
    private DateTimeOffset _expires = DateTimeOffset.MinValue;
    private readonly SemaphoreSlim _lock = new(1, 1);

    public string? Uid => _auth?.Uid;

    /// <summary>Токен; оновлюємо за 5 хв до закінчення. Немає входу — реєстрація.</summary>
    public async Task<string> TokenAsync(CancellationToken ct)
    {
        await _lock.WaitAsync(ct);
        try
        {
            if (_idToken != null && DateTimeOffset.UtcNow < _expires - TimeSpan.FromMinutes(5)) return _idToken;
            await RenewAsync(ct);
            return _idToken!;
        }
        finally
        {
            _lock.Release();
        }
    }

    private async Task RenewAsync(CancellationToken ct)
    {
        if (!settings.IsSupabase)
        {
            if (_auth == null) await SignUpAsync(ct);
            else await RefreshAsync(ct);
            return;
        }
        if (_auth is { IsSupabase: true })
        {
            if (await SupabaseRefreshAsync(ct)) return;
            if (_auth.Email != null && _auth.Password != null && await SupabasePasswordAsync(_auth.Email, _auth.Password, ct)) return;
            Log.Info("Збережений вхід недійсний — новий логін ПК, підключіть ПК знову");
            await NewPcAsync(ct);
            return;
        }
        if (_auth != null && !string.IsNullOrWhiteSpace(settings.FirebaseApiKey))
        {
            // Перехід: старий анонімний вхід Firebase → постійний логін Supabase з тим самим uid.
            try
            {
                await RefreshAsync(ct);
                await MigrateAsync(ct);
                return;
            }
            catch (Exception e) when (e is not OperationCanceledException)
            {
                Log.Error("Перехід входу ПК не вдався", e);
            }
        }
        await NewPcAsync(ct);
    }

    // ---------- Supabase Auth ----------

    private string FunctionUrl => $"{settings.SupabaseUrl.TrimEnd('/')}/functions/v1/auth-migrate";

    private async Task MigrateAsync(CancellationToken ct)
    {
        var (email, password) = await PcLoginAsync("{}", _idToken!, "Перехід входу", ct);
        if (!await SupabasePasswordAsync(email, password, ct)) throw new HttpRequestException("Перехід входу: логін не прийнято");
        Log.Info($"Вхід ПК перенесено в Supabase, uid {_auth!.Uid}");
    }

    private async Task NewPcAsync(CancellationToken ct)
    {
        var (email, password) = await PcLoginAsync("{\"pc\":\"new\"}", settings.SupabaseKey, "Новий вхід", ct);
        if (!await SupabasePasswordAsync(email, password, ct)) throw new HttpRequestException("Новий вхід: логін не прийнято");
        Log.Info($"Новий вхід, uid {_auth!.Uid}");
    }

    private async Task<(string Email, string Password)> PcLoginAsync(string body, string bearer, string what, CancellationToken ct)
    {
        using var req = new HttpRequestMessage(HttpMethod.Post, FunctionUrl) { Content = new StringContent(body, Encoding.UTF8, "application/json") };
        req.Headers.Add("apikey", settings.SupabaseKey);
        req.Headers.Authorization = new System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", bearer);
        using var r = await http.SendAsync(req, ct);
        using var doc = await ReadAsync(r, what, ct);
        return (doc.RootElement.GetProperty("email").GetString()!, doc.RootElement.GetProperty("password").GetString()!);
    }

    private async Task<bool> SupabasePasswordAsync(string email, string password, CancellationToken ct)
    {
        var body = JsonSerializer.Serialize(new Dictionary<string, string> { ["email"] = email, ["password"] = password });
        using var r = await AuthPostAsync("token?grant_type=password", body, ct);
        if ((int)r.StatusCode == 400) return false;
        using var doc = await ReadAsync(r, "Вхід", ct);
        SaveSupabase(doc.RootElement, email, password);
        return true;
    }

    private async Task<bool> SupabaseRefreshAsync(CancellationToken ct)
    {
        var body = JsonSerializer.Serialize(new Dictionary<string, string> { ["refresh_token"] = _auth!.RefreshToken });
        using var r = await AuthPostAsync("token?grant_type=refresh_token", body, ct);
        if ((int)r.StatusCode is 400 or 401) return false;
        using var doc = await ReadAsync(r, "Оновлення входу", ct);
        SaveSupabase(doc.RootElement, _auth.Email, _auth.Password);
        return true;
    }

    private async Task<HttpResponseMessage> AuthPostAsync(string path, string body, CancellationToken ct)
    {
        using var req = new HttpRequestMessage(HttpMethod.Post, $"{settings.SupabaseUrl.TrimEnd('/')}/auth/v1/{path}")
        {
            Content = new StringContent(body, Encoding.UTF8, "application/json"),
        };
        req.Headers.Add("apikey", settings.SupabaseKey);
        return await http.SendAsync(req, ct);
    }

    private void SaveSupabase(JsonElement session, string? email, string? password)
    {
        var uid = SupabaseWire.StaffUid(session.GetProperty("user"));
        _auth = new StoredAuth(uid, session.GetProperty("refresh_token").GetString()!, "supabase", email, password);
        _auth.Save();
        SetToken(session.GetProperty("access_token").GetString()!,
            session.TryGetProperty("expires_in", out var e) ? e.ToString() : null);
    }

    // ---------- Firebase (резерв Firestore і перехід) ----------

    /// <summary>Новий ID-токен зараз (після ensure-role — щоб у ньому з'явився claim role).</summary>
    public async Task ForceRefreshAsync(CancellationToken ct)
    {
        await _lock.WaitAsync(ct);
        try
        {
            await RenewAsync(ct);
        }
        finally
        {
            _lock.Release();
        }
    }

    private async Task SignUpAsync(CancellationToken ct)
    {
        EnsureKey();
        using var r = await http.PostAsync($"https://identitytoolkit.googleapis.com/v1/accounts:signUp?key={settings.FirebaseApiKey}",
            new StringContent("{\"returnSecureToken\":true}", Encoding.UTF8, "application/json"), ct);
        using var doc = await ReadAsync(r, "Вхід", ct);
        var root = doc.RootElement;
        _auth = new StoredAuth(root.GetProperty("localId").GetString()!, root.GetProperty("refreshToken").GetString()!);
        _auth.Save();
        SetToken(root.GetProperty("idToken").GetString()!, root.GetProperty("expiresIn").GetString());
        Log.Info($"Новий вхід, uid {_auth.Uid}");
    }

    private async Task RefreshAsync(CancellationToken ct)
    {
        EnsureKey();
        using var r = await http.PostAsync($"https://securetoken.googleapis.com/v1/token?key={settings.FirebaseApiKey}",
            new FormUrlEncodedContent(new Dictionary<string, string> { ["grant_type"] = "refresh_token", ["refresh_token"] = _auth!.RefreshToken }), ct);
        if ((int)r.StatusCode == 400 && !settings.IsSupabase)
        {
            // Вхід відкликано — новий анонімний користувач, ПК треба підключити знову.
            Log.Info("Збережений вхід недійсний — реєструємося знову");
            _auth = null;
            await SignUpAsync(ct);
            return;
        }
        using var doc = await ReadAsync(r, "Оновлення входу", ct);
        var root = doc.RootElement;
        _auth = new StoredAuth(root.GetProperty("user_id").GetString()!, root.GetProperty("refresh_token").GetString()!);
        _auth.Save();
        SetToken(root.GetProperty("id_token").GetString()!, root.GetProperty("expires_in").GetString());
    }

    private void SetToken(string token, string? expiresIn)
    {
        _idToken = token;
        _expires = DateTimeOffset.UtcNow.AddSeconds(int.TryParse(expiresIn, out var s) ? s : 3600);
    }

    private void EnsureKey()
    {
        if (string.IsNullOrWhiteSpace(settings.FirebaseApiKey))
            throw new InvalidOperationException("У appsettings.json немає firebaseApiKey — встановіть програму з офіційного установника.");
    }

    private static async Task<JsonDocument> ReadAsync(HttpResponseMessage r, string what, CancellationToken ct)
    {
        var body = await r.Content.ReadAsStringAsync(ct);
        if (!r.IsSuccessStatusCode) throw new HttpRequestException($"{what}: HTTP {(int)r.StatusCode}");
        return JsonDocument.Parse(body);
    }
}
