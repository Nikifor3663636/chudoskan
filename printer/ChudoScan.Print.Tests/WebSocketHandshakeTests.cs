using ChudoScan.Print.Core;
using Xunit;

namespace ChudoScan.Print.Tests;

public class WebSocketHandshakeTests
{
    // Приклад із RFC 6455, розділ 1.3.
    private const string Key = "dGhlIHNhbXBsZSBub25jZQ==";
    private const string AcceptValue = "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=";

    [Fact]
    public void AcceptFromRfc() => Assert.Equal(AcceptValue, WebSocketHandshake.Accept(Key));

    [Fact]
    public void RequestHasPathQueryAndKey()
    {
        var r = WebSocketHandshake.Request(new Uri("wss://x.supabase.co/realtime/v1/websocket?apikey=k&vsn=1.0.0"), Key, "ChudoScanPrint/1.4.0");
        Assert.StartsWith("GET /realtime/v1/websocket?apikey=k&vsn=1.0.0 HTTP/1.1\r\nHost: x.supabase.co\r\n", r);
        Assert.Contains($"Sec-WebSocket-Key: {Key}\r\n", r);
        Assert.EndsWith("\r\n\r\n", r);
    }

    [Fact]
    public void ValidResponse() =>
        Assert.Null(WebSocketHandshake.Validate(
            $"HTTP/1.1 101 Switching Protocols\r\nupgrade: WebSocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: {AcceptValue}", Key));

    [Fact]
    public void RejectsWrongStatusOrAccept()
    {
        Assert.NotNull(WebSocketHandshake.Validate("HTTP/1.1 403 Forbidden\r\nContent-Length: 0", Key));
        Assert.NotNull(WebSocketHandshake.Validate("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nSec-WebSocket-Accept: AAAA", Key));
        Assert.NotNull(WebSocketHandshake.Validate($"HTTP/1.1 101 Switching Protocols\r\nSec-WebSocket-Accept: {AcceptValue}", Key));
        Assert.NotNull(WebSocketHandshake.Validate("", Key));
    }
}
