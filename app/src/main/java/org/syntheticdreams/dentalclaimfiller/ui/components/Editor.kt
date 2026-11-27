package org.syntheticdreams.dentalclaimfiller.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.serialization.KSerializer
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.data.EncryptedStore
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors

/** Keeps a serializable draft across rotation and process death as JSON. */
fun <T> jsonSaver(serializer: KSerializer<T>): Saver<T, String> = Saver(
    save = { EncryptedStore.json.encodeToString(serializer, it) },
    restore = { EncryptedStore.json.decodeFromString(serializer, it) },
)

/** Scrolling form screen on the ground colour with the design's 20 dp padding. */
@Composable
fun FormScreen(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DcColors.Ground)
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
fun LoadingScreen() {
    Box(Modifier.fillMaxSize().background(DcColors.Ground), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = DcColors.Primary)
    }
}

/**
 * Handles system back and the screen's back arrow. With unsaved changes it asks first.
 * Returns the function the back arrow should call.
 */
@Composable
fun rememberLeaveGuard(hasChanges: Boolean, onLeave: () -> Unit): () -> Unit {
    var asking by rememberSaveable { mutableStateOf(false) }
    val request = { if (hasChanges) asking = true else onLeave() }
    BackHandler(onBack = request)
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_body)) },
            confirmButton = {
                TextButton(onClick = { asking = false; onLeave() }) { Text(stringResource(R.string.discard_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) { Text(stringResource(R.string.keep_editing)) }
            },
            containerColor = DcColors.Surface,
        )
    }
    return request
}

/** Yes/no confirmation for removing something. */
@Composable
fun ConfirmRemoveDialog(title: String, body: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.remove)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        containerColor = DcColors.Surface,
    )
}
