package org.syntheticdreams.dentalclaimfiller.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class ClaimTest {
    @get:Rule val temp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val box = AesGcmBox { key }

    private val sam = FamilyMember(id = "sam", firstName = "Sam", lastName = "Avery", relationship = Relationship.Spouse)
    private val profile = Profile(subscriber = Subscriber(firstName = "Jordan", lastName = "Avery"), family = listOf(sam))
    private val claim = Claim(
        id = "c1",
        createdAtMillis = 10,
        patientId = "sam",
        dateOfService = "11/24/2026",
        dentist = Dentist(name = "Maple Street Dental", npi = "1234567893"),
        lines = listOf(
            ClaimLine(code = "d0120", description = " Periodic exam ", fee = "$70"),
            ClaimLine(code = "D1110", description = "Adult prophy", fee = "120.00"),
        ),
    )

    @Test fun formInputUsesTheLineSumAndCleanCodes() {
        val input = claim.toFormInput(profile)
        assertEquals(sam, input.patient)
        assertEquals(19000L, input.totalCents)
        assertEquals(listOf("D0120", "D1110"), input.lines.map { it.code })
        assertEquals("Periodic exam", input.lines[0].description)
    }

    @Test fun subscriberAsPatientGivesNoFamilyMember() {
        assertNull(claim.copy(patientId = Claim.SUBSCRIBER).toFormInput(profile).patient)
    }

    @Test fun linesTotalNeedsEveryFee() {
        assertEquals(19000L, claim.linesTotalCents)
        assertNull(claim.copy(lines = claim.lines + ClaimLine(code = "D0210", fee = "")).linesTotalCents)
        assertNull(claim.copy(lines = emptyList()).linesTotalCents)
    }

    @Test fun contentIgnoresTheMadeForm() {
        val made = claim.copy(form = MadeForm(23, 0, "2019", 5))
        assertEquals(claim.content(), made.content())
    }

    @Test fun patientNames() {
        assertEquals("Jordan Avery", patientName(Claim.SUBSCRIBER, profile))
        assertEquals("Sam Avery", patientName("sam", profile))
        assertNull(patientName("gone", profile))
        assertNull(patientName(null, profile))
    }

    @Test fun claimsAreSealedAndSurviveARestart() = runBlocking {
        val file = temp.root.resolve("claims.bin")
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val repo = ClaimRepository(EncryptedStore(file, ClaimList.serializer(), box), scope)
        repo.upsert(claim)
        repo.upsert(claim.copy(id = "c2", createdAtMillis = 20))
        repo.upsert(claim.copy(dateOfService = "11/25/2026"))
        val raw = file.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(raw.contains("Maple"))
        assertFalse(raw.contains("D0120"))

        val again = ClaimRepository(EncryptedStore(file, ClaimList.serializer(), box), scope)
        val ready = again.state.first { it is ClaimsState.Ready } as ClaimsState.Ready
        assertEquals(listOf("c2", "c1"), ready.claims.map { it.id })
        assertEquals("11/25/2026", ready.find("c1")?.dateOfService)

        again.delete("c2")
        assertEquals(listOf("c1"), (again.state.value as ClaimsState.Ready).claims.map { it.id })
    }

    @Test fun receiptPhotosAreSealed() {
        val photos = ReceiptPhotos(temp.root.resolve("receipts"), box)
        val jpeg = byteArrayOf(-1, -40, -1, 0x41, 0x76, 0x65, 0x72, 0x79)
        photos.save("c1", jpeg)
        val raw = temp.root.resolve("receipts/c1.jpg.sealed").readBytes()
        assertFalse(raw.toString(Charsets.ISO_8859_1).contains("Avery"))
        assertArrayEquals(jpeg, photos.read("c1"))
        assertTrue(photos.exists("c1"))
        photos.delete("c1")
        assertNull(photos.read("c1"))
    }

    @Test fun orphanPhotosAreDeleted() {
        val photos = ReceiptPhotos(temp.root.resolve("receipts"), box)
        photos.save("keep", byteArrayOf(1))
        photos.save("orphan", byteArrayOf(2))
        photos.deleteOrphans(keep = setOf("keep"), olderThanMillis = Long.MAX_VALUE)
        assertTrue(photos.exists("keep"))
        assertFalse(photos.exists("orphan"))
    }

    @Test fun theLargerCopyIsSealedAndGoesWithThePhoto() {
        val photos = ReceiptPhotos(temp.root.resolve("receipts"), box)
        assertNull(photos.readFull("c1"))
        photos.save("c1", byteArrayOf(1))
        photos.saveFull("c1", byteArrayOf(0x41, 0x76, 0x65, 0x72, 0x79))
        val raw = temp.root.resolve("receipts/c1.full.jpg.sealed").readBytes()
        assertFalse(raw.toString(Charsets.ISO_8859_1).contains("Avery"))
        assertArrayEquals(byteArrayOf(0x41, 0x76, 0x65, 0x72, 0x79), photos.readFull("c1"))
        assertArrayEquals(byteArrayOf(1), photos.read("c1"))

        // Kept with its claim, removed as an orphan, and deleted with the photo.
        photos.save("orphan", byteArrayOf(2))
        photos.saveFull("orphan", byteArrayOf(3))
        photos.deleteOrphans(keep = setOf("c1"), olderThanMillis = Long.MAX_VALUE)
        assertNotNull(photos.readFull("c1"))
        assertNull(photos.readFull("orphan"))
        photos.delete("c1")
        assertNull(photos.readFull("c1"))
        assertEquals(0, temp.root.resolve("receipts").listFiles()!!.size)
    }

    @Test fun displayText() {
        assertEquals("$190.00", DisplayText.dollars(19000))
        assertEquals("$1,234.05", DisplayText.dollars(123405))
        assertEquals("$0.00", DisplayText.dollars(0))
        assertEquals("Nov 24, 2026", DisplayText.date("11/24/2026"))
        assertEquals("May 2, 2026", DisplayText.date("05/02/2026"))
        assertEquals("02/30/2026", DisplayText.date("02/30/2026"))
        assertEquals("", DisplayText.date(""))
    }
}
