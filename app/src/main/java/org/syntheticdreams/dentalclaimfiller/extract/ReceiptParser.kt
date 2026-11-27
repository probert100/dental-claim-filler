package org.syntheticdreams.dentalclaimfiller.extract

import java.math.BigDecimal
import java.math.RoundingMode

/** One procedure line after parsing. [feeCents] is null when the fee could not be read. */
data class DraftLine(
    val code: String,
    val description: String,
    val feeText: String,
    val feeCents: Long?,
)

/**
 * What extraction produced, cleaned up for the review screen. Nothing here is final: every
 * value stays editable, and validation (validate/) decides what blocks the claim.
 */
data class ReceiptDraft(
    val dateOfService: String,
    val patientName: String,
    val dentistName: String,
    val dentistAddress: String,
    val dentistPhone: String,
    val dentistLicense: String,
    val totalChargedText: String,
    val totalChargedCents: Long?,
    val lines: List<DraftLine>,
    /** Lines dropped because their code is not D plus four digits. The user is told. */
    val droppedLineCount: Int,
) {
    val linesTotalCents: Long? =
        if (lines.isEmpty() || lines.any { it.feeCents == null }) null else lines.sumOf { it.feeCents!! }

    /** True when both totals are known and differ. Shown as a warning, never fixed silently. */
    val totalMismatch: Boolean =
        totalChargedCents != null && linesTotalCents != null && totalChargedCents != linesTotalCents

    companion object {
        val EMPTY = ReceiptDraft("", "", "", "", "", "", "", null, emptyList(), 0)
    }
}

/** Pure Kotlin post-processing of the model's answers (HANDOFF section 6, "After parsing"). */
object ReceiptParser {
    private val CODE = Regex("^D\\d{4}$")
    private val DATE = Regex("^(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{2}|\\d{4})$")

    fun parse(header: ReceiptHeader?, procedures: ProcedureLines?): ReceiptDraft {
        val raw = procedures?.procedures.orEmpty()
        val lines = raw.mapNotNull { line ->
            val code = normalizeCode(line.code) ?: return@mapNotNull null
            DraftLine(code, line.description.trim(), line.fee.trim(), parseCents(line.fee))
        }
        return ReceiptDraft(
            dateOfService = header?.dateOfService?.let(::normalizeDate).orEmpty(),
            patientName = header?.patientName?.trim().orEmpty(),
            dentistName = header?.dentistName?.trim().orEmpty(),
            dentistAddress = header?.dentistAddress?.trim().orEmpty(),
            dentistPhone = header?.dentistPhone?.trim().orEmpty(),
            dentistLicense = header?.dentistLicense?.trim().orEmpty(),
            totalChargedText = header?.totalCharged?.trim().orEmpty(),
            totalChargedCents = header?.totalCharged?.let(::parseCents),
            lines = lines,
            droppedLineCount = raw.size - lines.size,
        )
    }

    /** Uppercases and removes spaces and dashes ("d 1110" to "D1110"); null if not D plus four digits. */
    fun normalizeCode(text: String): String? {
        val code = text.uppercase().filterNot { it.isWhitespace() || it == '-' }
        return code.takeIf { CODE.matches(it) }
    }

    /** "$1,234.5" to 123450. Null for anything that is not a plain non-negative amount. */
    fun parseCents(text: String): Long? {
        val cleaned = text.trim().removePrefix("$").replace(",", "").trim()
        if (cleaned.isEmpty() || !cleaned.all { it.isDigit() || it == '.' } || cleaned.count { it == '.' } > 1) return null
        if (cleaned == ".") return null
        return try {
            BigDecimal(cleaned).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
        } catch (_: ArithmeticException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun formatCents(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()

    /**
     * Rewrites M/D/YY, M-D-YYYY and similar as MM/DD/YYYY. Two-digit years are 20YY.
     * Anything else is returned trimmed but unchanged, for the user to fix on review.
     */
    fun normalizeDate(text: String): String {
        val trimmed = text.trim()
        val match = DATE.matchEntire(trimmed) ?: return trimmed
        val (month, day, year) = match.destructured
        val m = month.toInt()
        val d = day.toInt()
        if (m !in 1..12 || d !in 1..31) return trimmed
        val y = if (year.length == 2) "20$year" else year
        return "%02d/%02d/%s".format(m, d, y)
    }
}
