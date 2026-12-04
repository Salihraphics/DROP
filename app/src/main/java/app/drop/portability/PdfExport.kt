package app.drop.portability

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import app.drop.data.Note
import app.drop.richtext.BlockType
import app.drop.richtext.DropMarkdown
import app.drop.richtext.InlineStyle
import java.io.OutputStream

/** A note as an A4 PDF for reading and printing, with its headings, lists and inline styles. */
object PdfExport {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 48
    private const val WIDTH = PAGE_W - 2 * MARGIN

    interface PageSink {
        fun startPage(number: Int, width: Int, height: Int): Canvas

        fun finishPage()
    }

    /** Writes [note] to [output]; returns the number of pages. */
    fun write(note: Note, output: OutputStream): Int {
        val pdf = PdfDocument()
        try {
            var page: PdfDocument.Page? = null
            val pages = render(
                note,
                object : PageSink {
                    override fun startPage(number: Int, width: Int, height: Int): Canvas =
                        pdf.startPage(PdfDocument.PageInfo.Builder(width, height, number).create()).also { page = it }.canvas

                    override fun finishPage() {
                        page?.let { pdf.finishPage(it) }
                        page = null
                    }
                },
            )
            pdf.writeTo(output)
            return pages
        } finally {
            pdf.close()
        }
    }

    fun render(note: Note, sink: PageSink): Int {
        val doc = DropMarkdown.docOf(note.body, note.format)
        val numbers = DropMarkdown.numbering(doc)
        var pageNumber = 0
        var canvas: Canvas? = null
        var y = 0f

        fun newPage() {
            if (canvas != null) sink.finishPage()
            pageNumber++
            canvas = sink.startPage(pageNumber, PAGE_W, PAGE_H)
            y = MARGIN.toFloat()
        }

        fun draw(layout: StaticLayout, spaceAfter: Float) {
            for (line in 0 until layout.lineCount) {
                val top = layout.getLineTop(line)
                val bottom = layout.getLineBottom(line)
                if (canvas == null || y + (bottom - top) > PAGE_H - MARGIN) newPage()
                val c = canvas!!
                c.save()
                c.translate(MARGIN.toFloat(), y - top)
                c.clipRect(0, top, WIDTH, bottom)
                layout.draw(c)
                c.restore()
                y += bottom - top
            }
            y += spaceAfter
        }

        newPage()
        if (note.title.isNotBlank()) draw(layout(note.title.trim(), 22f, bold = true), 12f)
        for (line in doc.blocks.indices) {
            val block = doc.blocks[line]
            val start = doc.lineStarts[line]
            val text = doc.lineText(line)
            val prefix = DropMarkdown.prefix(block, numbers[line])
            val s = SpannableStringBuilder(prefix).append(text)
            val shift = prefix.length - start
            for (span in doc.spans) {
                if (span.end <= start || span.start >= start + text.length) continue
                val a = maxOf(span.start, start) + shift
                val b = minOf(span.end, start + text.length) + shift
                val what: List<Any> = when (span.style) {
                    InlineStyle.Bold -> listOf(StyleSpan(Typeface.BOLD))
                    InlineStyle.Italic -> listOf(StyleSpan(Typeface.ITALIC))
                    InlineStyle.Strike -> listOf(StrikethroughSpan())
                    InlineStyle.Code -> listOf(TypefaceSpan("monospace"))
                    InlineStyle.Link -> listOf(URLSpan(span.url ?: ""), UnderlineSpan(), ForegroundColorSpan(Color.rgb(26, 86, 176)))
                }
                what.forEach { s.setSpan(it, a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            }
            if (block.type == BlockType.Check && block.checked) s.setSpan(StrikethroughSpan(), prefix.length, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val shown: CharSequence = if (s.isEmpty()) " " else s
            val l = when (block.type) {
                BlockType.H1 -> layout(shown, 18f, bold = true)
                BlockType.H2 -> layout(shown, 15f, bold = true)
                BlockType.H3 -> layout(shown, 13f, bold = true)
                BlockType.Code -> layout(shown, 10f, mono = true)
                BlockType.Quote -> layout(shown, 11.5f, color = Color.DKGRAY)
                else -> layout(shown, 11.5f)
            }
            draw(l, if (block.type == BlockType.H1 || block.type == BlockType.H2) 4f else 1f)
        }
        if (canvas != null) sink.finishPage()
        return pageNumber
    }

    private fun layout(text: CharSequence, size: Float, bold: Boolean = false, mono: Boolean = false, color: Int = Color.BLACK): StaticLayout {
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(if (mono) Typeface.MONOSPACE else Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, WIDTH)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.15f)
            .build()
    }
}
