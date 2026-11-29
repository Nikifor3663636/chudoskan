package ua.chudo.shared.print

/** Простий буфер байтів (без java.io) — для iPhone і вебу. */
class Bytes(initial: Int = 1024) {
    private var buf = ByteArray(initial)
    var size = 0
        private set

    private fun ensure(extra: Int) {
        if (size + extra <= buf.size) return
        buf = buf.copyOf(maxOf(buf.size * 2, size + extra))
    }

    fun write(b: Int) { ensure(1); buf[size++] = b.toByte() }

    fun write(src: ByteArray, from: Int = 0, len: Int = src.size - from) {
        ensure(len)
        src.copyInto(buf, size, from, from + len)
        size += len
    }

    /** Команди принтера — лише ASCII (ISO-8859-1). */
    fun ascii(s: String) { ensure(s.length); s.forEach { buf[size++] = it.code.toByte() } }

    fun toByteArray(): ByteArray = buf.copyOf(size)
}

/**
 * HP PCL 5 растр для Brother (HL-L2360DN, MFC-L2700DW: емуляція PCL) — той самий, що на Android.
 * Сторінка A4 300 dpi, біт 1 — точка друкується, рядки стиснуті TIFF PackBits (`ESC *b2M`),
 * порожні рядки пропускаються (`ESC *b#Y`). Завдання загорнуте в PJL, щоб принтер сам увімкнув PCL.
 */
class PclRaster(
    /** Лівий край логічної сторінки PCL від краю аркуша A4 portrait при 300 dpi. */
    private val logicalOffsetDots: Int = A4_LOGICAL_OFFSET,
    private val logicalWidthDots: Int = A4_LOGICAL_WIDTH,
) {
    fun render(job: PrintJob): ByteArray {
        val out = Bytes(64 * 1024)
        out.ascii("$ESC%-12345X@PJL JOB NAME=\"ChudoScan\"\r\n@PJL ENTER LANGUAGE=PCL\r\n")
        out.ascii("${ESC}E$ESC&l26A$ESC&l0O$ESC&l0E$ESC*t300R")
        job.pages.forEach { (img, copies) ->
            out.ascii("$ESC&l${copies.coerceIn(1, 99)}X")
            page(out, img)
            out.write(0x0C)
        }
        out.ascii("${ESC}E$ESC%-12345X@PJL EOJ NAME=\"ChudoScan\"\r\n$ESC%-12345X")
        return out.toByteArray()
    }

    private fun page(out: Bytes, img: MonoImage) {
        val from = minOf(logicalOffsetDots, img.width)
        val width = minOf(img.width - from, logicalWidthDots)
        val rowBytes = (width + 7) / 8
        out.ascii("$ESC*p0x0Y$ESC*r${width}S$ESC*r${img.height}T$ESC*b2M$ESC*r1A")
        val row = ByteArray(rowBytes)
        var skipped = 0
        for (y in 0 until img.height) {
            shiftRow(img, y, from, width, row)
            var n = rowBytes
            while (n > 0 && row[n - 1].toInt() == 0) n--
            if (n == 0) { skipped++; continue }
            if (skipped > 0) { out.ascii("$ESC*b${skipped}Y"); skipped = 0 }
            val packed = PackBits.encode(row, n)
            out.ascii("$ESC*b${packed.size}W")
            out.write(packed)
        }
        out.ascii("$ESC*rC")
    }

    private fun shiftRow(img: MonoImage, y: Int, from: Int, width: Int, dst: ByteArray) {
        dst.fill(0)
        if (from % 8 == 0) {
            val start = y * img.bytesPerRow + from / 8
            val len = minOf(dst.size, img.bytesPerRow - from / 8)
            img.data.copyInto(dst, 0, start, start + len)
            if (width % 8 != 0) dst[dst.size - 1] = (dst[dst.size - 1].toInt() and (0xFF shl (8 - width % 8))).toByte()
            return
        }
        for (x in 0 until width) if (img.isBlack(from + x, y)) dst[x / 8] = (dst[x / 8].toInt() or (0x80 ushr (x % 8))).toByte()
    }

    companion object {
        const val ESC = '\u001B'
        const val A4_LOGICAL_OFFSET = 71
        const val A4_LOGICAL_WIDTH = 2338
    }
}

/** TIFF PackBits (PCL compression method 2). */
object PackBits {
    fun encode(src: ByteArray, len: Int = src.size): ByteArray {
        val out = Bytes(len + len / 128 + 1)
        var i = 0
        while (i < len) {
            var run = 1
            while (i + run < len && run < 128 && src[i + run] == src[i]) run++
            if (run >= 2) {
                out.write(1 - run)
                out.write(src[i].toInt())
                i += run
                continue
            }
            val start = i
            while (i < len && i - start < 128 && !(i + 1 < len && src[i] == src[i + 1])) i++
            out.write(i - start - 1)
            out.write(src, start, i - start)
        }
        return out.toByteArray()
    }
}

/** Носій Godex магазину (самотест G500: `^W40 ^Q24,2`) — як на Android; щільність і швидкість — лише якщо задав адмін. */
data class EzplSettings(val widthMm: Int = 40, val lengthMm: Int = 24, val gapMm: Int = 2, val darkness: Int? = null, val speed: Int? = null)

/** Godex EZPL: уся етикетка — одна 1-бітна картинка (`Q0,0,байти,точки`), як на Android. */
class EzplGraphic(private val s: EzplSettings = EzplSettings()) {
    fun render(job: PrintJob): ByteArray {
        val out = Bytes(16 * 1024)
        job.pages.forEach { (img, copies) ->
            out.ascii(header(copies))
            out.ascii("Q0,0,${img.bytesPerRow},${img.height}\r\n")
            out.write(img.data)
            out.ascii("\r\nE\r\n")
        }
        return out.toByteArray()
    }

    fun header(copies: Int): String = buildString {
        append(if (s.gapMm > 0) "^Q${s.lengthMm},${s.gapMm}\r\n" else "^Q${s.lengthMm},0,0\r\n")
        append("^W${s.widthMm}\r\n")
        s.darkness?.let { append("^H${it.coerceIn(0, 19).toString().padStart(2, '0')}\r\n") }
        s.speed?.let { append("^S${it.coerceIn(2, 7)}\r\n") }
        append("^P${copies.coerceIn(1, 32767)}\r\n")
        append("^L\r\n")
    }
}
