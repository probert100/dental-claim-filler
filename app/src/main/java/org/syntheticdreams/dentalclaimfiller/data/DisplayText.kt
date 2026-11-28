package org.syntheticdreams.dentalclaimfiller.data

import java.time.DateTimeException
import java.time.LocalDate

/** Formatting shared by the screens and the validation messages. Pure Kotlin, US English. */
object DisplayText {
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val DATE = Regex("""^(\d{2})/(\d{2})/(\d{4})$""")

    /** 19000 to "$190.00", 123456 to "$1,234.56". */
    fun dollars(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val abs = kotlin.math.abs(cents)
        return "$sign$" + "%,d".format(java.util.Locale.US, abs / 100) + ".%02d".format(java.util.Locale.US, abs % 100)
    }

    /** "11/24/2026" to "Nov 24, 2026". Anything else is returned unchanged. */
    fun date(mmddyyyy: String): String {
        val match = DATE.matchEntire(mmddyyyy.trim()) ?: return mmddyyyy
        val (m, d, y) = match.destructured
        return try {
            val date = LocalDate.of(y.toInt(), m.toInt(), d.toInt())
            "${MONTHS[date.monthValue - 1]} ${date.dayOfMonth}, ${date.year}"
        } catch (e: DateTimeException) {
            mmddyyyy
        }
    }
}
