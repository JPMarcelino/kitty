package com.jmarceli.kitty.data

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale

object Money {
    val CURRENCIES = listOf("EUR", "GBP", "USD", "BRL", "CHF")

    fun format(cents: Long, currency: String): String {
        val f = NumberFormat.getCurrencyInstance(Locale.getDefault())
        runCatching { f.currency = Currency.getInstance(currency) }
        f.minimumFractionDigits = 2
        return f.format(cents / 100.0)
    }

    /** Parses "4,25", "4.25", "€ 4.25" into cents; null if not a number. */
    fun parse(text: String): Long? {
        val t = text.trim().replace(Regex("[^0-9.,-]"), "")
        if (t.isEmpty()) return null
        val lastSep = maxOf(t.lastIndexOf('.'), t.lastIndexOf(','))
        val normalized = if (lastSep >= 0 && t.length - lastSep - 1 in 1..2) {
            t.substring(0, lastSep).replace(".", "").replace(",", "") + "." + t.substring(lastSep + 1)
        } else t.replace(".", "").replace(",", "")
        val v = normalized.toBigDecimalOrNull() ?: return null
        return v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }

    fun plain(cents: Long): String = "%d.%02d".format(cents / 100, kotlin.math.abs(cents % 100))
}

object Dates {
    private val short = DateTimeFormatter.ofPattern("d MMM")
    private val long = DateTimeFormatter.ofPattern("d MMM yyyy")
    private val month = DateTimeFormatter.ofPattern("MMM yyyy")

    fun short(d: LocalDate): String =
        if (d.year == LocalDate.now().year) d.format(short) else d.format(long)

    fun month(d: LocalDate): String = d.format(month)

    fun relative(d: LocalDate, today: LocalDate = LocalDate.now()): String {
        val n = ChronoUnit.DAYS.between(today, d)
        return when {
            n == 0L -> "today"
            n == 1L -> "tomorrow"
            n == -1L -> "yesterday"
            n in 2..6 -> "in $n days"
            n in -6..-2 -> "${-n} days ago"
            else -> short(d)
        }
    }

    fun ago(millis: Long, now: Long = System.currentTimeMillis()): String {
        val s = (now - millis) / 1000
        return when {
            s < 60 -> "just now"
            s < 3600 -> "${s / 60} min ago"
            s < 86400 -> "${s / 3600} h ago"
            s < 7 * 86400 -> "${s / 86400} d ago"
            else -> short(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        }
    }
}
