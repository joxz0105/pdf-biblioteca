package app.pdfbiblioteca.library

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

object Formatters {
    private val spanish: Locale = Locale.forLanguageTag("es")
    private val months = arrayOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024L * 1024 -> String.format(spanish, "%.0f KB", bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> String.format(spanish, "%.1f MB", bytes / (1024.0 * 1024))
        else -> String.format(spanish, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    }

    fun date(epochMillis: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when {
            d == today -> "Hoy"
            d == today.minusDays(1) -> "Ayer"
            d.year == today.year -> "${d.dayOfMonth} ${months[d.monthValue - 1]}"
            else -> "${d.dayOfMonth} ${months[d.monthValue - 1]} ${d.year}"
        }
    }

    fun displayName(name: String): String =
        if (name.endsWith(".pdf", ignoreCase = true)) name.dropLast(4) else name
}
