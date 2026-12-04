package app.drop.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

/** Amount lines add up the way a person reading the note would add them, and ordinary notes stay ordinary. */
class AmountsTest {
    private fun bd(s: String) = BigDecimal(s)
    private fun total(text: String) = Amounts.totals(text).totals.map { it.currency to it.total.stripTrailingZeros().toPlainString() }

    @Test
    fun numbersInBothStyles() {
        val cases = mapOf(
            "12.000" to "12000", "3.450,50" to "3450.5", "12,000" to "12000", "3,450.50" to "3450.5",
            "12,5" to "12.5", "12.50" to "12.5", "1.234.567" to "1234567", "1,234,567.89" to "1234567.89",
            "12 000" to "12000", "-250" to "-250", "−250" to "-250", "+40" to "40", "0,99" to "0.99", "7" to "7",
        )
        for ((raw, want) in cases) assertEquals(raw, bd(want).stripTrailingZeros(), Amounts.parseNumber(raw)!!.stripTrailingZeros())
    }

    @Test
    fun aMonthlyBudget() {
        val note = """
            Aralık bütçesi
            Kira 12.000 ₺
            - Market: 3.450,50
            - [ ] Fatura 1.250 TL
            1. İade -500
            Toplam: 16.200,50 ₺
            Toplantı 14:30
            Tel 0532 123 45 67
        """.trimIndent()
        assertEquals(listOf("₺" to "16200.5"), total(note))
        assertEquals(listOf("Kira", "Market", "Fatura", "İade", "Toplam"), Amounts.lines(note).map { it.label })
    }

    @Test
    fun nothingIsAddedWithoutACurrency() {
        assertTrue(Amounts.totals("Shopping\nEggs 12\nMilk 2\nVersion 1.2").isEmpty)
        assertTrue(Amounts.totals("Born 1990\nMoved 2004").isEmpty)
        assertTrue(Amounts.totals("").isEmpty)
    }

    @Test
    fun currenciesBeforeOrAfterAndSeveralAtOnce() {
        assertEquals(listOf("$" to "15.5"), total("Coffee $3.50\nLunch 12 USD"))
        assertEquals(listOf("€" to "30"), total("Hotel €10\nTrain 20 EUR"))
        val mixed = Amounts.totals("Hotel 100 €\nTaxi 300 ₺\nTip 20")
        assertEquals(listOf("€" to "100", "₺" to "300"), mixed.totals.map { it.currency to it.total.toPlainString() })
        assertEquals(1, mixed.ignored)
    }

    @Test
    fun linesThatAreNotAmounts() {
        assertNull(Amounts.lines("12.000 ₺").firstOrNull()) // no label
        assertTrue(Amounts.lines("Meeting at 14:30\nRoom 12 3\nv1.2.3").isEmpty())
    }

    @Test
    fun formattedForThePhonesLanguage() {
        val tr = Locale.forLanguageTag("tr")
        assertEquals("16.200,50 ₺", Amounts.formatMoney(bd("16200.5"), "₺", tr))
        assertEquals("12.000 ₺", Amounts.formatMoney(bd("12000"), "₺", tr))
        assertEquals("$1,234.50", Amounts.formatMoney(bd("1234.5"), "$", Locale.US))
        assertEquals("-$5", Amounts.formatMoney(bd("-5"), "$", Locale.US))
    }
}
