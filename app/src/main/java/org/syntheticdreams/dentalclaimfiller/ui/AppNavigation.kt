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
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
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
    fun pop() {
        if (stack.size <= 1) return
        holder.removeState(stateKey(stack.lastIndex, stack.last()))
        stack = stack.dropLast(1)
    }

    // Screens with unsaved changes register their own handler, which wins over this one.
    BackHandler(enabled = stack.size > 1, onBack = ::pop)

    val route = stack.last()
    holder.SaveableStateProvider(stateKey(stack.lastIndex, route)) {
        when (route) {
            Route.Home -> {
                val profileState by app.profileRepository.state.collectAsState()
                val subscriber = (profileState as? ProfileState.Ready)?.profile?.subscriber
                // Until M4, both receipt actions open the debug extraction screen in debug builds.
                val openDebug = { if (BuildConfig.DEBUG) push(Route.ExtractDebug) }
                HomeScreen(
                    onPhotographReceipt = openDebug,
                    onChooseFromGallery = openDebug,
                    onOpenPrivacy = {},
                    onOpenProfile = { push(Route.Profile) },
                    subscriberName = subscriber?.takeIf { it.isSetUp }?.fullName,
                )
            }
            Route.Profile -> ProfileScreen(
                repository = app.profileRepository,
                onBack = ::pop,
                onEditFamilyMember = { push(Route.FamilyMember(it)) },
                onEditDentist = { push(Route.Dentist(it)) },
                template = app.claimFormTemplate,
            )
            is Route.FamilyMember -> FamilyMemberScreen(app.profileRepository, route.id, onDone = ::pop)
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
