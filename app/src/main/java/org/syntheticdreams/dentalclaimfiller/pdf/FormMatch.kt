package org.syntheticdreams.dentalclaimfiller.pdf

import com.google.firebase.ai.annotations.Generable
import com.google.firebase.ai.annotations.Guide
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/** What a form field holds, as far as filling goes. */
enum class FieldKind { Text, Checkbox, Other }

@Serializable
@Generable(description = "A field of the reference claim form and the field of the user's form for the same box")
data class FieldMatch(
    @Guide(description = "A field name copied exactly from list A")
    val reference: String,
    @Guide(description = "The field name copied exactly from list B that is for the same box and option")
    val form: String,
) {
    companion object
}

@Serializable
@Generable(description = "Matches between two versions of the same claim form")
data class FormFieldMatches(
    @Guide(description = "One entry for each list A field that has a match in list B. Leave out fields with no match.")
    val matches: List<FieldMatch>,
) {
    companion object
}

/**
 * Cloud template mapping (HANDOFF section 5): when an imported form names its fields
 * differently from docs/claim-form-mapping.json, the model pairs the names up. Only field
 * names and their types are sent, never anything the user entered. The answer is checked
 * here before it is used, and cached per form so the same form is matched once.
 */
object FormMatch {
    fun prompt(unmatched: Map<String, FieldKind>, candidates: Map<String, FieldKind>): String = buildString {
        append(
            "Two fillable PDF copies of the ADA Dental Claim Form name their fields differently. " +
                "List A has fields of the reference copy, list B has fields of the user's copy. Each line " +
                "is a field name, then its type. For each field in list A, find the field in list B for " +
                "the same box of the form (and the same option, for checkboxes, and the same row, for " +
                "procedure lines). Only pair fields of the same type. Use each list B field at most once. " +
                "Leave out list A fields that have no match. Copy names exactly.\n\nList A:\n",
        )
        unmatched.forEach { (name, kind) -> append(name).append(" | ").append(kind.label).append('\n') }
        append("\nList B:\n")
        candidates.forEach { (name, kind) -> append(name).append(" | ").append(kind.label).append('\n') }
    }

    /**
     * Keeps only pairs whose names come from the lists, whose types agree, and that use each
     * name once. Returns reference name to form name.
     */
    fun accept(answer: FormFieldMatches, unmatched: Map<String, FieldKind>, candidates: Map<String, FieldKind>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val used = mutableSetOf<String>()
        for (match in answer.matches) {
            val ours = unmatched[match.reference] ?: continue
            val theirs = candidates[match.form] ?: continue
            if (ours != theirs || ours == FieldKind.Other) continue
            if (match.reference in out || match.form in used) continue
            out[match.reference] = match.form
            used += match.form
        }
        return out
    }

    /** Identifies a form by its set of field names, for the cache. */
    fun formKey(fieldNames: Set<String>): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(fieldNames.sorted().joinToString("\n").toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private val FieldKind.label: String get() = when (this) {
        FieldKind.Text -> "text"
        FieldKind.Checkbox -> "checkbox"
        FieldKind.Other -> "other"
    }
}
