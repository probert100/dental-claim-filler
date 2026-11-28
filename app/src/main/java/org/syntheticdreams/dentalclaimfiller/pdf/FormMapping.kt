package org.syntheticdreams.dentalclaimfiller.pdf

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The logical-key-to-PDF-field-name mapping (docs/claim-form-mapping.json, bundled as an
 * asset). A field's "pdf" entry is one name, a list of names, or an object of option names
 * (a checkbox group). Names with {n} or {t} repeat per procedure row or per tooth.
 */
class FormMapping private constructor(
    private val fields: Map<String, JsonObject>,
    val form: String,
    val version: String,
    val procedureRows: Int,
) {
    /** The PDF name for a single field. For a per-row field pass the 1-based [row]. */
    fun name(key: String, row: Int? = null): String {
        val pdf = pdf(key) as? JsonPrimitive ?: error("$key is not a single field")
        return expand(pdf.content, row)
    }

    /** The PDF names for a field split over several boxes, such as 31a. */
    fun names(key: String): List<String> = when (val pdf = pdf(key)) {
        is JsonArray -> pdf.map { it.jsonPrimitive.content }
        is JsonPrimitive -> listOf(pdf.content)
        else -> error("$key is a group")
    }

    /** Option name to PDF name for a checkbox group such as box 14. */
    fun options(key: String): Map<String, String> =
        (pdf(key) as? JsonObject ?: error("$key is not a group")).mapValues { it.value.jsonPrimitive.content }

    fun box(key: String): String = fields.getValue(key)["box"]?.jsonPrimitive?.content ?: ""

    /** Every PDF field name the mapping knows, with row and tooth numbers expanded. */
    val allPdfNames: Set<String> by lazy {
        buildSet {
            fields.forEach { (_, spec) ->
                val raw = spec.getValue("pdf")
                val repeat = when {
                    "{n}" in raw.toString() -> (1..procedureRows).toList()
                    "{t}" in raw.toString() -> (1..TEETH).toList()
                    else -> listOf(null)
                }
                repeat.forEach { i -> leafNames(raw).forEach { add(expand(it, i)) } }
            }
        }
    }

    /** [allPdfNames] with what each field holds, from the mapping's "type". */
    val allPdfKinds: Map<String, FieldKind> by lazy {
        buildMap {
            fields.forEach { (_, spec) ->
                val raw = spec.getValue("pdf")
                val type = spec["type"]?.jsonPrimitive?.content.orEmpty()
                val kind = when (type) {
                    "checkbox", "checkboxGroup" -> FieldKind.Checkbox
                    "text", "multilineText" -> FieldKind.Text
                    else -> FieldKind.Other
                }
                val repeat = when {
                    "{n}" in raw.toString() -> (1..procedureRows).toList()
                    "{t}" in raw.toString() -> (1..TEETH).toList()
                    else -> listOf(null)
                }
                repeat.forEach { i -> leafNames(raw).forEach { put(expand(it, i), kind) } }
            }
        }
    }

    private fun pdf(key: String): JsonElement = fields[key]?.get("pdf") ?: error("No mapping for $key")

    private fun leafNames(element: JsonElement): List<String> = when (element) {
        is JsonPrimitive -> listOf(element.content)
        is JsonArray -> element.flatMap(::leafNames)
        is JsonObject -> element.values.flatMap(::leafNames)
    }

    private fun expand(name: String, index: Int?): String =
        if (index == null) name else name.replace("{n}", index.toString()).replace("{t}", index.toString())

    companion object {
        const val ASSET = "claim-form-mapping.json"
        private const val TEETH = 32

        fun parse(json: String): FormMapping {
            val root = Json.parseToJsonElement(json).jsonObject
            val template = root.getValue("template").jsonObject
            return FormMapping(
                fields = root.getValue("fields").jsonObject.mapValues { it.value.jsonObject },
                form = template.getValue("form").jsonPrimitive.content,
                version = template.getValue("version").jsonPrimitive.content,
                procedureRows = template.getValue("procedureRows").jsonPrimitive.int,
            )
        }
    }
}
