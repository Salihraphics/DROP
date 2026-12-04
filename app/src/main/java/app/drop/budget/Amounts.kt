package app.drop.budget

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** One line of a note that ends with an amount, e.g. "Kira 12.000 ₺" or "- Market: 3.450,50". */
data class AmountLine(val line: Int, val label: String, val amount: BigDecimal, val currency: String?)

/** The sum of a note's amount lines in one currency. */
data class AmountTotal(val currency: String, val total: BigDecimal, val lines: Int)

data class NoteTotals(val totals: List<AmountTotal>, val ignored: Int) {
    val isEmpty: Boolean get() = totals.isEmpty()
}

/**
 * Adds up a note's amount lines, a little like a paper budget: every line that ends with an amount
 * counts, the label before it says what it is for.
 *
 * To keep ordinary notes (dates, versions, phone numbers) from turning into sums, nothing is added
 * unless at least one line names a currency (₺, TL, $, €, £, or a code like EUR). With one currency
 * in the note, lines without one count in it; with several, each currency is totalled on its own and
 * lines without one are left out (and counted in [NoteTotals.ignored]). Lines labelled as a total
 * ("Toplam", "Total", "=") are never added, so writing the total yourself doesn't double it.
 *
 * Numbers can be written the Turkish way (12.000 / 3.450,50) or the English way (12,000 / 3,450.50):
 * with both marks the last one is the decimal mark; a lone mark followed by exactly three digits
 * groups thousands, otherwise it is the decimal mark.
 */
object Amounts {
    private val CURRENCIES = linkedMapOf(
        "₺" to "₺", "tl" to "₺", "try" to "₺",
        "$" to "$", "usd" to "$",
        "€" to "€", "eur" to "€",
        "£" to "£", "gbp" to "£",
    )
    private const val CUR = """(₺|\$|€|£|TL|TRY|USD|EUR|GBP)"""
    private const val NUM = """([-−+]?\d{1,3}(?:[.,  ]\d{3})+(?:[.,]\d{1,2})?|[-−+]?\d+(?:[.,]\d{1,2})?)"""

    /** Label, then an amount with the currency before or after it, at the end of the line. */
    private val LINE = Regex(
        """^(.*?\S)[\s:=]+(?:$CUR\s?$NUM|$NUM\s?$CUR?)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val LIST_MARK = Regex("""^\s*(?:[-*•]\s+(?:\[[ xX]]\s+)?|[☐☑]\s*|\d+[.)]\s+)""")
    private val TOTAL_LABEL = Regex("""^(=+|toplam|genel toplam|total|sum|grand total|kalan|balance)\s*:?$""", RegexOption.IGNORE_CASE)

    fun lines(text: String): List<AmountLine> = text.lines().mapIndexedNotNull { i, raw ->
        val line = raw.replace(LIST_MARK, "").trim()
        val m = LINE.find(line) ?: return@mapIndexedNotNull null
        val label = m.groupValues[1].trim().trimEnd(':', '=').trim()
        val currency = (m.groupValues[2].ifEmpty { m.groupValues[5] }).takeIf { it.isNotEmpty() }?.let { CURRENCIES[it.lowercase(Locale.ROOT)] }
        val number = m.groupValues[3].ifEmpty { m.groupValues[4] }
        if (label.isEmpty() || label.last().isDigit() && number.first().isDigit() && currency == null) return@mapIndexedNotNull null
        // "14:30", "v1.2.3" and the like are not amounts.
        if (Regex("""\d[:/.]$""").containsMatchIn(label)) return@mapIndexedNotNull null
        val amount = parseNumber(number) ?: return@mapIndexedNotNull null
        AmountLine(i, label, amount, currency)
    }

    fun totals(text: String): NoteTotals {
        val all = lines(text).filterNot { TOTAL_LABEL.matches(it.label) }
        val currencies = all.mapNotNull { it.currency }.distinct()
        if (currencies.isEmpty()) return NoteTotals(emptyList(), 0)
        val single = currencies.singleOrNull()
        val counted = all.mapNotNull { l -> (l.currency ?: single)?.let { it to l } }
        val totals = counted.groupBy({ it.first }, { it.second }).map { (cur, ls) ->
            AmountTotal(cur, ls.fold(BigDecimal.ZERO) { acc, l -> acc + l.amount }, ls.size)
        }.sortedBy { currencies.indexOf(it.currency) }
        return NoteTotals(totals, all.size - counted.size)
    }

    /** See the class comment for the rules. */
    fun parseNumber(raw: String): BigDecimal? {
        var t = raw.replace('−', '-').replace("+", "").replace(' ', ' ').replace(" ", "")
        val negative = t.startsWith("-")
        t = t.removePrefix("-")
        val lastDot = t.lastIndexOf('.')
        val lastComma = t.lastIndexOf(',')
        val normalized = when {
            lastDot >= 0 && lastComma >= 0 -> {
                val decimal = if (lastDot > lastComma) '.' else ','
                val group = if (decimal == '.') ',' else '.'
                t.replace(group.toString(), "").replace(decimal, '.')
            }
            lastDot >= 0 || lastComma >= 0 -> {
                val mark = if (lastDot >= 0) '.' else ','
                val count = t.count { it == mark }
                val after = t.length - t.lastIndexOf(mark) - 1
                if (count > 1 || after == 3) t.replace(mark.toString(), "") else t.replace(mark, '.')
            }
            else -> t
        }
        val value = normalized.toBigDecimalOrNull() ?: return null
        return if (negative) value.negate() else value
    }

    /** [amount] for display in [locale]: "12.450,50" in Turkish, "12,450.50" in English. */
    fun format(amount: BigDecimal, locale: Locale): String {
        val f = DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(locale))
        f.minimumFractionDigits = if (amount.stripTrailingZeros().scale() > 0) 2 else 0
        return f.format(amount)
    }

    /** "12.450,50 ₺" in Turkish, "₺12,450.50" otherwise. */
    fun formatMoney(amount: BigDecimal, currency: String, locale: Locale): String {
        val n = format(amount, locale)
        return if (locale.language == "tr") "$n $currency" else if (amount.signum() < 0) "-$currency${n.removePrefix("-")}" else "$currency$n"
    }
}

/** The sum of one number property over several notes, e.g. "Amount" over a project. */
data class PropertyTotal(val name: String, val key: String, val total: BigDecimal, val notes: Int)

object PropertyTotals {
    /** One total per property (by key), named as most notes name it, in name order. Values that aren't numbers are skipped. */
    fun of(properties: List<app.drop.data.NoteProperty>): List<PropertyTotal> =
        properties.filter { it.type == "number" }.groupBy { it.key }.mapNotNull { (key, ps) ->
            val values = ps.mapNotNull { p -> p.value.toBigDecimalOrNull()?.let { p to it } }
            if (values.isEmpty()) return@mapNotNull null
            val name = values.groupingBy { it.first.name }.eachCount().maxWith(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).key
            PropertyTotal(name, key, values.fold(BigDecimal.ZERO) { acc, v -> acc + v.second }, values.map { it.first.noteId }.distinct().size)
        }.sortedBy { it.name.lowercase() }
}
