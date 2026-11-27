package org.syntheticdreams.dentalclaimfiller.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.syntheticdreams.dentalclaimfiller.data.Address
import org.syntheticdreams.dentalclaimfiller.data.Subscriber
import java.time.LocalDate

class SubscriberDraftTest {
    private val today = LocalDate.of(2026, 11, 27)
    private val saved = Subscriber(
        firstName = "Jordan",
        lastName = "Avery",
        dateOfBirth = "01/15/1980",
        subscriberId = "SAMPLE-48213",
        address = Address("12 Example Lane", "Portland", "OR", "97201"),
    )

    @Test fun editingRoundTripsToTheSameValue() {
        val draft = SubscriberDraft.from(saved)
        assertEquals("01151980", draft.dateOfBirth)
        assertEquals(saved, SubscriberDraft.toSaved(draft))
    }

    @Test fun saveTrimsAndUppercasesState() {
        val draft = SubscriberDraft.from(saved).copy(firstName = " Jordan ", address = saved.address.copy(state = "or"))
        val out = SubscriberDraft.toSaved(draft)
        assertEquals("Jordan", out.firstName)
        assertEquals("OR", out.address.state)
    }

    @Test fun validProfileHasNoErrors() {
        assertTrue(SubscriberDraft.errors(saved, today, "Required.").isEmpty())
    }

    @Test fun reportsEachBadField() {
        val bad = SubscriberDraft.toSaved(
            Subscriber(dateOfBirth = "0115", address = Address(state = "Oregon", zip = "972")),
        )
        assertEquals(setOf("firstName", "lastName", "dateOfBirth", "state", "zip"), SubscriberDraft.errors(bad, today, "Required.").keys)
    }
}
