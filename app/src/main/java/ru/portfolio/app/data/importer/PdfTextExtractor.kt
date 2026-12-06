package ru.portfolio.app.data.importer

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.StringWriter
import kotlin.math.abs
import kotlin.math.max

/** Ячейка строки: фрагмент текста, расположенный компактно по оси X. */
data class PdfCell(val text: String, val x: Float, val xEnd: Float) {
    val center: Float get() = (x + xEnd) / 2f
}

/** Визуальная строка страницы: ячейки отсортированы по X. Y растёт сверху вниз. */
data class PdfLine(
    val page: Int,
    val y: Float,
    val height: Float,
    val cells: List<PdfCell>
) {
    val text: String get() = cells.joinToString(" ") { it.text }
}

data class PdfPageText(val number: Int, val lines: List<PdfLine>)

data class PdfExtraction(
    val pages: List<PdfPageText>,
    val error: String? = null
) {
    val lines: List<PdfLine> get() = pages.flatMap { it.lines }
}

/**
 * Обёртка над PDFBox: собирает глифы с координатами, группирует их в строки по Y
 * и в ячейки (колонки) по X. Никогда не бросает исключений — ошибка попадает в [PdfExtraction.error].
 */
object PdfTextExtractor {

    private class Glyph(
        val page: Int,
        val text: String,
        val x: Float,
        val xEnd: Float,
        val y: Float,
        val size: Float
    )

    private class GlyphCollector : PDFTextStripper() {
        val glyphs = ArrayList<Glyph>()

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            if (textPositions == null) return
            val page = currentPageNo
            for (tp in textPositions) {
                val u = tp.unicode ?: continue
                if (u.isBlank()) continue
                val size = when {
                    tp.fontSizeInPt > 0f -> tp.fontSizeInPt
                    tp.heightDir > 0f -> tp.heightDir
                    else -> 8f
                }
                val x = tp.xDirAdj
                val w = tp.widthDirAdj
                glyphs.add(Glyph(page, u, x, x + w, tp.yDirAdj, size))
            }
        }
    }

    /**
     * @param columnGapEm разрыв между глифами (в кегле шрифта), начиная с которого начинается новая ячейка.
     */
    fun extract(bytes: ByteArray, columnGapEm: Float = 0.6f): PdfExtraction {
        var doc: PDDocument? = null
        return try {
            doc = PDDocument.load(bytes)
            if (doc.isEncrypted) {
                runCatching { doc.setAllSecurityToBeRemoved(true) }
            }
            val collector = GlyphCollector()
            collector.sortByPosition = true
            collector.getText(doc)
            val pages = collector.glyphs
                .groupBy { it.page }
                .toSortedMap()
                .map { (number, glyphs) -> buildPage(number, glyphs, columnGapEm) }
            PdfExtraction(pages)
        } catch (t: Throwable) {
            PdfExtraction(emptyList(), t.message ?: t.javaClass.simpleName)
        } finally {
            runCatching { doc?.close() }
        }
    }

    private fun buildPage(number: Int, glyphs: List<Glyph>, gapEm: Float): PdfPageText {
        val sorted = glyphs.sortedWith(compareBy<Glyph>({ it.y }, { it.x }))
        val groups = ArrayList<MutableList<Glyph>>()
        var sumY = 0f
        for (g in sorted) {
            val cur = groups.lastOrNull()
            val tol = max(1.5f, g.size * 0.4f)
            if (cur != null && abs(g.y - sumY / cur.size) <= tol) {
                cur.add(g)
                sumY += g.y
            } else {
                groups.add(mutableListOf(g))
                sumY = g.y
            }
        }
        val lines = groups.mapNotNull { lineFrom(number, it, gapEm) }
        return PdfPageText(number, lines)
    }

    private fun lineFrom(page: Int, group: List<Glyph>, gapEm: Float): PdfLine? {
        val gl = group.sortedBy { it.x }
        val cells = ArrayList<PdfCell>()
        val sb = StringBuilder()
        var cellStart = 0f
        var prevEnd = 0f
        var lastText = ""
        var lastX = Float.NaN

        fun flush() {
            val t = sb.toString().replace('\u00A0', ' ').trim()
            if (t.isNotEmpty()) cells.add(PdfCell(t, cellStart, prevEnd))
            sb.setLength(0)
        }

        for (g in gl) {
            // дубли глифов (имитация жирного шрифта наложением)
            if (g.text == lastText && !lastX.isNaN() && abs(g.x - lastX) < 0.3f) continue
            if (sb.isEmpty()) {
                cellStart = g.x
                sb.append(g.text)
                prevEnd = g.xEnd
            } else {
                val gap = g.x - prevEnd
                when {
                    gap > g.size * gapEm -> {
                        flush()
                        cellStart = g.x
                        sb.append(g.text)
                        prevEnd = g.xEnd
                    }
                    gap > g.size * 0.12f -> {
                        sb.append(' ').append(g.text)
                        prevEnd = max(prevEnd, g.xEnd)
                    }
                    else -> {
                        sb.append(g.text)
                        prevEnd = max(prevEnd, g.xEnd)
                    }
                }
            }
            lastText = g.text
            lastX = g.x
        }
        flush()
        if (cells.isEmpty()) return null
        val y = group.map { it.y }.average().toFloat()
        val h = group.map { it.size }.average().toFloat()
        return PdfLine(page, y, h, cells)
    }

    /** Простой текст страницы (для отладки). */
    fun plainText(bytes: ByteArray): String {
        var doc: PDDocument? = null
        return try {
            doc = PDDocument.load(bytes)
            val w = StringWriter()
            PDFTextStripper().apply { sortByPosition = true }.writeText(doc, w)
            w.toString()
        } catch (t: Throwable) {
            ""
        } finally {
            runCatching { doc?.close() }
        }
    }
}
