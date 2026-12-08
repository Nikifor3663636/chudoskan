package ua.chudo.scanner.data

data class TerminalPaymentDraft(val amountKop: Long, val currency: String = "UAH") {
    companion object {
        fun fromCart(lines: List<CartLine>): TerminalPaymentDraft? {
            if (lines.isEmpty() || lines.any { it.loading || it.failed || it.priceKop == null || it.priceKop < 0 || it.qty <= 0 }) return null
            val total = try {
                lines.fold(0L) { sum, line ->
                    Math.addExact(sum, Math.multiplyExact(line.priceKop!!, line.qty.toLong()))
                }
            } catch (_: ArithmeticException) {
                return null
            }
            return total.takeIf { it > 0 }?.let { TerminalPaymentDraft(it) }
        }
    }
}

/** Велика сума на екрані «Сума для термінала»: «739» або «739,50» і слово під нею («гривня / гривні / гривень»). */
fun terminalAmount(kop: Long): Pair<String, String> {
    val whole = kop / 100
    val rest = kop % 100
    val number = whole.toString().reversed().chunked(3).joinToString(" ").reversed() + if (rest != 0L) "," + rest.toString().padStart(2, '0') else ""
    val word = when {
        rest != 0L -> "гривні"
        whole % 100 in 11..14 -> "гривень"
        whole % 10 == 1L -> "гривня"
        whole % 10 in 2..4 -> "гривні"
        else -> "гривень"
    }
    return number to word
}
