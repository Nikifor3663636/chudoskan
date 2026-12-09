using System.Security.Cryptography;
using System.Text;

namespace ChudoScan.Print.Core;

/// <summary>
/// Рукостискання WebSocket (RFC 6455) для старих Windows: там ClientWebSocket не дає увімкнути TLS 1.2,
/// тож з'єднання відкриваємо самі, а кадри веде WebSocket.CreateFromStream. Без мережі — під тести.
/// </summary>
public static class WebSocketHandshake
{
    private const string Guid = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    public static string NewKey() => Convert.ToBase64String(RandomNumberGenerator.GetBytes(16));

    /// <summary>Очікуване Sec-WebSocket-Accept для ключа клієнта.</summary>
    public static string Accept(string key) =>
        Convert.ToBase64String(SHA1.HashData(Encoding.ASCII.GetBytes(key + Guid)));

    public static string Request(Uri uri, string key, string userAgent) =>
        $"GET {uri.PathAndQuery} HTTP/1.1\r\n" +
        $"Host: {uri.Host}\r\n" +
        "Upgrade: websocket\r\n" +
        "Connection: Upgrade\r\n" +
        $"Sec-WebSocket-Key: {key}\r\n" +
        "Sec-WebSocket-Version: 13\r\n" +
        $"User-Agent: {userAgent}\r\n" +
        "\r\n";

    /// <summary>Відповідь сервера (заголовки до порожнього рядка) → null, якщо все гаразд, інакше причина.</summary>
    public static string? Validate(string response, string key)
    {
        var lines = response.Split("\r\n");
        var status = lines[0].Split(' ', 3);
        if (status.Length < 2 || !status[0].StartsWith("HTTP/1.", StringComparison.Ordinal) || status[1] != "101")
            return $"сервер відповів «{lines[0]}»";
        string? Header(string name) => lines.Skip(1)
            .Select(l => l.Split(':', 2))
            .Where(p => p.Length == 2 && p[0].Trim().Equals(name, StringComparison.OrdinalIgnoreCase))
            .Select(p => p[1].Trim())
            .FirstOrDefault();
        if (!string.Equals(Header("Upgrade"), "websocket", StringComparison.OrdinalIgnoreCase)) return "немає Upgrade: websocket";
        if (Header("Sec-WebSocket-Accept") != Accept(key)) return "невірний Sec-WebSocket-Accept";
        return null;
    }
}
