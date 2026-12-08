package com.greybox.projectmesh.viewModel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.arch.StateViewModel
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.user.UserRepository
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

@Immutable
data class SendUiState(
    val outgoingTransfers: List<AppServer.OutgoingTransferInfo> = emptyList(),
    // Keyed by IP address. A missing entry means the name is not known yet.
    val deviceNames: Map<String, String> = emptyMap(),
)

class SendScreenViewModel(
    di: DI,
    savedStateHandle: SavedStateHandle,
) : StateViewModel<SendUiState>(SendUiState()),
    DIAware {
    override val di = di
    private val appServer: AppServer by instance()
    private val userRepository: UserRepository by instance()

    init {
        appServer.outgoingTransfers
            .onEach { transfers -> setState { copy(outgoingTransfers = transfers) } }
            .launchIn(viewModelScope)
        userRepository
            .connectedUserNames()
            .onEach { names -> setState { copy(deviceNames = names) } }
            .launchIn(viewModelScope)
    }

    fun onDelete(transfer: AppServer.OutgoingTransferInfo) {
        viewModelScope.launch {
            appServer.removeOutgoingTransfer(transfer.id)
        }
    }
}
