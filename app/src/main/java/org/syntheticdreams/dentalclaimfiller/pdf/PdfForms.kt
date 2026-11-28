package org.syntheticdreams.dentalclaimfiller.pdf

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.rendering.PDFRenderer
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.Normalizer

/** What an imported PDF's form fields look like. */
data class FormInspection(val fields: Map<String, FieldKind>) {
    val fieldNames: Set<String> get() = fields.keys
}

class FormProblem(val kind: Kind) : Exception(kind.name) {
    enum class Kind { NotAPdf, PasswordProtected, NoFormFields }
}

/** Result of filling: the new PDF, and mapped fields the template did not have. */
class FilledPdf(val bytes: ByteArray, val missingFields: List<String>)

/**
 * The only code that touches PdfBox. Fills the existing AcroForm fields of the user's own
 * blank form; nothing is drawn at fixed coordinates.
 */
class PdfForms(context: Context) {
    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    fun inspect(file: File): FormInspection = open(file).use { doc ->
        val form = doc.documentCatalog.acroForm ?: throw FormProblem(FormProblem.Kind.NoFormFields)
        val fields = form.fieldTree.associate { field ->
            field.fullyQualifiedName to when (field) {
                is PDCheckBox -> FieldKind.Checkbox
                is PDTextField -> FieldKind.Text
                else -> FieldKind.Other
            }
        }
        if (fields.isEmpty()) throw FormProblem(FormProblem.Kind.NoFormFields)
        FormInspection(fields)
    }

    fun fill(template: File, fills: List<FieldFill>): FilledPdf = open(template).use { doc ->
        val form = doc.documentCatalog.acroForm ?: throw FormProblem(FormProblem.Kind.NoFormFields)
        // An XFA copy of the form would make some viewers ignore the AcroForm values.
        if (form.hasXFA()) form.setXFA(null)
        // With NeedAppearances on, PdfBox skips drawing field appearances and leaves it to the
        // viewer. Print services and many viewers do not redraw, so the values would not show.
        // Turning it off makes setValue() build an appearance stream for every field.
        form.needAppearances = false
        val missing = mutableListOf<String>()
        for (fill in fills) {
            when (val field = form.getField(fill.pdfName)) {
                null -> if (fill.hasContent) missing += fill.pdfName
                is PDCheckBox -> {
                    val on = (fill.value as? FillValue.Check)?.on ?: false
                    if (on) field.check() else field.unCheck()
                }
                is PDTextField -> {
                    val raw = (fill.value as? FillValue.Text)?.text.orEmpty()
                    ensureFont(form, field.defaultAppearance)
                    field.setValue(fitText(raw, field.isMultiline, field.maxLen))
                }
                else -> if (fill.hasContent) missing += fill.pdfName
            }
        }
        // Owner-password restrictions on a blank form would otherwise block saving.
        if (doc.isEncrypted) doc.isAllSecurityToBeRemoved = true
        val out = ByteArrayOutputStream()
        doc.save(out)
        FilledPdf(out.toByteArray(), missing)
    }

    /** Draws page 1 of a PDF [widthPx] wide, for the thumbnail on the PDF-ready screen. */
    fun renderFirstPage(pdf: ByteArray, widthPx: Int): Bitmap = PDDocument.load(pdf).use { doc ->
        val pageWidth = doc.getPage(0).mediaBox.width
        PDFRenderer(doc).renderImage(0, widthPx / pageWidth)
    }

    private fun open(file: File): PDDocument = try {
        PDDocument.load(file)
    } catch (e: InvalidPasswordException) {
        throw FormProblem(FormProblem.Kind.PasswordProtected)
    } catch (e: java.io.IOException) {
        throw FormProblem(FormProblem.Kind.NotAPdf)
    }

    /**
     * Fields name their font in /DA (for example "/Helvetica 9 Tf"), and PdfBox needs that
     * name in the form's resources to draw the value. Some forms ship without them, so the
     * standard Helvetica is added under the missing name.
     */
    private fun ensureFont(form: PDAcroForm, defaultAppearance: String?) {
        val name = defaultAppearance?.let { FONT_IN_DA.find(it)?.groupValues?.get(1) } ?: return
        val resources = form.defaultResources ?: PDResources().also { form.defaultResources = it }
        val cosName = COSName.getPDFName(name)
        val present = try {
            resources.getFont(cosName) != null
        } catch (e: java.io.IOException) {
            false
        }
        if (!present) resources.put(cosName, PDType1Font.HELVETICA)
    }

    companion object {
        private val FONT_IN_DA = Regex("""/(\S+)\s+[\d.]+\s+Tf""")

        /**
         * Standard Helvetica covers Latin-1 only: accents are stripped first, then anything
         * else becomes "?". Single-line fields get their lines joined, and MaxLen is honoured.
         */
        fun fitText(text: String, multiline: Boolean, maxLen: Int): String {
            fun drawable(c: Char) = c.code in 0x20..0x7E || c.code in 0xA0..0xFF
            val lines = text.lines().map { line ->
                line.map { c ->
                    if (drawable(c)) {
                        c.toString()
                    } else {
                        val base = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
                        if (base.isNotEmpty() && base.all(::drawable)) base else "?"
                    }
                }.joinToString("")
            }
            val joined = if (multiline) lines.joinToString("\n") else lines.filter { it.isNotBlank() }.joinToString(", ")
            return if (maxLen > 0) joined.take(maxLen) else joined
        }
    }
}
