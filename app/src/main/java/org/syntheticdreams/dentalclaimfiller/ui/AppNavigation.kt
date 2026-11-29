package org.syntheticdreams.dentalclaimfiller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.syntheticdreams.dentalclaimfiller.BuildConfig
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import androidx.compose.ui.res.stringResource
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.data.Claim
import org.syntheticdreams.dentalclaimfiller.data.ClaimsState
import org.syntheticdreams.dentalclaimfiller.data.DisplayText
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
import org.syntheticdreams.dentalclaimfiller.data.patientName
import org.syntheticdreams.dentalclaimfiller.pdf.TemplateState
import org.syntheticdreams.dentalclaimfiller.ui.home.ClaimRowData
import org.syntheticdreams.dentalclaimfiller.ui.home.ClaimRowStatus
import org.syntheticdreams.dentalclaimfiller.ui.home.ReadingStatus
import org.syntheticdreams.dentalclaimfiller.ui.consent.ConsentScreen
import org.syntheticdreams.dentalclaimfiller.ui.privacy.PrivacyScreen
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceStatus
import org.syntheticdreams.dentalclaimfiller.ui.home.rememberReceiptCapture
import org.syntheticdreams.dentalclaimfiller.ui.reading.ReadingScreen
import org.syntheticdreams.dentalclaimfiller.ui.ready.PdfReadyScreen
import org.syntheticdreams.dentalclaimfiller.ui.review.ReviewScreen
import org.syntheticdreams.dentalclaimfiller.validate.ClaimRules
import java.time.LocalDate
import org.syntheticdreams.dentalclaimfiller.ui.debug.ExtractDebugScreen
import org.syntheticdreams.dentalclaimfiller.ui.debug.PdfTestScreen
import org.syntheticdreams.dentalclaimfiller.ui.home.HomeScreen
import org.syntheticdreams.dentalclaimfiller.ui.profile.DentistScreen
import org.syntheticdreams.dentalclaimfiller.ui.profile.FamilyMemberScreen
import org.syntheticdreams.dentalclaimfiller.ui.profile.ProfileScreen

@Serializable
sealed interface Route {
    @Serializable data object Home : Route
    @Serializable data object Profile : Route
    @Serializable data class FamilyMember(val id: String?) : Route
    @Serializable data class Dentist(val id: String?) : Route
    @Serializable data object ExtractDebug : Route
    @Serializable data object PdfTest : Route
    @Serializable data class Reading(val id: String) : Route
    @Serializable data class Review(val id: String) : Route
    @Serializable data class PdfReady(val id: String) : Route
    @Serializable data class Consent(val id: String) : Route
    @Serializable data object Privacy : Route
}

private val stackSaver = Saver<List<Route>, String>(
    save = { Json.encodeToString(ListSerializer(Route.serializer()), it) },
    restore = { Json.decodeFromString(ListSerializer(Route.serializer()), it) },
)

/**
 * A small back stack. Screens below the top keep their rememberSaveable state (so a
 * half-filled profile survives a trip to the family member editor); popped screens drop it.
 */
@Composable
fun AppNavigation(app: DentalClaimApp) {
    var stack by rememberSaveable(stateSaver = stackSaver) { mutableStateOf(listOf<Route>(Route.Home)) }
    val holder = rememberSaveableStateHolder()

    fun push(route: Route) {
        stack = stack + route
    }
    /** Replaces the whole stack; screens that are no longer on it drop their saved state. */
    fun setStack(next: List<Route>) {
        val keep = next.mapIndexed { i, r -> stateKey(i, r) }.toSet()
        stack.forEachIndexed { i, r -> stateKey(i, r).let { if (it !in keep) holder.removeState(it) } }
        stack = next
    }
    fun pop() {
        if (stack.size > 1) setStack(stack.dropLast(1))
    }
    fun replaceTop(route: Route) = setStack(stack.dropLast(1) + route)

    // Screens with unsaved changes register their own handler, which wins over this one.
    BackHandler(enabled = stack.size > 1, onBack = ::pop)

    val route = stack.last()
    holder.SaveableStateProvider(stateKey(stack.lastIndex, route)) {
        when (route) {
            Route.Home -> {
                val profileState by app.profileRepository.state.collectAsState()
                val claimsState by app.claimRepository.state.collectAsState()
                val templateState by app.claimFormTemplate.state.collectAsState()
                val profile = (profileState as? ProfileState.Ready)?.profile
                val claims = (claimsState as? ClaimsState.Ready)?.claims.orEmpty()
                val model by app.onDeviceModel.state.collectAsState()
                val settings by app.settings.state.collectAsState()
                val capture = rememberReceiptCapture(app) { id -> push(Route.Reading(id)) }
                HomeScreen(
                    onPhotographReceipt = capture.takePhoto,
                    onChooseFromGallery = capture.chooseFromGallery,
                    onOpenPrivacy = { push(Route.Privacy) },
                    readingStatus = when {
                        settings.simulateNoOnDeviceModel -> ReadingStatus.Cloud
                        model.status == OnDeviceStatus.Unavailable -> ReadingStatus.Cloud
                        // Downloadable means the model is not on the phone yet either.
                        model.status == OnDeviceStatus.Downloading ||
                            model.status == OnDeviceStatus.Downloadable -> ReadingStatus.Downloading
                        else -> ReadingStatus.OnDevice
                    },
                    onOpenProfile = { push(Route.Profile) },
                    subscriberName = profile?.subscriber?.takeIf { it.isSetUp }?.fullName,
                    claims = if (profile == null) emptyList() else claimRows(claims, profile, templateState is TemplateState.Ready, stringResource(R.string.home_no_patient)),
                    onOpenClaim = { id ->
                        val claim = claims.firstOrNull { it.id == id }
                        push(if (claim?.form != null) Route.PdfReady(id) else Route.Review(id))
                    },
                    notice = when {
                        capture.failed -> stringResource(R.string.home_photo_failed)
                        (claimsState as? ClaimsState.Ready)?.wasReset == true -> stringResource(R.string.home_claims_reset)
                        else -> null
                    },
                    preparing = capture.preparing,
                    onLogoLongPress = if (BuildConfig.DEBUG) ({ push(Route.ExtractDebug) }) else null,
                )
            }
            is Route.Reading -> ReadingScreen(
                app = app,
                id = route.id,
                onRead = { replaceTop(Route.Review(it)) },
                onNeedsConsent = { replaceTop(Route.Consent(route.id)) },
                onCancel = ::pop,
            )
            is Route.Consent -> {
                val model by app.onDeviceModel.state.collectAsState()
                val settings by app.settings.state.collectAsState()
                ConsentScreen(
                    app = app,
                    id = route.id,
                    phoneFailed = model.status == OnDeviceStatus.Available && !settings.simulateNoOnDeviceModel,
                    onSend = { replaceTop(Route.Reading(route.id)) },
                    onByHand = { replaceTop(Route.Review(route.id)) },
                    onOpenPrivacy = { push(Route.Privacy) },
                    onClose = ::pop,
                )
            }
            Route.Privacy -> PrivacyScreen(app, onBack = ::pop)
            is Route.Review -> ReviewScreen(
                app = app,
                id = route.id,
                onBack = ::pop,
                onOpenProfile = { push(Route.Profile) },
                onReadAgain = { replaceTop(Route.Reading(it)) },
                onMade = { setStack(listOf(Route.Home, Route.PdfReady(it))) },
            )
            is Route.PdfReady -> PdfReadyScreen(
                app = app,
                id = route.id,
                onBack = ::pop,
                onEdit = { push(Route.Review(route.id)) },
            )
            Route.Profile -> ProfileScreen(
                repository = app.profileRepository,
                onBack = ::pop,
                onEditFamilyMember = { push(Route.FamilyMember(it)) },
                onEditDentist = { push(Route.Dentist(it)) },
                template = app.claimFormTemplate,
                ai = app.claimAi,
                app = app,
            )
            is Route.FamilyMember -> FamilyMemberScreen(app.profileRepository, route.id, onDone = ::pop, app = app)
            is Route.Dentist -> DentistScreen(app.profileRepository, route.id, onDone = ::pop)
            Route.ExtractDebug -> if (BuildConfig.DEBUG) {
                ExtractDebugScreen(app.claimAi, app.onDeviceModel, onBack = ::pop, onOpenPdfTest = { push(Route.PdfTest) })
            }
            Route.PdfTest -> if (BuildConfig.DEBUG) {
                PdfTestScreen(app, onBack = ::pop)
            }
        }
    }
}

private fun stateKey(index: Int, route: Route) = "$index:$route"

/** Rows for Home: newest first, with the same rules the review screen uses for the status. */
private fun claimRows(claims: List<Claim>, profile: Profile, formImported: Boolean, noPatient: String): List<ClaimRowData> {
    val today = LocalDate.now()
    return claims.map { claim ->
        val status = when {
            claim.form != null -> ClaimRowStatus.PdfReady
            else -> ClaimRules.errorCount(ClaimRules.check(claim, profile, formImported, today))
                .let { if (it > 0) ClaimRowStatus.Issues(it) else ClaimRowStatus.ReadyToMake }
        }
        ClaimRowData(
            id = claim.id,
            patient = patientName(claim.patientId, profile) ?: claim.patientName.ifBlank { noPatient },
            detail = listOf(claim.dentist.name, DisplayText.date(claim.dateOfService)).filter { it.isNotBlank() }.joinToString(" · "),
            amount = claim.linesTotalCents?.let(DisplayText::dollars) ?: "—",
            status = status,
        )
    }
}
