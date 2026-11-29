package org.syntheticdreams.dentalclaimfiller.validate

import java.time.DateTimeException
import java.time.LocalDate

/**
 * Checks for single fields. Each returns null when the value is fine, or the message
 * shown under the field. Blank values pass; whether a field is required is decided by
 * the screen or the claim rules, not here.
 */
object FieldRules {
    private val DATE = Regex("""^(\d{2})/(\d{2})/(\d{4})$""")
    private val STATE = Regex("""^[A-Za-z]{2}$""")
    private val ZIP = Regex("""^\d{5}(-\d{4})?$""")

    /** MM/DD/YYYY, a real calendar date, and not after [today]. */
    fun pastDate(text: String, today: LocalDate): String? {
        if (text.isBlank()) return null
        val match = DATE.matchEntire(text.trim()) ?: return "Use MM/DD/YYYY."
        val (month, day, year) = match.destructured
        val date = try {
            LocalDate.of(year.toInt(), month.toInt(), day.toInt())
        } catch (e: DateTimeException) {
            return "$text is not a real date."
        }
        if (date.isAfter(today)) return "This date is in the future."
        if (date.year < 1900) return "Check the year."
        return null
    }

    fun state(text: String): String? {
        if (text.isBlank()) return null
        return if (STATE.matches(text.trim())) null else "Use the two-letter code, like OR."
    }

    fun zip(text: String): String? {
        if (text.isBlank()) return null
        return if (ZIP.matches(text.trim())) null else "Use 5 digits, or ZIP+4 like 97201-1234."
    }

    /** Box 54: exactly 10 digits. Spaces and dashes are ignored. */
    fun npi(text: String): String? {
        if (text.isBlank()) return null
        val compact = text.filterNot { it == ' ' || it == '-' }
        if (compact.any { !it.isDigit() }) return "An NPI has digits only."
        if (compact.length != 10) {
            val unit = if (compact.length == 1) "digit" else "digits"
            return "${compact.length} $unit entered. An NPI has exactly 10."
        }
        if (!npiCheckDigitOk(compact)) return "This is not a valid NPI. Check the digits with the dentist's office."
        return null
    }

    /** The NPI's last digit is a Luhn check digit over "80840" plus the first nine digits. */
    internal fun npiCheckDigitOk(tenDigits: String): Boolean {
        var sum = 0
        ("80840" + tenDigits).reversed().forEachIndexed { i, c ->
            var d = c - '0'
            if (i % 2 == 1) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        return sum % 10 == 0
    }
}

/**
 * Date fields hold digits only (MMDDYYYY) while typing; the screen shows the slashes.
 * These helpers convert between the two and map cursor positions.
 */
object DateText {
    const val MAX_DIGITS = 8

    /** "01151980" -> "01/15/1980". A slash appears once a digit follows it. */
    fun format(digits: String): String = buildString {
        digits.forEachIndexed { i, c ->
            append(c)
            if ((i == 1 || i == 3) && i < digits.lastIndex) append('/')
        }
    }

    /** "01/15/1980" -> "01151980". Anything that is not a digit is dropped. */
    fun digitsOf(text: String): String = text.filter { it.isDigit() }.take(MAX_DIGITS)

    fun originalToTransformed(offset: Int, digitCount: Int): Int {
        val withSlashes = when {
            offset <= 2 -> offset
            offset <= 4 -> offset + 1
            else -> offset + 2
        }
        return withSlashes.coerceAtMost(format("0".repeat(digitCount)).length)
    }

    fun transformedToOriginal(offset: Int, digitCount: Int): Int {
        val withoutSlashes = when {
            offset <= 2 -> offset
            offset <= 5 -> offset - 1
            else -> offset - 2
        }
        return withoutSlashes.coerceIn(0, digitCount)
    }
}
