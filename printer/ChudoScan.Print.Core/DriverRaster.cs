namespace ChudoScan.Print.Core;

public sealed record RasterPage(int Width, int Height, int Copies, byte[] Bits);

/// <summary>WPR1: magic, media byte, big-endian count and page headers (width, height, copies), PackBits raster per page.</summary>
public sealed record DriverRaster(bool Label, IReadOnlyList<RasterPage> Pages)
{
    public const string Language = "WINDOWS";

    public static DriverRaster Decode(byte[] data)
    {
        using var raster = new MemoryStream(data);
        Span<byte> header = stackalloc byte[4];
        ReadExactly(raster, header);
        if (!header.SequenceEqual("WPR1"u8)) throw InvalidJob();
        var media = raster.ReadByte();
        if (media is not (0 or 1)) throw InvalidJob();
        var label = media == 1;
        var pageCount = ReadInt(raster);
        if (pageCount is < 1 or > 100) throw InvalidJob();
        var pages = new List<RasterPage>(pageCount);
        var totalBytes = 0;
        var totalCopies = 0;
        for (var index = 0; index < pageCount; index++)
        {
            var width = ReadInt(raster);
            var height = ReadInt(raster);
            var copies = ReadInt(raster);
            if (width < 1 || height < 1 || width > 3600 || height > 3600 || copies is < 1 or > 1000 ||
                (label && (width > 640 || height > 640))) throw InvalidJob();
            var length = (width + 7) / 8 * height;
            totalBytes += length;
            totalCopies += copies;
            if (totalBytes > 32_000_000 || totalCopies > 1000) throw InvalidJob();
            var bits = new byte[length];
            ReadBits(raster, bits);
            pages.Add(new(width, height, copies, bits));
        }
        if (raster.ReadByte() != -1) throw InvalidJob();
        return new(label, pages);
    }

    private static void ReadBits(Stream stream, Span<byte> output)
    {
        while (!output.IsEmpty)
        {
            var control = stream.ReadByte();
            if (control is -1 or 128) throw InvalidJob();
            var length = control < 128 ? control + 1 : 257 - control;
            if (length > output.Length) throw InvalidJob();
            if (control < 128) ReadExactly(stream, output[..length]);
            else
            {
                var value = stream.ReadByte();
                if (value < 0) throw InvalidJob();
                output[..length].Fill((byte)value);
            }
            output = output[length..];
        }
    }

    private static int ReadInt(Stream stream)
    {
        Span<byte> bytes = stackalloc byte[4];
        ReadExactly(stream, bytes);
        return System.Buffers.Binary.BinaryPrimitives.ReadInt32BigEndian(bytes);
    }

    /// <summary>Stream.ReadExactly з'явився лише в .NET 7, а збірка для Windows 7 — на .NET 6.</summary>
    private static void ReadExactly(Stream stream, Span<byte> buffer)
    {
        while (!buffer.IsEmpty)
        {
            var read = stream.Read(buffer);
            if (read == 0) throw InvalidJob();
            buffer = buffer[read..];
        }
    }

    private static InvalidDataException InvalidJob() => new("Некоректне завдання друку через драйвер Windows.");
}
