package ru.portfolio.app.data.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private val MOSCOW_ZONE: ZoneId = ZoneId.of("Europe/Moscow")

internal fun parseIssDate(text: String?): Int? {
    if (text == null) return null
    val t = text.trim()
    if (t.length < 10) return null
    return try {
        val day = LocalDate.parse(t.substring(0, 10)).toEpochDay()
        if (day < 0) null else day.toInt()
    } catch (e: Exception) {
        null
    }
}

internal fun parseIssDateTimeMillis(text: String?): Long? {
    if (text == null) return null
    return try {
        LocalDateTime.parse(text.trim().replace(' ', 'T'))
            .atZone(MOSCOW_ZONE)
            .toInstant()
            .toEpochMilli()
    } catch (e: Exception) {
        null
    }
}

internal fun parseIssDecimal(text: String?): BigDecimal? {
    if (text == null) return null
    val t = text.trim()
    if (t.isEmpty()) return null
    return try {
        BigDecimal(t)
    } catch (e: NumberFormatException) {
        null
    }
}

class IssRow internal constructor(
    private val index: Map<String, Int>,
    private val cells: List<JsonElement>
) {
    fun str(column: String): String? {
        val i = index[column.lowercase()] ?: return null
        val element = cells.getOrNull(i) ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        val text = primitive.content.trim()
        return if (text.isEmpty()) null else text
    }

    fun dec(column: String): BigDecimal? = parseIssDecimal(str(column))

    fun dbl(column: String): Double? {
        val value = str(column)?.toDoubleOrNull() ?: return null
        return if (value.isNaN() || value.isInfinite()) null else value
    }

    fun int(column: String): Int? {
        val text = str(column) ?: return null
        return text.toIntOrNull() ?: text.toDoubleOrNull()?.toInt()
    }

    fun date(column: String): Int? = parseIssDate(str(column))

    fun millis(column: String): Long? = parseIssDateTimeMillis(str(column))
}

class IssTable internal constructor(
    columns: List<String>,
    private val data: List<List<JsonElement>>
) {
    private val index: Map<String, Int> = HashMap<String, Int>().also { map ->
        columns.forEachIndexed { i, name -> map[name.lowercase()] = i }
    }

    val size: Int get() = data.size

    fun has(column: String): Boolean = index.containsKey(column.lowercase())

    fun rows(): List<IssRow> = data.map { IssRow(index, it) }
}

object IssJson {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(text: String): Map<String, IssTable> {
        val root = try {
            json.parseToJsonElement(text)
        } catch (e: Exception) {
            throw NetworkException("Некорректный ответ MOEX ISS", null, e)
        }
        val obj = root as? JsonObject ?: throw NetworkException("Некорректный ответ MOEX ISS")
        val out = LinkedHashMap<String, IssTable>()
        for ((name, element) in obj) {
            val block = element as? JsonObject ?: continue
            val columns = block["columns"] as? JsonArray ?: continue
            val data = block["data"] as? JsonArray ?: continue
            val names = columns.map { (it as? JsonPrimitive)?.content.orEmpty() }
            val rows = data.mapNotNull { row -> (row as? JsonArray)?.toList() }
            out[name] = IssTable(names, rows)
        }
        return out
    }
}
