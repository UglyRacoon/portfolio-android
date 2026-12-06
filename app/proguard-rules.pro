# Минификация выключена (isMinifyEnabled = false), правила нужны только на случай её включения.

# PDFBox-Android: необязательный декодер JPEG2000 отсутствует в сборке.
-dontwarn com.gemalto.jp2.**
-dontwarn org.apache.pdfbox.**
-keep class com.tom_roush.pdfbox.** { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class ru.portfolio.app.** {
    *** Companion;
}
-keepclasseswithmembers class ru.portfolio.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
