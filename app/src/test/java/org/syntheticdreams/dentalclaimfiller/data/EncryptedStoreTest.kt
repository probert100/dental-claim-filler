package org.syntheticdreams.dentalclaimfiller.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Uses a software AES key in place of the Keystore one; the sealing code is the same. */
class EncryptedStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val key = newKey()
    private val box = AesGcmBox { key }

    private val avery = Profile(
        subscriber = Subscriber(
            firstName = "Jordan",
            lastName = "Avery",
            dateOfBirth = "01/15/1980",
            gender = Gender.U,
            subscriberId = "SAMPLE-48213",
            groupNumber = "00000",
            employer = "Example Co.",
            address = Address("12 Example Lane", "Portland", "OR", "97201"),
        ),
        family = listOf(
            FamilyMember(id = "f1", firstName = "Sam", lastName = "Avery", relationship = Relationship.Spouse),
            FamilyMember(id = "f2", firstName = "Riley", lastName = "Avery", relationship = Relationship.DependentChild),
        ),
        dentists = listOf(Dentist(id = "d1", name = "Maple Street Dental", npi = "1234567890")),
    )

    private fun store(name: String = "profile.bin", withBox: SecretBox = box) =
        EncryptedStore(temp.root.resolve(name), Profile.serializer(), withBox)

    @Test fun sealThenOpenReturnsTheSameBytes() {
        val plain = "hello".encodeToByteArray()
        assertArrayEquals(plain, box.open(box.seal(plain, byteArrayOf(1)), byteArrayOf(1)))
    }

    @Test fun eachSealUsesAFreshIv() {
        val plain = "same".encodeToByteArray()
        assertFalse(box.seal(plain, byteArrayOf()).contentEquals(box.seal(plain, byteArrayOf())))
    }

    @Test(expected = GeneralSecurityException::class)
    fun changedBytesFailToOpen() {
        val sealed = box.seal("hello".encodeToByteArray(), byteArrayOf())
        sealed[sealed.size - 1] = (sealed[sealed.size - 1].toInt() xor 1).toByte()
        box.open(sealed, byteArrayOf())
    }

    @Test(expected = GeneralSecurityException::class)
    fun otherAssociatedDataFailsToOpen() {
        box.open(box.seal("hello".encodeToByteArray(), byteArrayOf(1)), byteArrayOf(2))
    }

    @Test(expected = GeneralSecurityException::class)
    fun unknownFormatFailsToOpen() {
        box.open(ByteArray(40), byteArrayOf())
    }

    @Test fun missingFileReadsAsMissing() {
        assertEquals(StoreRead.Missing, store().read())
    }

    @Test fun writeThenReadRoundTrips() {
        store().write(avery)
        assertEquals(StoreRead.Found(avery), store().read())
    }

    @Test fun fileHoldsNoReadableProfileText() {
        store().write(avery)
        val raw = temp.root.resolve("profile.bin").readBytes().toString(Charsets.ISO_8859_1)
        listOf("Avery", "Jordan", "SAMPLE-48213", "01/15/1980", "Maple", "subscriber").forEach {
            assertFalse("found $it", raw.contains(it))
        }
    }

    @Test fun overwriteLeavesNoTempFile() {
        store().write(avery)
        store().write(avery.copy(family = emptyList()))
        assertEquals(listOf("profile.bin"), temp.root.list()!!.toList())
        assertEquals(StoreRead.Found(avery.copy(family = emptyList())), store().read())
    }

    @Test fun anotherKeyCannotRead() {
        store().write(avery)
        val otherKey = newKey()
        assertEquals(StoreRead.Unreadable, store(withBox = AesGcmBox { otherKey }).read())
    }

    @Test fun fileRenamedOverAnotherIsRejected() {
        store("claims.bin").write(avery)
        temp.root.resolve("claims.bin").renameTo(temp.root.resolve("profile.bin"))
        assertEquals(StoreRead.Unreadable, store("profile.bin").read())
    }

    @Test fun olderFileWithMissingFieldsStillReads() {
        val json = """{"subscriber":{"firstName":"Jordan","lastName":"Avery","extra":1}}"""
        val file = temp.root.resolve("profile.bin")
        file.writeBytes(box.seal(json.encodeToByteArray(), file.name.toByteArray()))
        val read = store().read()
        assertTrue(read is StoreRead.Found)
        val profile = (read as StoreRead.Found).value
        assertEquals("Avery", profile.subscriber.lastName)
        assertEquals(emptyList<FamilyMember>(), profile.family)
    }
}
