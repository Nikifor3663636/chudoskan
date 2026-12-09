using System.Net.Security;
using System.Net.Sockets;
using System.Net.WebSockets;
using System.Security.Authentication;
using System.Text;
using ChudoScan.Print.Core;

namespace ChudoScan.Print;

/// <summary>
/// Windows 7 / 8.1: системний TLS за замовчуванням — 1.0, а Supabase приймає лише 1.2+.
/// Там просимо TLS 1.2 явно: для HTTP — через SocketsHttpHandler, для Realtime — власним з'єднанням.
/// На Windows 10/11 нічого не змінюється. CHUDOSCAN_LEGACY_TLS=1 вмикає цей шлях і на новій Windows (перевірка).
/// </summary>
public static class LegacyTls
{
    public static bool Enabled { get; } =
        !OperatingSystem.IsWindowsVersionAtLeast(10) || Environment.GetEnvironmentVariable("CHUDOSCAN_LEGACY_TLS") == "1";

    public static HttpClient CreateHttpClient()
    {
        var handler = new SocketsHttpHandler();
        if (Enabled) handler.SslOptions.EnabledSslProtocols = SslProtocols.Tls12;
        return new HttpClient(handler);
    }

    /// <summary>wss:// з TLS 1.2: TCP → TLS → HTTP Upgrade → WebSocket поверх цього потоку.</summary>
    public static async Task<WebSocket> ConnectWebSocketAsync(Uri uri, string userAgent, CancellationToken ct)
    {
        var tcp = new TcpClient();
        try
        {
            await tcp.ConnectAsync(uri.Host, uri.Port, ct);
            var ssl = new SslStream(tcp.GetStream(), leaveInnerStreamOpen: false);
            await ssl.AuthenticateAsClientAsync(new SslClientAuthenticationOptions
            {
                TargetHost = uri.Host,
                EnabledSslProtocols = SslProtocols.Tls12,
            }, ct);

            var key = WebSocketHandshake.NewKey();
            await ssl.WriteAsync(Encoding.ASCII.GetBytes(WebSocketHandshake.Request(uri, key, userAgent)), ct);
            var response = await ReadHeadersAsync(ssl, ct);
            var problem = WebSocketHandshake.Validate(response, key);
            if (problem != null) throw new WebSocketException($"Realtime: {problem}");

            // Потік (і сокет) закриє сам WebSocket при Dispose.
            return WebSocket.CreateFromStream(ssl, isServer: false, subProtocol: null, keepAliveInterval: TimeSpan.FromSeconds(30));
        }
        catch
        {
            tcp.Dispose();
            throw;
        }
    }

    /// <summary>Заголовки відповіді до «\r\n\r\n» — по байту, щоб не з'їсти перший кадр WebSocket.</summary>
    private static async Task<string> ReadHeadersAsync(Stream stream, CancellationToken ct)
    {
        var buf = new List<byte>(512);
        var one = new byte[1];
        while (buf.Count < 16 * 1024)
        {
            if (await stream.ReadAsync(one, ct) == 0) throw new WebSocketException("Realtime: сервер закрив з'єднання");
            buf.Add(one[0]);
            var n = buf.Count;
            if (n >= 4 && buf[n - 4] == '\r' && buf[n - 3] == '\n' && buf[n - 2] == '\r' && buf[n - 1] == '\n')
                return Encoding.ASCII.GetString(buf.ToArray(), 0, n - 4);
        }
        throw new WebSocketException("Realtime: задовгі заголовки відповіді");
    }
}
