package ua.chudo.scanner.ui.scan

import com.google.mlkit.vision.barcode.common.Barcode

/** Як приймати прочитаний код: одразу, після другого однакового кадру чи відкинути як хибний. */
internal enum class ScanTrust { NOW, CONFIRM, REJECT }

/** Контрольна цифра GTIN (EAN-8, UPC-A, EAN-13, ITF-14): з правого краю ваги 3,1,3,1… */
internal fun gtinValid(code: String): Boolean {
    if (code.length !in setOf(8, 12, 13, 14) || !code.all(Char::isDigit)) return false
    val body = code.dropLast(1)
    val sum = body.reversed().withIndex().sumOf { (i, c) -> (c - '0') * if (i % 2 == 0) 3 else 1 }
    return (10 - sum % 10) % 10 == code.last() - '0'
}

/**
 * EAN / UPC / ITF-14 з правильною контрольною цифрою — одразу, з одного кадру (швидше, без «ловлі» кадрів).
 * Code 128 / 39 / 93 / Codabar і UPC-E — після двох однакових кадрів (контрольної цифри, яку можна
 * перевірити тут, у них немає). Код із неправильною контрольною цифрою — хибне прочитання, відкидаємо.
 */
internal fun scanTrust(format: Int, raw: String): ScanTrust {
    val v = raw.trim()
    if (v.isEmpty()) return ScanTrust.REJECT
    val digits = v.all(Char::isDigit)
    return when (format) {
        Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A ->
            if (gtinValid(v)) ScanTrust.NOW else ScanTrust.REJECT
        Barcode.FORMAT_UPC_E -> if (digits && v.length in 6..8) ScanTrust.CONFIRM else ScanTrust.REJECT
        // ITF на коробках: 14 цифр — GTIN із контрольною; короткі ITF часто «бачаться» в смугастому фоні.
        Barcode.FORMAT_ITF -> when {
            !digits || v.length < 6 || v.length % 2 != 0 -> ScanTrust.REJECT
            v.length == 14 -> if (gtinValid(v)) ScanTrust.NOW else ScanTrust.REJECT
            else -> ScanTrust.CONFIRM
        }
        Barcode.FORMAT_CODE_128 -> ScanTrust.CONFIRM
        Barcode.FORMAT_CODE_39, Barcode.FORMAT_CODE_93, Barcode.FORMAT_CODABAR ->
            if (v.length >= 4) ScanTrust.CONFIRM else ScanTrust.REJECT
        else -> ScanTrust.REJECT
    }
}

/** З усіх кодів у кадрі — найнадійніший: спершу той, що можна прийняти одразу. */
internal fun pickScan(codes: List<Pair<Int, String?>>): Pair<String, ScanTrust>? =
    codes.mapNotNull { (format, raw) ->
        val v = raw?.trim().orEmpty()
        scanTrust(format, v).takeIf { it != ScanTrust.REJECT }?.let { v to it }
    }.minByOrNull { (_, trust) -> trust.ordinal }

/** Приймати код: надійний — з першого кадру, решта — коли збігся з попереднім кадром. */
internal fun acceptScan(picked: Pair<String, ScanTrust>?, previous: String?): String? =
    picked?.takeIf { (value, trust) -> trust == ScanTrust.NOW || value == previous }?.first

/** Темно в кадрі: середня яскравість (0–255) нижче за цю — пропонуємо ліхтарик. */
internal const val DARK_LUMA = 40

/** Кадр Y (яскравість) → негатив у NV21: світлий штрихкод на темному тлі ML Kit читає лише так. */
internal fun invertLuma(y: ByteArray, width: Int, height: Int, rowStride: Int, out: ByteArray) {
    for (row in 0 until height) {
        val src = row * rowStride
        val dst = row * width
        for (col in 0 until width) out[dst + col] = (255 - (y[src + col].toInt() and 0xFF)).toByte()
    }
}

/** Середня яскравість за кожним 8-м пікселем кожного 8-го рядка. */
internal fun lumaMean(y: ByteArray, width: Int, height: Int, rowStride: Int): Int {
    var sum = 0L
    var n = 0
    var row = 0
    while (row < height) {
        var col = 0
        val base = row * rowStride
        while (col < width) { sum += y[base + col].toInt() and 0xFF; n++; col += 8 }
        row += 8
    }
    return if (n == 0) 255 else (sum / n).toInt()
}
