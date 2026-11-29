package org.syntheticdreams.dentalclaimfiller.ui.profile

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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.extract.DocumentAnswer
import org.syntheticdreams.dentalclaimfiller.extract.DocumentFill
import org.syntheticdreams.dentalclaimfiller.extract.DocumentKind
import org.syntheticdreams.dentalclaimfiller.data.FamilyMember
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
import org.syntheticdreams.dentalclaimfiller.data.Relationship
import org.syntheticdreams.dentalclaimfiller.ui.components.ChoiceRow
import org.syntheticdreams.dentalclaimfiller.ui.components.ConfirmRemoveDialog
import org.syntheticdreams.dentalclaimfiller.ui.components.DcDateField
import org.syntheticdreams.dentalclaimfiller.ui.components.DcTextField
import org.syntheticdreams.dentalclaimfiller.ui.components.ErrorText
import org.syntheticdreams.dentalclaimfiller.ui.components.FieldPair
import org.syntheticdreams.dentalclaimfiller.ui.components.FormScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.LoadingScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.PrimaryButton
import org.syntheticdreams.dentalclaimfiller.ui.components.QuietButton
import org.syntheticdreams.dentalclaimfiller.ui.components.ScreenHeader
import org.syntheticdreams.dentalclaimfiller.ui.components.jsonSaver
import org.syntheticdreams.dentalclaimfiller.ui.components.rememberLeaveGuard
import org.syntheticdreams.dentalclaimfiller.validate.DateText
import org.syntheticdreams.dentalclaimfiller.validate.FieldRules
import java.time.LocalDate

/** Adds or edits one covered family member. [memberId] null means a new one. Saves straight to the profile. */
@Composable
fun FamilyMemberScreen(repository: ProfileRepository, memberId: String?, onDone: () -> Unit, app: DentalClaimApp) {
    val state by repository.state.collectAsState()
    val ready = state as? ProfileState.Ready ?: return LoadingScreen()
    val existing = memberId?.let { id -> ready.profile.family.firstOrNull { it.id == id } }
    val isNew = existing == null
    val scope = rememberCoroutineScope()

    val saved = remember(existing) { existing?.let { it.copy(dateOfBirth = DateText.digitsOf(it.dateOfBirth)) } ?: FamilyMember() }
    var draft by rememberSaveable(stateSaver = jsonSaver(FamilyMember.serializer())) { mutableStateOf(saved) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    // A new member counts as changed once anything is typed.
    val hasChanges = if (isNew) draft.copy(id = saved.id) != saved else draft != saved
    val leave = rememberLeaveGuard(hasChanges, onDone)
    val toSave = draft.copy(
        firstName = draft.firstName.trim(),
        lastName = draft.lastName.trim(),
        dateOfBirth = DateText.format(draft.dateOfBirth),
    )
    val required = stringResource(R.string.required)
    val errors = buildMap {
        if (toSave.firstName.isBlank()) put("firstName", required)
        if (toSave.lastName.isBlank()) put("lastName", required)
        FieldRules.pastDate(toSave.dateOfBirth, LocalDate.now())?.let { put("dateOfBirth", it) }
    }
    fun err(field: String) = if (showErrors) errors[field] else null

    fun write(change: (Profile) -> Profile) {
        scope.launch {
            try {
                repository.update(change)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saveFailed = true
            }
        }
    }

    FormScreen {
        ScreenHeader(
            title = stringResource(if (isNew) R.string.family_title_new else R.string.family_title_edit),
            caption = stringResource(R.string.family_caption),
            onBack = leave,
            backLabel = stringResource(R.string.back),
        )
        DocumentScanCard(app, listOf(DocumentKind.DriverLicense)) { answer ->
            val license = (answer as? DocumentAnswer.License)?.license ?: return@DocumentScanCard emptyList()
            val filled = DocumentFill.memberFromLicense(draft, license, LocalDate.now())
            draft = filled.value
            filled.fields
        }
        FieldPair {
            DcTextField(
                label = stringResource(R.string.first_name),
                value = draft.firstName,
                onValueChange = { draft = draft.copy(firstName = it) },
                error = err("firstName"),
                capitalization = KeyboardCapitalization.Words,
                modifier = Modifier.weight(1f),
            )
            DcTextField(
                label = stringResource(R.string.last_name),
                value = draft.lastName,
                onValueChange = { draft = draft.copy(lastName = it) },
                error = err("lastName"),
                capitalization = KeyboardCapitalization.Words,
                modifier = Modifier.weight(1f),
            )
        }
        ChoiceRow(
            label = stringResource(R.string.relationship_label),
            options = listOf(
                Relationship.Spouse to stringResource(R.string.relationship_spouse),
                Relationship.DependentChild to stringResource(R.string.relationship_dependent_child),
                Relationship.Other to stringResource(R.string.relationship_other),
            ),
            selected = draft.relationship,
            onSelect = { draft = draft.copy(relationship = it) },
        )
        DcDateField(
            label = stringResource(R.string.date_of_birth),
            digits = draft.dateOfBirth,
            onDigitsChange = { draft = draft.copy(dateOfBirth = it) },
            error = err("dateOfBirth"),
        )
        GenderChoice(stringResource(R.string.gender_label), draft.gender) { draft = draft.copy(gender = it) }

        Spacer(Modifier.height(6.dp))
        if (showErrors && errors.isNotEmpty()) ErrorText(stringResource(R.string.fix_fields))
        if (saveFailed) ErrorText(stringResource(R.string.save_failed))
        PrimaryButton(stringResource(R.string.save), onClick = {
            showErrors = true
            if (errors.isEmpty()) write { it.upsertFamily(toSave) }
        })
        if (!isNew) QuietButton(stringResource(R.string.family_remove), onClick = { confirmRemove = true })
    }

    if (confirmRemove && existing != null) {
        ConfirmRemoveDialog(
            title = stringResource(R.string.family_remove_title, existing.fullName),
            body = stringResource(R.string.family_remove_body),
            onConfirm = { confirmRemove = false; write { it.removeFamily(existing.id) } },
            onDismiss = { confirmRemove = false },
        )
    }
}
