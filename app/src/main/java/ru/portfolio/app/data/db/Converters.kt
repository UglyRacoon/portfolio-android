package ru.portfolio.app.data.db

import androidx.room.TypeConverter
import java.math.BigDecimal

class Converters {

    @TypeConverter
    fun bigDecimalToString(value: BigDecimal?): String? = value?.toPlainString()

    @TypeConverter
    fun stringToBigDecimal(value: String?): BigDecimal? {
        if (value.isNullOrBlank()) return null
        return try {
            BigDecimal(value)
        } catch (e: NumberFormatException) {
            null
        }
    }
}
