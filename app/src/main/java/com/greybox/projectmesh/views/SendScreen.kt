package com.greybox.projectmesh.views

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.DismissValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.SwipeToDismiss
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.greybox.projectmesh.R
import com.greybox.projectmesh.ViewModelFactory
import com.greybox.projectmesh.components.MeshScreenScaffold
import com.greybox.projectmesh.ui.theme.TransparentButton
import com.greybox.projectmesh.viewModel.SendScreenViewModel
import com.greybox.projectmesh.viewModel.SendUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.kodein.di.compose.localDI
import com.greybox.projectmesh.ui.theme.MeshTheme
import com.greybox.projectmesh.ui.theme.ProjectMeshTheme
import com.greybox.projectmesh.ui.theme.rememberReduceMotion
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import com.greybox.projectmesh.components.MeshEmptyState
import com.greybox.projectmesh.server.AppServer

@Composable
fun SendScreen(
    onSwitchToSelectDestNode: (List<Uri>) -> Unit,
    viewModel: SendScreenViewModel = viewModel(
        factory = ViewModelFactory(
            di = localDI(),
            owner = LocalSavedStateRegistryOwner.current,
            vmFactory = { di, savedStateHandle -> SendScreenViewModel(di, savedStateHandle) },
            defaultArgs = null,
        )
    ),
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    // File picker launcher
    val openDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ){ uris ->
        if (uris.isNotEmpty()){
            onSwitchToSelectDestNode(uris)
        }
    }
//    Box(modifier = Modifier.fillMaxSize()){
//        Column(modifier = Modifier
//            .fillMaxSize()
//            .padding(bottom = 72.dp)) {
//            DisplayAllPendingTransfers(viewModel, uiState)
//        }
//        TransparentButton(onClick = { openDocumentLauncher.launch(arrayOf("*/*")) },
//            modifier = Modifier
//                .align(Alignment.BottomCenter)
//                .padding(16.dp),
//            text = stringResource(id = R.string.send_file),
//            enabled = true
//        )
//    }

    MeshScreenScaffold(
        bottomBar = {
            TransparentButton(onClick = { openDocumentLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier.padding(MeshTheme.spacing.md),
                text = stringResource(id = R.string.send_file),
                enabled = true
            )
        }
    ) { innerPadding ->
        if (uiState.outgoingTransfers.isEmpty()) {
            MeshEmptyState(
                icon = Icons.Default.Upload,
                title = stringResource(R.string.send_empty_title),
                body = stringResource(R.string.send_empty_body),
                modifier = Modifier.padding(innerPadding),
            )
        } else {
            Column(modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)) {
                DisplayAllPendingTransfers(viewModel, uiState)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
// Display all the pending transfers
fun DisplayAllPendingTransfers(
    viewModel: SendScreenViewModel,
    uiState: SendUiState,
){
    val coroutineScope = rememberCoroutineScope()
    // With "Remove animations" on, a swiped-away transfer disappears at once instead of
    // fading for 300ms and then sliding the rest of the list up to fill the gap. SC 2.3.3.
    val reduceMotion = rememberReduceMotion()
    LazyColumn {
        items(
            items = uiState.outgoingTransfers,
            key = { it.id }
        ) {transfer ->
            var isVisible by remember { mutableStateOf(true) }
            val swipeState = rememberSwipeToDismissBoxState(
                confirmValueChange = { dismissValue ->
                    if (dismissValue == SwipeToDismissBoxValue.EndToStart) {
                        coroutineScope.launch {
                            isVisible = false // Start fade-out animation
                            if (!reduceMotion) delay(300) // Let the fade finish first
                            viewModel.onDelete(transfer) // Remove item on swipe
                        }
                        true
                    } else {
                        false
                    }
                }
            )
            AnimatedVisibility(
                visible = isVisible,
                exit = if (reduceMotion) ExitTransition.None
                else fadeOut(animationSpec = tween(300)),
                modifier = if (reduceMotion) Modifier else Modifier.animateItemPlacement()
            ){
                SwipeToDismissBox(
                    state = swipeState,
                    enableDismissFromStartToEnd = false, // Allow swipe only from right to left
                    enableDismissFromEndToStart = true,
                    backgroundContent = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize() // Matches the height of the item being swiped
                                .padding(vertical = MeshTheme.spacing.sm) // Prevents the background from touching top & bottom
                                .background(MeshTheme.colors.error, shape = MeshTheme.shapes.medium),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                // The button on the row names the action; this is the
                                // picture behind a swipe already under way.
                                contentDescription = null,
                                tint = MeshTheme.colors.onError,
                                modifier = Modifier.size(MeshTheme.size.iconLg).padding(end = MeshTheme.spacing.sm)
                            )
                        }
                    },
                    content = {
                        ListItem(
                            headlineContent = { Text(transfer.name) },
                            supportingContent = {
                                Column {
                                    val byteTransferred: Int = transfer.transferred
                                    val byteSize: Int = transfer.size
                                    val toHostAddress = transfer.toHost.hostAddress
                                    val deviceName = toHostAddress?.let { uiState.deviceNames[it] }
                                    Text(
                                        stringResource(
                                            R.string.transfer_to,
                                            deviceName ?: stringResource(R.string.loading),
                                            toHostAddress.orEmpty(),
                                        ),
                                    )
                                    Text(stringResource(id = R.string.status) + ": " + transferStatusLabel(transfer.status))
                                    Text(stringResource(id = R.string.send) + ": ${autoConvertByte(byteTransferred)} / ${autoConvertByte(byteSize)}")
                                    TransferProgress(transfer.status, byteTransferred, byteSize)
                                }
                            },
                            // Swipe was the only way to remove a transfer, which shut out
                            // anyone who cannot make that gesture. Same action, as a button.
                            trailingContent = {
                                IconButton(onClick = { viewModel.onDelete(transfer) }) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.delete),
                                    )
                                }
                            },
                            modifier = Modifier.padding(vertical = MeshTheme.spacing.xs)
                        )
                    },
                )
                HorizontalDivider()
            }
        }
    }
}

/** The transfer state in the user's language, not the enum's name. */
@Composable
fun transferStatusLabel(status: AppServer.Status): String =
    stringResource(
        when (status) {
            AppServer.Status.PENDING -> R.string.transfer_status_pending
            AppServer.Status.IN_PROGRESS -> R.string.transfer_status_in_progress
            AppServer.Status.COMPLETED -> R.string.transfer_status_completed
            AppServer.Status.FAILED -> R.string.transfer_status_failed
            AppServer.Status.DECLINED -> R.string.transfer_status_declined
        },
    )

/** A bar while bytes are moving. The byte counts beside it stay as the exact figure. */
@Composable
fun TransferProgress(
    status: AppServer.Status,
    transferred: Int,
    size: Int,
) {
    if (status == AppServer.Status.IN_PROGRESS && size > 0) {
        LinearProgressIndicator(
            progress = { transferred.toFloat() / size },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = MeshTheme.spacing.xs),
        )
    }
}

fun autoConvertByte(byteSize: Int): String{
    val kb = Math.round(byteSize / 1024.0 * 100) / 100.0
    val mb = Math.round((byteSize / (1024.0 * 1024.0) * 100) / 100.0)
    if (byteSize == 0){
        return "0B"
    }
    else if (mb < 1){
        return "${kb}KB"
    }
    return "${mb}MB"
}

fun autoConvertMS(ms: Int): String {
    val second = Math.round(ms / 1000.0 * 100) / 100.0
    val minute = Math.round((second / 60.0) * 100) / 100.0
    return if (second >= 1 && minute < 1) {
        "${second}s"
    } else if (minute >= 1) {
        "${minute}m"
    } else {
        "${ms}ms"
    }
}