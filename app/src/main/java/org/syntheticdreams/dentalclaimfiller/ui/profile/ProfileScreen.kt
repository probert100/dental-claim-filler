package org.syntheticdreams.dentalclaimfiller.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.extract.DocumentAnswer
import org.syntheticdreams.dentalclaimfiller.extract.DocumentFill
import org.syntheticdreams.dentalclaimfiller.extract.DocumentKind
import org.syntheticdreams.dentalclaimfiller.data.Gender
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.pdf.ClaimFormTemplate
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
import org.syntheticdreams.dentalclaimfiller.data.Relationship
import org.syntheticdreams.dentalclaimfiller.data.Subscriber
import org.syntheticdreams.dentalclaimfiller.ui.components.CardAddButton
import org.syntheticdreams.dentalclaimfiller.ui.components.CardRow
import org.syntheticdreams.dentalclaimfiller.ui.components.ChoiceRow
import org.syntheticdreams.dentalclaimfiller.ui.components.DcCard
import org.syntheticdreams.dentalclaimfiller.ui.components.DcDateField
import org.syntheticdreams.dentalclaimfiller.ui.components.DcTextField
import org.syntheticdreams.dentalclaimfiller.ui.components.ErrorText
import org.syntheticdreams.dentalclaimfiller.ui.components.FieldPair
import org.syntheticdreams.dentalclaimfiller.ui.components.FormScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.LoadingScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.NoticeCard
import org.syntheticdreams.dentalclaimfiller.ui.components.PrimaryButton
import org.syntheticdreams.dentalclaimfiller.ui.components.ScreenHeader
import org.syntheticdreams.dentalclaimfiller.ui.components.jsonSaver
import org.syntheticdreams.dentalclaimfiller.ui.components.rememberLeaveGuard
import org.syntheticdreams.dentalclaimfiller.validate.DateText
import org.syntheticdreams.dentalclaimfiller.validate.FieldRules
import java.time.LocalDate

/** Profile setup (docs/design-source/Setup.dc.html). */
@Composable
fun ProfileScreen(
    repository: ProfileRepository,
    onBack: () -> Unit,
    onEditFamilyMember: (id: String?) -> Unit,
    onEditDentist: (id: String?) -> Unit,
    template: ClaimFormTemplate,
    ai: ClaimAi,
    app: DentalClaimApp,
) {
    val state by repository.state.collectAsState()
    val ready = state as? ProfileState.Ready ?: return LoadingScreen()
    val profile = ready.profile
    val scope = rememberCoroutineScope()

    val saved = remember(profile.subscriber) { SubscriberDraft.from(profile.subscriber) }
    var draft by rememberSaveable(stateSaver = jsonSaver(Subscriber.serializer())) { mutableStateOf(saved) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    val leave = rememberLeaveGuard(hasChanges = draft != saved, onLeave = onBack)
    val required = stringResource(R.string.required)
    val toSave = SubscriberDraft.toSaved(draft)
    val errors = SubscriberDraft.errors(toSave, LocalDate.now(), required)
    fun err(field: String) = if (showErrors) errors[field] else null

    FormScreen {
        ScreenHeader(
            title = stringResource(R.string.profile_title),
            caption = stringResource(R.string.profile_caption),
            onBack = leave,
            backLabel = stringResource(R.string.back),
        )
        if (ready.wasReset) NoticeCard(stringResource(R.string.profile_reset_notice))

        DocumentScanCard(app, listOf(DocumentKind.InsuranceCard, DocumentKind.DriverLicense)) { answer ->
            val filled = when (answer) {
                is DocumentAnswer.Card -> DocumentFill.subscriberFromCard(draft, answer.card)
                is DocumentAnswer.License -> DocumentFill.subscriberFromLicense(draft, answer.license, LocalDate.now())
            }
            draft = filled.value
            filled.fields
        }

        FieldPair {
            DcTextField(
                label = stringResource(R.string.profile_subscriber_first),
                value = draft.firstName,
                onValueChange = { draft = draft.copy(firstName = it) },
                error = err("firstName"),
                capitalization = KeyboardCapitalization.Words,
                modifier = Modifier.weight(1f),
            )
            DcTextField(
                label = stringResource(R.string.profile_subscriber_last),
                value = draft.lastName,
                onValueChange = { draft = draft.copy(lastName = it) },
                error = err("lastName"),
                capitalization = KeyboardCapitalization.Words,
                modifier = Modifier.weight(1f),
            )
        }
        FieldPair {
            DcDateField(
                label = stringResource(R.string.date_of_birth),
                digits = draft.dateOfBirth,
                onDigitsChange = { draft = draft.copy(dateOfBirth = it) },
                error = err("dateOfBirth"),
                modifier = Modifier.weight(1f),
            )
            DcTextField(
                label = stringResource(R.string.profile_subscriber_id),
                value = draft.subscriberId,
                onValueChange = { draft = draft.copy(subscriberId = it) },
                capitalization = KeyboardCapitalization.Characters,
                modifier = Modifier.weight(1f),
            )
        }
        FieldPair {
            DcTextField(
                label = stringResource(R.string.profile_group),
                value = draft.groupNumber,
                onValueChange = { draft = draft.copy(groupNumber = it) },
                capitalization = KeyboardCapitalization.Characters,
                modifier = Modifier.weight(1f),
            )
            DcTextField(
                label = stringResource(R.string.profile_employer),
                value = draft.employer,
                onValueChange = { draft = draft.copy(employer = it) },
                capitalization = KeyboardCapitalization.Words,
                modifier = Modifier.weight(1f),
            )
        }
        GenderChoice(stringResource(R.string.profile_gender), draft.gender) { draft = draft.copy(gender = it) }

        DcTextField(
            label = stringResource(R.string.profile_street),
            value = draft.address.street,
            onValueChange = { draft = draft.copy(address = draft.address.copy(street = it)) },
            capitalization = KeyboardCapitalization.Words,
        )
        DcTextField(
            label = stringResource(R.string.profile_city),
            value = draft.address.city,
            onValueChange = { draft = draft.copy(address = draft.address.copy(city = it)) },
            capitalization = KeyboardCapitalization.Words,
        )
        FieldPair {
            DcTextField(
                label = stringResource(R.string.profile_state),
                value = draft.address.state,
                onValueChange = { draft = draft.copy(address = draft.address.copy(state = it.take(2))) },
                error = err("state"),
                capitalization = KeyboardCapitalization.Characters,
                modifier = Modifier.weight(1f),
            )
            DcTextField(
                label = stringResource(R.string.profile_zip),
                value = draft.address.zip,
                onValueChange = { draft = draft.copy(address = draft.address.copy(zip = it.take(10))) },
                error = err("zip"),
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
        }

        DcCard(stringResource(R.string.profile_family)) {
            profile.family.forEach { member ->
                CardRow(member.fullName, relationshipLabel(member.relationship)) { onEditFamilyMember(member.id) }
            }
            CardAddButton(stringResource(R.string.profile_add_family)) { onEditFamilyMember(null) }
        }

        DcCard(stringResource(R.string.profile_dentists)) {
            profile.dentists.forEach { dentist ->
                val npi = dentist.npi.ifBlank { stringResource(R.string.profile_dentist_no_npi) }
                CardRow(dentist.name, npi) { onEditDentist(dentist.id) }
            }
            CardAddButton(stringResource(R.string.profile_add_dentist)) { onEditDentist(null) }
        }

        ClaimFormCard(template, ai)

        Spacer(Modifier.height(6.dp))
        Column {
            if (showErrors && errors.isNotEmpty()) ErrorText(stringResource(R.string.fix_fields))
            if (saveFailed) ErrorText(stringResource(R.string.save_failed))
        }
        PrimaryButton(stringResource(R.string.profile_save), onClick = {
            showErrors = true
            if (errors.isNotEmpty()) return@PrimaryButton
            scope.launch {
                try {
                    repository.update { it.copy(subscriber = toSave) }
                    onBack()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    saveFailed = true
                }
            }
        })
    }
}

/** While editing, the date holds digits only; on save it becomes MM/DD/YYYY and text is trimmed. */
internal object SubscriberDraft {
    fun from(saved: Subscriber): Subscriber = saved.copy(dateOfBirth = DateText.digitsOf(saved.dateOfBirth))

    fun toSaved(draft: Subscriber): Subscriber = draft.copy(
        firstName = draft.firstName.trim(),
        lastName = draft.lastName.trim(),
        dateOfBirth = DateText.format(draft.dateOfBirth),
        subscriberId = draft.subscriberId.trim(),
        groupNumber = draft.groupNumber.trim(),
        employer = draft.employer.trim(),
        address = draft.address.copy(
            street = draft.address.street.trim(),
            city = draft.address.city.trim(),
            state = draft.address.state.trim().uppercase(),
            zip = draft.address.zip.trim(),
        ),
    )

    fun errors(s: Subscriber, today: LocalDate, required: String): Map<String, String> = buildMap {
        if (s.firstName.isBlank()) put("firstName", required)
        if (s.lastName.isBlank()) put("lastName", required)
        FieldRules.pastDate(s.dateOfBirth, today)?.let { put("dateOfBirth", it) }
        FieldRules.state(s.address.state)?.let { put("state", it) }
        FieldRules.zip(s.address.zip)?.let { put("zip", it) }
    }
}

@Composable
internal fun GenderChoice(label: String, selected: Gender?, onSelect: (Gender) -> Unit) {
    ChoiceRow(
        label = label,
        options = listOf(
            Gender.F to stringResource(R.string.gender_f),
            Gender.M to stringResource(R.string.gender_m),
            Gender.U to stringResource(R.string.gender_u),
        ),
        selected = selected,
        onSelect = onSelect,
    )
}

@Composable
internal fun relationshipLabel(relationship: Relationship): String = stringResource(
    when (relationship) {
        Relationship.Spouse -> R.string.relationship_spouse
        Relationship.DependentChild -> R.string.relationship_dependent_child
        Relationship.Other -> R.string.relationship_other
    },
)
