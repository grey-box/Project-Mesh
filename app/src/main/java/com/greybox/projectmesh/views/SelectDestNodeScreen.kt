package com.greybox.projectmesh.views

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.greybox.projectmesh.ViewModelFactory
import com.greybox.projectmesh.viewModel.PingScreenViewModel
import com.greybox.projectmesh.viewModel.SelectDestNodeScreenViewModel
import com.greybox.projectmesh.viewModel.SelectDestNodeUiState
import com.greybox.projectmesh.viewModel.SelectDestPhase
import org.kodein.di.compose.localDI
import com.greybox.projectmesh.extension.WifiListItem
import com.greybox.projectmesh.ui.theme.MeshTheme
import com.ustadmobile.meshrabiya.ext.addressToDotNotation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.ui.res.stringResource
import com.greybox.projectmesh.R
import com.greybox.projectmesh.components.MeshEmptyState
@Composable
fun SelectDestNodeScreen(
    uris: List<Uri>,
    popBackWhenDone: () -> Unit,
    viewModel: SelectDestNodeScreenViewModel = viewModel(
        factory = ViewModelFactory(
            di = localDI(),
            owner = LocalSavedStateRegistryOwner.current,
            vmFactory = { di, savedStateHandle -> SelectDestNodeScreenViewModel(di, savedStateHandle, uris) },
            defaultArgs = null,
        )
    )
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val phase = uiState.phase
    LaunchedEffect(phase) {
        if (phase is SelectDestPhase.Sent) popBackWhenDone()
    }
    DisplayAllNodesToSelect(
        uiState = uiState,
        onClickReceiver = viewModel::onClickReceiver,
    )
}

@Composable
fun DisplayAllNodesToSelect(
    uiState: SelectDestNodeUiState,
    onClickReceiver: (Int) -> Unit,
) {
    // Sent keeps the spinner up so the list does not flash back before the screen pops.
    val inProgressDevice =
        when (val phase = uiState.phase) {
            SelectDestPhase.Choosing -> null
            is SelectDestPhase.Contacting -> phase.device
            is SelectDestPhase.Sent -> phase.device
        }
    if (inProgressDevice == null && uiState.allNodes.isEmpty()) {
        MeshEmptyState(
            icon = Icons.Default.Devices,
            title = stringResource(R.string.network_empty_title),
            body = stringResource(R.string.network_empty_body),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize()
    ){
        if(inProgressDevice != null) {
            item("inprogress") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(MeshTheme.spacing.sm),
                    )
                    Text(
                        modifier = Modifier.padding(MeshTheme.spacing.sm),
                        text = stringResource(R.string.select_dest_contacting, inProgressDevice),
                    )
                }
            }
        }
        else{
            items(
                items = uiState.allNodes.entries.toList(),
                key = {it.key}
            ){ entry ->
                WifiListItem(
                    wifiAddress = entry.key,
                    wifiEntry = entry.value,
                    name = uiState.deviceNames[entry.key.addressToDotNotation()],
                    onClick = {
                        onClickReceiver(entry.key)
                    }
                )
            }
        }
    }
}