package org.syntheticdreams.dentalclaimfiller.extract

import org.syntheticdreams.dentalclaimfiller.data.FamilyMember
import org.syntheticdreams.dentalclaimfiller.data.Gender
import org.syntheticdreams.dentalclaimfiller.data.Subscriber
import org.syntheticdreams.dentalclaimfiller.validate.DateText
import org.syntheticdreams.dentalclaimfiller.validate.FieldRules
import java.time.LocalDate

/** A field on Your details that a photo can fill, so the screen can say what to check. */
enum class DetailField { Name, DateOfBirth, Gender, SubscriberId, GroupNumber, Employer, Address }

/** The edited draft and which fields the photo filled. Nothing is saved until the user taps Save. */
data class Filled<T>(val value: T, val fields: List<DetailField>)

/**
 * Puts what the model read from an insurance card or driver's license into an unsaved
 * draft. Only values that pass the same checks as typed ones are used; a value that is
 * missing or does not pass leaves the field as it was. Date drafts hold digits only.
 */
object DocumentFill {

    fun subscriberFromCard(draft: Subscriber, card: InsuranceCard): Filled<Subscriber> {
        val fields = mutableListOf<DetailField>()
        var s = draft
        val first = name(card.firstName)
        val last = name(card.lastName)
        if (first.isNotEmpty() && last.isNotEmpty()) {
            s = s.copy(firstName = first, lastName = last)
            fields += DetailField.Name
        }
        id(card.memberId).takeIf { it.isNotEmpty() }?.let { s = s.copy(subscriberId = it); fields += DetailField.SubscriberId }
        id(card.groupNumber).takeIf { it.isNotEmpty() }?.let { s = s.copy(groupNumber = it); fields += DetailField.GroupNumber }
        clean(card.groupName).takeIf { it.isNotEmpty() }?.let { s = s.copy(employer = it); fields += DetailField.Employer }
        return Filled(s, fields)
    }

    fun subscriberFromLicense(draft: Subscriber, license: DriverLicense, today: LocalDate): Filled<Subscriber> {
        val person = person(license, today)
        var s = draft
        person.first?.let { s = s.copy(firstName = it, lastName = person.last!!) }
        person.dateDigits?.let { s = s.copy(dateOfBirth = it) }
        person.gender?.let { s = s.copy(gender = it) }

        val street = titleIfCapitals(license.street)
        val city = name(license.city)
        val state = state(license.state)
        val zip = zip(license.zip)
        val hasAddress = street.isNotEmpty() || city.isNotEmpty() || state != null || zip != null
        if (hasAddress) {
            s = s.copy(
                address = s.address.copy(
                    street = street.ifEmpty { s.address.street },
                    city = city.ifEmpty { s.address.city },
                    state = state ?: s.address.state,
                    zip = zip ?: s.address.zip,
                ),
            )
        }
        return Filled(s, person.fields + listOfNotNull(DetailField.Address.takeIf { hasAddress }))
    }

    fun memberFromLicense(draft: FamilyMember, license: DriverLicense, today: LocalDate): Filled<FamilyMember> {
        val person = person(license, today)
        var m = draft
        person.first?.let { m = m.copy(firstName = it, lastName = person.last!!) }
        person.dateDigits?.let { m = m.copy(dateOfBirth = it) }
        person.gender?.let { m = m.copy(gender = it) }
        return Filled(m, person.fields)
    }

    private class Person(val first: String?, val last: String?, val dateDigits: String?, val gender: Gender?) {
        val fields = listOfNotNull(
            DetailField.Name.takeIf { first != null },
            DetailField.DateOfBirth.takeIf { dateDigits != null },
            DetailField.Gender.takeIf { gender != null },
        )
    }

    private fun person(license: DriverLicense, today: LocalDate): Person {
        val first = name(license.firstName)
        val last = name(license.lastName)
        val both = first.isNotEmpty() && last.isNotEmpty()
        return Person(
            first = first.takeIf { both },
            last = last.takeIf { both },
            dateDigits = dateDigits(license.dateOfBirth, today),
            gender = gender(license.sex),
        )
    }

    private val PLACEHOLDERS = setOf("", "n/a", "na", "none", "unknown", "null", "-", "--", "empty")

    /** Trimmed, single-spaced, and empty for placeholder answers such as "N/A". */
    internal fun clean(text: String): String {
        val t = text.trim().replace(Regex("""\s+"""), " ").trim(',', ';', ' ')
        return if (t.lowercase() in PLACEHOLDERS) "" else t
    }

    /** Names on IDs are often in capitals: "AVERY" becomes "Avery", "O'NEIL-SMITH" becomes "O'Neil-Smith". */
    internal fun name(text: String): String {
        val t = clean(text)
        if (t.any { it.isDigit() }) return ""
        return titleIfCapitals(t)
    }

    /** "123 MAPLE ST" becomes "123 Maple St"; text already in mixed case is kept as written. */
    internal fun titleIfCapitals(text: String): String {
        val t = clean(text)
        if (t.isEmpty() || t != t.uppercase()) return t
        return t.lowercase().split(" ").joinToString(" ") { word ->
            word.split("-").joinToString("-") { part ->
                part.split("'").joinToString("'") { it.replaceFirstChar(Char::uppercaseChar) }
            }
        }
    }

    /** Member and group numbers: no spaces inside, letters in capitals. */
    internal fun id(text: String): String = clean(text).replace(" ", "").uppercase()

    /** MM/DD/YYYY (or with dashes or dots) that is a real past date, as the draft's digits. */
    internal fun dateDigits(text: String, today: LocalDate): String? {
        val match = Regex("""^(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4})$""").matchEntire(clean(text)) ?: return null
        val (m, d, y) = match.destructured
        val formatted = "${m.padStart(2, '0')}/${d.padStart(2, '0')}/$y"
        return if (FieldRules.pastDate(formatted, today) == null) DateText.digitsOf(formatted) else null
    }

    /** The form has M, F and U. X, the non-binary marker on many licenses, maps to U. */
    internal fun gender(text: String): Gender? = when (clean(text).uppercase()) {
        "M", "MALE" -> Gender.M
        "F", "FEMALE" -> Gender.F
        "X" -> Gender.U
        else -> null
    }

    internal fun state(text: String): String? = clean(text).uppercase().takeIf { it.isNotEmpty() && FieldRules.state(it) == null }

    internal fun zip(text: String): String? = clean(text).takeIf { it.isNotEmpty() && FieldRules.zip(it) == null }
}
