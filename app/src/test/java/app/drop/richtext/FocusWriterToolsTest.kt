package app.drop.richtext

import org.junit.Assert.assertEquals
import org.junit.Test

/** Focus Writer's counts and outline, with 0.10.0's rules. */
class FocusWriterToolsTest {
    @Test
    fun countsFollowTheStatedRules() {
        // "don't" and "e-mail" are one word each; line breaks are not characters.
        val s = TextStats.of("I don't use e-mail.\nCall 555 now")
        assertEquals(TextStats(7, 31, 1), s)
        assertEquals(TextStats(0, 0, 0), TextStats.of(""))
        assertEquals(2, TextStats.of(List(201) { "word" }.joinToString(" ")).readingMinutes)
        assertEquals(1, TextStats.of(List(200) { "word" }.joinToString(" ")).readingMinutes)
    }

    @Test
    fun theOutlineListsHeadingsWithTheirStart() {
        val doc = DropMarkdown.parse("# Intro\nSome words\n## Details\n\n### \nmore\n### Last")
        val outline = Outline.of(doc)
        assertEquals(listOf(1 to "Intro", 2 to "Details", 3 to "Last"), outline.map { it.level to it.text })
        assertEquals(listOf(0, 2, 6), outline.map { it.line })
        assertEquals(doc.lineStarts[2], outline[1].offset)
    }
}
