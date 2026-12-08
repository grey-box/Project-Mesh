package com.greybox.projectmesh.viewModel

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.arch.StateViewModel
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.user.UserRepository
import com.ustadmobile.meshrabiya.ext.addressToByteArray
import com.ustadmobile.meshrabiya.ext.addressToDotNotation
import com.ustadmobile.meshrabiya.vnet.AndroidVirtualNode
import com.ustadmobile.meshrabiya.vnet.VirtualNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import timber.log.Timber
import java.net.InetAddress

sealed interface SelectDestPhase {
    data object Choosing : SelectDestPhase

    data class Contacting(
        val device: String,
    ) : SelectDestPhase

    data class Sent(
        val device: String,
    ) : SelectDestPhase
}

@Immutable
data class SelectDestNodeUiState(
    val allNodes: Map<Int, VirtualNode.LastOriginatorMessage> = emptyMap(),
    val phase: SelectDestPhase = SelectDestPhase.Choosing,
    // Keyed by IP address. A missing entry means the name is not known yet.
    val deviceNames: Map<String, String> = emptyMap(),
)

class SelectDestNodeScreenViewModel(
    di: DI,
    savedStateHandle: SavedStateHandle,
    private val sendUris: List<Uri>,
) : StateViewModel<SelectDestNodeUiState>(SelectDestNodeUiState()),
    DIAware {
    override val di = di
    private val appServer: AppServer by instance()
    private val node: AndroidVirtualNode by instance()
    private val userRepository: UserRepository by instance()

    init {
        node.state
            .onEach { nodeState -> setState { copy(allNodes = nodeState.originatorMessages) } }
            .launchIn(viewModelScope)
        userRepository
            .connectedUserNames()
            .onEach { names -> setState { copy(deviceNames = names) } }
            .launchIn(viewModelScope)
    }

    fun onClickReceiver(address: Int) {
        // convert the ip address to byte array, then convert it to InetAddress object
        // which can be used to perform network operation
        val inetAddress = InetAddress.getByAddress(address.addressToByteArray())
        val device = address.addressToDotNotation()
        Timber.tag("uri_track_onClickReveiver").d("inetAddress: $inetAddress")
        setState { copy(phase = SelectDestPhase.Contacting(device)) }
        Timber.tag("uri_track_onClickReveiver").d("sendUris: $sendUris")
        viewModelScope.launch {
            val transfer =
                withContext(Dispatchers.IO) {
                    sendUris
                        .map { uri ->
                            async {
                                try {
                                    Timber.tag("uri_track_onClickReveiver_Loop").d(uri.toString())
                                    val response =
                                        appServer.addOutgoingTransfer(
                                            uri = uri,
                                            toNode = inetAddress,
                                        )
                                    Timber.tag("uri_track_onClickReveiver_Loop").d("response: $response")
                                    true
                                } catch (e: Exception) {
                                    Timber.tag("AppServer").e(e, "Exception attempting to send a file to destination")
                                    false
                                }
                            }
                        }.awaitAll()
                }
            // Any one file sent is enough to leave. If all fail the phase stays
            // Contacting; that dead end is known and will be fixed separately.
            if (transfer.any { it }) {
                Timber.tag("uri_track_onClickReveiver").d("send complete")
                setState { copy(phase = SelectDestPhase.Sent(device)) }
            }
        }
    }
}
