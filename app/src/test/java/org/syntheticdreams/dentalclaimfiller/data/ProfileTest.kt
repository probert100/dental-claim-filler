package org.syntheticdreams.dentalclaimfiller.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class ProfileTest {
    @get:Rule val temp = TemporaryFolder()

    private val sam = FamilyMember(id = "f1", firstName = "Sam", lastName = "Avery", relationship = Relationship.Spouse)
    private val riley = FamilyMember(id = "f2", firstName = "Riley", lastName = "Avery")

    @Test fun upsertAddsThenReplaces() {
        val added = Profile().upsertFamily(sam).upsertFamily(riley)
        assertEquals(listOf(sam, riley), added.family)
        val renamed = added.upsertFamily(sam.copy(firstName = "Samantha"))
        assertEquals(listOf("Samantha", "Riley"), renamed.family.map { it.firstName })
    }

    @Test fun removeDropsOnlyThatMember() {
        assertEquals(listOf(riley), Profile(family = listOf(sam, riley)).removeFamily("f1").family)
    }

    @Test fun dentistsUpsertAndRemove() {
        val maple = Dentist(id = "d1", name = "Maple Street Dental")
        val lakeside = Dentist(id = "d2", name = "Lakeside Dental")
        val profile = Profile().upsertDentist(maple).upsertDentist(lakeside).upsertDentist(maple.copy(npi = "1234567890"))
        assertEquals(listOf("1234567890", ""), profile.dentists.map { it.npi })
        assertEquals(listOf(lakeside), profile.removeDentist("d1").dentists)
    }

    @Test fun fullNameSkipsBlankParts() {
        assertEquals("Jordan Avery", Subscriber(firstName = "Jordan", lastName = "Avery").fullName)
        assertEquals("Jordan", Subscriber(firstName = "Jordan").fullName)
        assertFalse(Subscriber(firstName = "Jordan").isSetUp)
        assertTrue(Subscriber(firstName = "Jordan", lastName = "Avery").isSetUp)
    }

    @Test fun newIdsDiffer() {
        assertFalse(FamilyMember().id == FamilyMember().id)
    }

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun newRepository(scope: CoroutineScope) = ProfileRepository(
        EncryptedStore(temp.root.resolve("profile.bin"), Profile.serializer(), AesGcmBox { key }),
        scope,
    )

    private suspend fun ProfileRepository.ready() = state.first { it is ProfileState.Ready } as ProfileState.Ready

    @Test fun repositoryLoadsUpdatesAndSurvivesARestart() = runBlocking {
        val first = newRepository(this)
        assertEquals(ProfileState.Ready(Profile()), first.ready())

        first.update { it.copy(subscriber = Subscriber(firstName = "Jordan", lastName = "Avery")).upsertFamily(sam) }
        assertEquals("Jordan Avery", first.ready().profile.subscriber.fullName)

        // A second repository over the same file stands in for an app restart.
        val ready = newRepository(this).ready()
        assertEquals("Jordan Avery", ready.profile.subscriber.fullName)
        assertEquals(listOf(sam), ready.profile.family)
        assertFalse(ready.wasReset)
    }

    @Test fun unreadableFileStartsEmptyAndSaysSo() = runBlocking {
        temp.root.resolve("profile.bin").writeBytes(ByteArray(64) { 7 })
        assertEquals(ProfileState.Ready(Profile(), wasReset = true), newRepository(this).ready())
    }

    @Test fun updateBeforeLoadFinishesKeepsSavedData() = runBlocking {
        newRepository(this).update { it.upsertFamily(riley) }
        // The second repository has not loaded yet when update runs; update must load first.
        val second = newRepository(this)
        second.update { it.upsertFamily(sam) }
        assertEquals(listOf(riley, sam), second.ready().profile.family)
    }
}
