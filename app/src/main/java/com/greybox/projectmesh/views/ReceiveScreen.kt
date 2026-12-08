package com.greybox.projectmesh.views

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.greybox.projectmesh.R
import com.greybox.projectmesh.ViewModelFactory
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.viewModel.ReceiveScreenViewModel
import org.kodein.di.compose.localDI
import androidx.compose.material3.HorizontalDivider
import com.greybox.projectmesh.BuildConfig
import com.greybox.projectmesh.ui.theme.MeshTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.greybox.projectmesh.components.MeshEmptyState

@Composable
fun ReceiveScreen(
    viewModel: ReceiveScreenViewModel = viewModel(
        factory = ViewModelFactory(
            di = localDI(),
            owner = LocalSavedStateRegistryOwner.current,
            vmFactory = { di, savedStateHandle -> ReceiveScreenViewModel(di, savedStateHandle) },
            defaultArgs = null,
        )
    ),
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.autoAcceptWhileVisible()
        }
    }

    val context = LocalContext.current

    LaunchedEffect(uiState.userMessage?.id) {
        uiState.userMessage?.let { message ->
            Toast.makeText(context, message.textRes, Toast.LENGTH_LONG).show()
            viewModel.onUserMessageShown()
        }
    }

    if (uiState.incomingTransfers.isEmpty()) {
        MeshEmptyState(
            icon = Icons.Default.Download,
            title = stringResource(R.string.receive_empty_title),
            body = stringResource(R.string.receive_empty_body),
        )
        return
    }

    // Delete removes the file from the phone and cannot be undone, and the button sits
    // beside Download, so it asks first.
    var pendingDelete by remember { mutableStateOf<AppServer.IncomingTransferInfo?>(null) }
    pendingDelete?.let { transfer ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_file_title)) },
            text = { Text(stringResource(R.string.delete_file_body, transfer.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.onDelete(transfer)
                        pendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(
            items = uiState.incomingTransfers,
            key = {"${it.fromHost.hostAddress}-${it.id}-${it.requestReceivedTime}".hashCode()}
        ){ transfer ->
            ListItem(
                modifier = Modifier
                    .clickable {
                        openReceivedFile(context, transfer)
                    }
                    .fillMaxWidth(),
                headlineContent = {
                    Text(transfer.name)
                },
                supportingContent = {
                    Column{
                        val fromHostAddress = transfer.fromHost.hostAddress
                        Text(stringResource(id = R.string.from) + ":")
                        Text("${transfer.deviceName}(${fromHostAddress})")
                        Text(stringResource(id = R.string.status) + ": " + transferStatusLabel(transfer.status))
                        Text(autoConvertByte(transfer.transferred) + "/" + autoConvertByte(transfer.size))
                        TransferProgress(transfer.status, transfer.transferred, transfer.size)
                        if(transfer.status == AppServer.Status.COMPLETED){
                            Text(stringResource(id = R.string.elapsed_time) + ": ${autoConvertMS(transfer.transferTime)}")
                        }
                        if(transfer.status == AppServer.Status.PENDING){
                            // Labelled buttons, not two bare icons: this is the one
                            // decision the screen asks for.
                            Row(
                                modifier = Modifier.padding(top = MeshTheme.spacing.sm),
                                horizontalArrangement = Arrangement.spacedBy(MeshTheme.spacing.sm),
                            ) {
                                Button(onClick = { viewModel.onAccept(transfer) }) {
                                    Text(stringResource(R.string.accept))
                                }
                                OutlinedButton(onClick = { viewModel.onDecline(transfer) }) {
                                    Text(stringResource(R.string.decline))
                                }
                            }
                        }
                    }
                },
                trailingContent = {
                    if(transfer.status == AppServer.Status.COMPLETED){
                        Row (
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(MeshTheme.spacing.sm) // Space between buttons
                        ){
                            IconButton(onClick = { pendingDelete = transfer }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                            }
                            IconButton(onClick = { viewModel.onDownload(transfer) }) {
                                Icon(Icons.Default.Download, contentDescription = stringResource(R.string.download))
                            }
                        }
                    }
                    else if(transfer.status == AppServer.Status.DECLINED || transfer.status == AppServer.Status.FAILED){
                        Row (
                            verticalAlignment = Alignment.CenterVertically
                        ){
                            IconButton(onClick = { pendingDelete = transfer }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                            }
                        }
                    }
                }
            )
            HorizontalDivider()
        }
    }
}

/** Opens a completed transfer in whichever app handles its type. Shared with the chat screen. */
fun openReceivedFile(context: Context, transfer: AppServer.IncomingTransferInfo){
    // get the file from the IncomingTransferInfo object
    val file = transfer.file
    // only when the file transfer completed and the file is not null
    if (file != null && transfer.status == AppServer.Status.COMPLETED){
        // Generate a content URI for the file, it provide secure access to files
        val uri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            file
        )            // allow the system to find an app capable of handling and viewing the file
        val intent = Intent(Intent.ACTION_VIEW).apply {
            // The flag is set to ensure the receiving app can temporarily access the file uri with read permission
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            // determine the MIME type based on the file's extension using MimeTypeMap
            // If the MIME type cannot be determined, a default (*/*) fallback is used
            val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension)?: "*/*"
            // Sets the URI and the MIME type on the intent so that the system can know
            // what kind of file it is dealing with and suggest the appropriate apps.
            setDataAndType(uri, mimeType)
        }

        // If an app is found, it launches the intent, allowing the user to view the file.
        // Otherwise, it shows a Toast message informing the user that File cannot be opened.
        if(intent.resolveActivity(context.packageManager) != null){
            try{
                context.startActivity(intent)
            }
            catch (e: Exception){
                // Was "Error opening file: ${e.message}", which showed the user a raw
                // exception string in a Toast that vanishes in two seconds and cannot
                // be re-read. SC 3.3.1.
                Toast.makeText(
                    context,
                    context.getString(R.string.error_file_open_failed),
                    Toast.LENGTH_LONG
                ).show()
            }

        }
        else{
            Toast.makeText(context, context.getString(R.string.error_file_open_unsupported), Toast.LENGTH_SHORT).show()
        }
    }
}
