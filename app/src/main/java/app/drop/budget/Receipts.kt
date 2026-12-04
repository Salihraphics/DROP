package app.drop.budget

import java.math.BigDecimal
import java.util.Locale

/** The total found on a scanned receipt, and the line it came from. */
data class ReceiptTotal(val amount: BigDecimal, val line: String)

/**
 * Finds the amount to pay in text read from a receipt: the amount on the "GENEL TOPLAM" / "TOPLAM" /
 * "TOTAL" line (or the line under it, when the scan split the columns). Subtotals and tax lines
 * (ARA TOPLAM, TOPKDV, KDV, SUBTOTAL, TAX) are never taken. Amounts must have two decimals, as on
 * receipts, so dates and receipt numbers aren't mistaken for one.
 *
 * Text read from a photo can be wrong, so this is only ever offered as a suggestion that the
 * person checks and confirms; nothing is saved on its own.
 */
object Receipts {
    private val AMOUNT = Regex("""(?<![\d.,])(?:\d{1,3}(?:[.,]\d{3})+|\d+)[.,]\d{2}(?![.,]?\d)""")
    private val EXCLUDED = Regex("""ARA\s*TOPLAM|TOP\s*KDV|\bKDV\b|SUB\s*TOTAL|\bTAX\b|\bVAT\b|INDIRIM|DISCOUNT|PARA\s*USTU|CHANGE""")
    private val RANKS = listOf(
        3 to Regex("""GENEL\s*TOPLAM|ODENECEK|GRAND\s*TOTAL|AMOUNT\s*DUE|TOTAL\s*DUE"""),
        2 to Regex("""TOPLAM|TOTAL"""),
        1 to Regex("""\bTUTAR\b|\bAMOUNT\b"""),
    )

    fun totalOf(text: String): ReceiptTotal? {
        val lines = text.lines()
        var best: Triple<Int, Int, ReceiptTotal>? = null
        lines.forEachIndexed { i, raw ->
            val folded = fold(raw)
            if (EXCLUDED.containsMatchIn(folded)) return@forEachIndexed
            val rank = RANKS.firstOrNull { it.second.containsMatchIn(folded) }?.first ?: return@forEachIndexed
            val amount = amountIn(raw) ?: lines.getOrNull(i + 1)?.takeIf(::onlyAnAmount)?.let(::amountIn)
                ?: return@forEachIndexed
            // Higher rank wins; on a tie the later line (totals come last on a receipt).
            if (best == null || rank >= best!!.first) best = Triple(rank, i, ReceiptTotal(amount, raw.trim()))
        }
        return best?.third
    }

    /** A line holding just an amount (and maybe a currency): the other half of a split column. */
    private fun onlyAnAmount(line: String): Boolean = fold(line).replace(Regex("""\b(TL|TRY|USD|EUR|GBP)\b"""), "").none { it.isLetter() }

    private fun amountIn(line: String): BigDecimal? = AMOUNT.findAll(line).lastOrNull()?.value?.let(Amounts::parseNumber)?.takeIf { it.signum() > 0 }

    private fun fold(s: String): String = s.uppercase(Locale.forLanguageTag("tr"))
        .replace('İ', 'I').replace('Ö', 'O').replace('Ü', 'U').replace('Ş', 'S').replace('Ç', 'C').replace('Ğ', 'G')
}
