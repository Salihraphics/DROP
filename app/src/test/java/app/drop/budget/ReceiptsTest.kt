package app.drop.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/** The total offered from a scanned receipt is the amount to pay, never a subtotal, tax or date. */
class ReceiptsTest {
    private fun total(text: String) = Receipts.totalOf(text)?.amount?.stripTrailingZeros()?.toPlainString()

    @Test
    fun turkishReceipt() {
        val text = """
            MİGROS TİCARET A.Ş.
            TARİH: 04.12.2026  SAAT: 18:42
            FİŞ NO: 0047
            SÜT 1 LT            *32,50
            EKMEK               *15,00
            PEYNİR              *198,40
            ARA TOPLAM          *245,90
            TOPKDV              *18,22
            TOPLAM              *245,90
            NAKİT               *300,00
            PARA ÜSTÜ           *54,10
        """.trimIndent()
        assertEquals("245.9", total(text))
    }

    @Test
    fun genelToplamBeatsToplamAndThousandsWork() {
        assertEquals("1245.9", total("TOPLAM 1.100,00\nİNDİRİM -50,00\nGENEL TOPLAM: 1.245,90 TL"))
    }

    @Test
    fun englishReceiptAndASplitColumn() {
        assertEquals("23.45", total("Coffee 3.50\nSubtotal 21.70\nTax 1.75\nTotal\n23.45\nCard 23.45"))
        assertEquals("12.5", total("AMOUNT DUE $12.50"))
    }

    @Test
    fun nothingWhenThereIsNoTotal() {
        assertNull(Receipts.totalOf("Meeting notes\nTotal attendance 14\nDate 04.12.2026"))
        assertNull(Receipts.totalOf(""))
        assertEquals(BigDecimal("7.00"), Receipts.totalOf("TOPLAM 7,00")!!.amount)
        assertEquals("1245.9", total("TOPLAM *1245,90")) // no thousands mark
        assertEquals("1245.9", total("TOPLAM 1 kalem\n1245,90 TL"))
    }
}
