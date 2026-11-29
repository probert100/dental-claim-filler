package org.syntheticdreams.dentalclaimfiller.extract

import com.google.firebase.ai.annotations.Generable
import com.google.firebase.ai.annotations.Guide
import kotlinx.serialization.Serializable

// Structured output for filling Your details from a photo. One request per photo, on the
// phone first. Each class asks only for what the claim form needs: there is no field for a
// driver's license number, so the model never returns it and the app never holds it.

/** The front of an insurance member card: boxes 12, 15, 16 and 17. */
@Serializable
@Generable(description = "Fields printed on a dental or health insurance member ID card")
data class InsuranceCard(
    @Guide(description = "Member or subscriber first name, or empty if none")
    val firstName: String,
    @Guide(description = "Member or subscriber last name, or empty if none")
    val lastName: String,
    @Guide(description = "Member ID or subscriber ID, as printed")
    val memberId: String,
    @Guide(description = "Group number, as printed, or empty if none")
    val groupNumber: String,
    @Guide(description = "Group name or employer name, or empty if none")
    val groupName: String,
) {
    companion object
}

/** A US driver's license or state ID: the person's boxes 12 to 14 (or 6, 7 for a family member). */
@Serializable
@Generable(description = "Personal details printed on a US driver's license or state ID card")
data class DriverLicense(
    // Family name first: the model fills fields in order, and licenses print the family
    // name first (line 1). With firstName first, Gemini Nano copied line 1 into it.
    @Guide(description = "Family (last) name: the name line marked 1, printed above the given name")
    val lastName: String,
    @Guide(description = "Given (first) name: the name line marked 2, without middle names")
    val firstName: String,
    @Guide(description = "Date of birth (DOB) as MM/DD/YYYY")
    val dateOfBirth: String,
    @Guide(description = "Sex as printed: M, F or X")
    val sex: String,
    @Guide(description = "Street address, without city, state or ZIP")
    val street: String,
    @Guide(description = "City")
    val city: String,
    @Guide(description = "State as a two-letter code, e.g. OR")
    val state: String,
    @Guide(description = "ZIP code")
    val zip: String,
) {
    companion object
}
