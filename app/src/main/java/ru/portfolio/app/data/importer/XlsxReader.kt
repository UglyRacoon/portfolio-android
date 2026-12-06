package ru.portfolio.app.data.importer

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

class XlsxException(message: String) : Exception(message)

object XlsxReader {
    private const val MAX_ENTRY = 80L * 1024 * 1024
    private const val MAX_ROWS = 200_000
    private const val MAX_COLS = 256

    fun read(bytes: ByteArray): List<RawTable> = read(ByteArrayInputStream(bytes))

    fun read(input: InputStream): List<RawTable> {
        val parts = HashMap<String, ByteArray>()
        try {
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    val name = e.name.removePrefix("/")
                    if (!e.isDirectory && isWanted(name)) parts[name] = readLimited(zip)
                    e = zip.nextEntry
                }
            }
        } catch (e: IOException) {
            throw XlsxException("Файл не читается как XLSX (повреждён или старый формат .xls)")
        }
        if (parts.isEmpty()) throw XlsxException("Файл не похож на XLSX: нет данных книги")
        val shared = parts["xl/sharedStrings.xml"]?.let { parseShared(it) } ?: emptyList()
        val sheets = resolveSheets(parts)
        if (sheets.isEmpty()) throw XlsxException("В книге нет листов")
        return sheets.mapNotNull { (name, path) ->
            parts[path]?.let { RawTable(name, parseSheet(it, shared)) }
        }.filter { it.rows.isNotEmpty() }
    }

    private fun isWanted(n: String): Boolean =
        n == "xl/workbook.xml" || n == "xl/_rels/workbook.xml.rels" || n == "xl/sharedStrings.xml" ||
            (n.startsWith("xl/worksheets/") && n.endsWith(".xml"))

    private fun readLimited(zip: ZipInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = zip.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_ENTRY) throw XlsxException("Файл слишком большой")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun pull(bytes: ByteArray): XmlPullParser {
        val p = Xml.newPullParser()
        p.setInput(ByteArrayInputStream(bytes), null)
        return p
    }

    private fun parseRels(bytes: ByteArray): Map<String, String> {
        val p = pull(bytes)
        val out = HashMap<String, String>()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && p.name == "Relationship") {
                val id = p.getAttributeValue(null, "Id")
                val target = p.getAttributeValue(null, "Target")
                if (id != null && target != null) {
                    out[id] = if (target.startsWith("/")) target.removePrefix("/") else "xl/$target"
                }
            }
            ev = p.next()
        }
        return out
    }

    private fun resolveSheets(parts: Map<String, ByteArray>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val wb = parts["xl/workbook.xml"]
        val rels = parts["xl/_rels/workbook.xml.rels"]?.let { parseRels(it) } ?: emptyMap()
        if (wb != null) {
            val p = pull(wb)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "sheet") {
                    val name = p.getAttributeValue(null, "name") ?: "Лист${out.size + 1}"
                    val state = p.getAttributeValue(null, "state")
                    var rid: String? = null
                    for (i in 0 until p.attributeCount) {
                        val an = p.getAttributeName(i)
                        if (an == "r:id" || an.endsWith(":id")) rid = p.getAttributeValue(i)
                    }
                    val target = rid?.let { rels[it] }
                    if (target != null && state != "hidden" && state != "veryHidden") out.add(name to target)
                }
                ev = p.next()
            }
        }
        if (out.isEmpty()) {
            parts.keys.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
                .sorted()
                .forEachIndexed { i, k -> out.add("Лист${i + 1}" to k) }
        }
        return out
    }

    private fun parseShared(bytes: ByteArray): List<String> {
        val p = pull(bytes)
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inSi = false
        var inT = false
        var skip = 0
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "si" -> {
                        inSi = true
                        sb.setLength(0)
                    }
                    "rPh" -> skip++
                    "t" -> inT = inSi && skip == 0
                }
                XmlPullParser.TEXT -> if (inT) sb.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "t" -> inT = false
                    "rPh" -> skip--
                    "si" -> {
                        out.add(sb.toString())
                        inSi = false
                    }
                }
            }
            ev = p.next()
        }
        return out
    }

    private fun parseSheet(bytes: ByteArray, shared: List<String>): List<List<String>> {
        val p = pull(bytes)
        val rows = ArrayList<List<String>>()
        var cur: ArrayList<String>? = null
        var col = 0
        var type = ""
        val sb = StringBuilder()
        var inV = false
        var inIs = false
        var inT = false
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> {
                        val r = p.getAttributeValue(null, "r")?.toIntOrNull()
                        val target = if (r != null) r - 1 else rows.size
                        if (target >= MAX_ROWS) throw XlsxException("Слишком много строк на листе")
                        while (rows.size < target) rows.add(emptyList())
                        cur = ArrayList()
                    }
                    "c" -> {
                        col = colIndex(p.getAttributeValue(null, "r")) ?: (cur?.size ?: 0)
                        type = p.getAttributeValue(null, "t") ?: ""
                        sb.setLength(0)
                    }
                    "v" -> inV = true
                    "is" -> inIs = true
                    "t" -> inT = inIs
                }
                XmlPullParser.TEXT -> if (inV || inT) sb.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v" -> inV = false
                    "t" -> inT = false
                    "is" -> inIs = false
                    "c" -> {
                        val row = cur
                        if (row != null && col < MAX_COLS) {
                            val value = cellValue(type, sb.toString(), shared)
                            if (value.isNotEmpty()) {
                                while (row.size <= col) row.add("")
                                row[col] = value
                            }
                        }
                    }
                    "row" -> {
                        cur?.let { r ->
                            while (r.isNotEmpty() && r.last().isEmpty()) r.removeAt(r.size - 1)
                            rows.add(r)
                        }
                        cur = null
                    }
                }
            }
            ev = p.next()
        }
        return rows
    }

    private fun cellValue(type: String, raw: String, shared: List<String>): String = when (type) {
        "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
        "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
        "e" -> ""
        "inlineStr", "str" -> raw
        else -> raw.trim()
    }

    private fun colIndex(ref: String?): Int? {
        if (ref == null) return null
        var n = 0
        var seen = false
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                n = n * 26 + (ch - 'A' + 1)
                seen = true
            } else if (ch in 'a'..'z') {
                n = n * 26 + (ch - 'a' + 1)
                seen = true
            } else break
        }
        return if (seen) n - 1 else null
    }
}
