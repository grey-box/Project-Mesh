package com.greybox.projectmesh.viewModel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.arch.StateViewModel
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.user.UserRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance

@Immutable
data class SendUiState(
    val outgoingTransfers: List<AppServer.OutgoingTransferInfo> = emptyList(),
    // Keyed by host address. A missing entry means the name is not known yet.
    val recipientNames: Map<String, String> = emptyMap(),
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
        // Separate collector so a slow name lookup never holds back progress updates.
        appServer.outgoingTransfers
            .map { transfers -> transfers.mapNotNull { it.toHost.hostAddress }.toSet() }
            // Progress updates re-emit the list many times per second; look names up
            // only when the set of recipients changes.
            .distinctUntilChanged()
            .map { hosts -> lookUpNames(hosts) }
            .onEach { names -> setState { copy(recipientNames = names) } }
            .launchIn(viewModelScope)
    }

    private suspend fun lookUpNames(hosts: Set<String>): Map<String, String> =
        withContext(Dispatchers.IO) {
            hosts
                .mapNotNull { host ->
                    userRepository.getUserByIp(host)?.name?.let { name -> host to name }
                }.toMap()
        }

    fun onDelete(transfer: AppServer.OutgoingTransferInfo) {
        viewModelScope.launch {
            appServer.removeOutgoingTransfer(transfer.id)
        }
    }
}
