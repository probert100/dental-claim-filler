package org.syntheticdreams.dentalclaimfiller.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class FilledFormsTest {
    @get:Rule val temp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val forms by lazy { FilledForms(temp.root.resolve("claims"), temp.root.resolve("shared"), AesGcmBox { key }) }
    private val pdf = "%PDF-1.7 Avery, Jordan SAMPLE-48213".encodeToByteArray()

    @Test fun savedFormIsSealedAndReadsBack() {
        forms.save("claim-1", pdf)
        val raw = temp.root.resolve("claims/claim-1.pdf.sealed").readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(raw.contains("%PDF"))
        assertFalse(raw.contains("Avery"))
        assertArrayEquals(pdf, forms.read("claim-1"))
    }

    @Test fun exportWritesAPlainCopyAndClearRemovesIt() {
        forms.save("claim-1", pdf)
        val out = forms.exportForSharing("claim-1", "Avery claim 11/24/2026")
        assertEquals("Avery claim 11_24_2026.pdf", out.name)
        assertArrayEquals(pdf, out.readBytes())
        forms.clearShared()
        assertFalse(out.exists())
    }

    @Test fun deleteRemovesTheSealedFile() {
        forms.save("claim-1", pdf)
        assertTrue(forms.exists("claim-1"))
        forms.delete("claim-1")
        assertFalse(forms.exists("claim-1"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun idsCannotLeaveTheFolder() {
        forms.save("../profile", pdf)
    }
}
