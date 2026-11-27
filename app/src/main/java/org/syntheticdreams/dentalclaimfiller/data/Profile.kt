package org.syntheticdreams.dentalclaimfiller.data

import kotlinx.serialization.Serializable
import java.util.UUID

/** Boxes 7, 14 and 22. The form's letters are M, F and U. */
@Serializable
enum class Gender { M, F, U }

/** Box 18, apart from Self, which only the subscriber can be. */
@Serializable
enum class Relationship { Spouse, DependentChild, Other }

@Serializable
data class Address(
    val street: String = "",
    val city: String = "",
    val state: String = "",
    val zip: String = "",
) {
    val isBlank: Boolean get() = street.isBlank() && city.isBlank() && state.isBlank() && zip.isBlank()
}

/** Boxes 12 to 17. Dates are MM/DD/YYYY. */
@Serializable
data class Subscriber(
    val firstName: String = "",
    val lastName: String = "",
    val dateOfBirth: String = "",
    val gender: Gender? = null,
    val subscriberId: String = "",
    val groupNumber: String = "",
    val employer: String = "",
    val address: Address = Address(),
) {
    val fullName: String get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
    val isSetUp: Boolean get() = firstName.isNotBlank() && lastName.isNotBlank()
}

/** A covered family member. They share the subscriber's address on the form. */
@Serializable
data class FamilyMember(
    val id: String = newId(),
    val firstName: String = "",
    val lastName: String = "",
    val relationship: Relationship = Relationship.DependentChild,
    val dateOfBirth: String = "",
    val gender: Gender? = null,
) {
    val fullName: String get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
}

/** A treating dentist (boxes 54 to 57). The form has no name box; the name is for display. */
@Serializable
data class Dentist(
    val id: String = newId(),
    val name: String = "",
    val address: String = "",
    val phone: String = "",
    val license: String = "",
    val npi: String = "",
)

@Serializable
data class Profile(
    val subscriber: Subscriber = Subscriber(),
    val family: List<FamilyMember> = emptyList(),
    val dentists: List<Dentist> = emptyList(),
) {
    fun upsertFamily(member: FamilyMember) = copy(family = family.upsert(member) { it.id == member.id })
    fun removeFamily(id: String) = copy(family = family.filterNot { it.id == id })
    fun upsertDentist(dentist: Dentist) = copy(dentists = dentists.upsert(dentist) { it.id == dentist.id })
    fun removeDentist(id: String) = copy(dentists = dentists.filterNot { it.id == id })
}

private fun <T> List<T>.upsert(item: T, same: (T) -> Boolean): List<T> =
    if (any(same)) map { if (same(it)) item else it } else this + item

fun newId(): String = UUID.randomUUID().toString()
