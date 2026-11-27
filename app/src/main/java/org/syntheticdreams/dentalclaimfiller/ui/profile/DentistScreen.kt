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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.data.Dentist
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
import org.syntheticdreams.dentalclaimfiller.ui.components.ConfirmRemoveDialog
import org.syntheticdreams.dentalclaimfiller.ui.components.DcTextField
import org.syntheticdreams.dentalclaimfiller.ui.components.ErrorText
import org.syntheticdreams.dentalclaimfiller.ui.components.FormScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.LoadingScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.PrimaryButton
import org.syntheticdreams.dentalclaimfiller.ui.components.QuietButton
import org.syntheticdreams.dentalclaimfiller.ui.components.ScreenHeader
import org.syntheticdreams.dentalclaimfiller.ui.components.jsonSaver
import org.syntheticdreams.dentalclaimfiller.ui.components.rememberLeaveGuard
import org.syntheticdreams.dentalclaimfiller.validate.FieldRules

/** The saved-dentist editor (DESIGN.md, "States the designs do not show"). [dentistId] null means a new one. */
@Composable
fun DentistScreen(repository: ProfileRepository, dentistId: String?, onDone: () -> Unit) {
    val state by repository.state.collectAsState()
    val ready = state as? ProfileState.Ready ?: return LoadingScreen()
    val existing = dentistId?.let { id -> ready.profile.dentists.firstOrNull { it.id == id } }
    val isNew = existing == null
    val scope = rememberCoroutineScope()

    val saved = remember(existing) { existing ?: Dentist() }
    var draft by rememberSaveable(stateSaver = jsonSaver(Dentist.serializer())) { mutableStateOf(saved) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    val hasChanges = if (isNew) draft.copy(id = saved.id) != saved else draft != saved
    val leave = rememberLeaveGuard(hasChanges, onDone)
    val toSave = draft.copy(
        name = draft.name.trim(),
        address = draft.address.trim(),
        phone = draft.phone.trim(),
        license = draft.license.trim(),
        npi = draft.npi.filter { it.isDigit() },
    )
    val required = stringResource(R.string.required)
    val errors = buildMap {
        if (toSave.name.isBlank()) put("name", required)
        // Check what was typed, so letters in the NPI are reported rather than dropped.
        FieldRules.npi(draft.npi)?.let { put("npi", it) }
    }
    // The NPI error shows as soon as ten-plus digits or a non-digit is typed, as in the Review design.
    fun err(field: String) = if (showErrors || (field == "npi" && draft.npi.length >= 10)) errors[field] else null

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
            title = stringResource(if (isNew) R.string.dentist_title_new else R.string.dentist_title_edit),
            caption = stringResource(R.string.dentist_caption),
            onBack = leave,
            backLabel = stringResource(R.string.back),
        )
        DcTextField(
            label = stringResource(R.string.dentist_name),
            value = draft.name,
            onValueChange = { draft = draft.copy(name = it) },
            error = err("name"),
            capitalization = KeyboardCapitalization.Words,
        )
        DcTextField(
            label = stringResource(R.string.dentist_address),
            value = draft.address,
            onValueChange = { draft = draft.copy(address = it) },
            placeholder = stringResource(R.string.dentist_address_hint),
            capitalization = KeyboardCapitalization.Words,
        )
        DcTextField(
            label = stringResource(R.string.dentist_phone),
            value = draft.phone,
            onValueChange = { draft = draft.copy(phone = it) },
            keyboardType = KeyboardType.Phone,
        )
        DcTextField(
            label = stringResource(R.string.dentist_license),
            value = draft.license,
            onValueChange = { draft = draft.copy(license = it) },
            capitalization = KeyboardCapitalization.Characters,
        )
        DcTextField(
            label = stringResource(R.string.dentist_npi),
            value = draft.npi,
            onValueChange = { draft = draft.copy(npi = it.take(14)) },
            error = err("npi"),
            keyboardType = KeyboardType.Number,
        )

        Spacer(Modifier.height(6.dp))
        if (showErrors && errors.isNotEmpty()) ErrorText(stringResource(R.string.fix_fields))
        if (saveFailed) ErrorText(stringResource(R.string.save_failed))
        PrimaryButton(stringResource(R.string.save), onClick = {
            showErrors = true
            if (errors.isEmpty()) write { it.upsertDentist(toSave) }
        })
        if (!isNew) QuietButton(stringResource(R.string.dentist_remove), onClick = { confirmRemove = true })
    }

    if (confirmRemove && existing != null) {
        ConfirmRemoveDialog(
            title = stringResource(R.string.family_remove_title, existing.name),
            body = stringResource(R.string.family_remove_body),
            onConfirm = { confirmRemove = false; write { it.removeDentist(existing.id) } },
            onDismiss = { confirmRemove = false },
        )
    }
}
