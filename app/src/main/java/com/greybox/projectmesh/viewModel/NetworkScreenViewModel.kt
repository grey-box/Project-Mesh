package com.greybox.projectmesh.viewModel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.arch.StateViewModel
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testing.TestDeviceEntry
import com.greybox.projectmesh.user.UserRepository
import com.ustadmobile.meshrabiya.ext.addressToByteArray
import com.ustadmobile.meshrabiya.vnet.AndroidVirtualNode
import com.ustadmobile.meshrabiya.vnet.LocalNodeState
import com.ustadmobile.meshrabiya.vnet.VirtualNode
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import java.net.InetAddress

/** One row in the node list. The IP string is converted once here, not in the UI. */
@Immutable
data class NodeItem(
    val address: Int,
    val ipAddress: String,
    val entry: VirtualNode.LastOriginatorMessage,
)

@Immutable
data class NetworkUiState(
    val nodes: List<NodeItem> = emptyList(),
    // Keyed by IP address. A missing entry means the name is not known yet.
    val deviceNames: Map<String, String> = emptyMap(),
)

class NetworkScreenViewModel(
    di: DI,
    savedStateHandle: SavedStateHandle,
) : StateViewModel<NetworkUiState>(NetworkUiState()), DIAware {


    override val di = di
    private val node: AndroidVirtualNode by instance()
    private val appServer: AppServer by instance()
    private val userRepository: UserRepository by instance()

    // Behavior preserved from the legacy VM: the test device is always shown.
    // TODO(bug): this is injected in production builds too.
    private val testEntry = TestDeviceEntry.createTestEntry()

    init {
        // NOTE: no synchronous seed. Meshrabiya exposes node.state as Flow (not
        // StateFlow), so there is no .value to read. See PR description.
        node.state
            .onEach { nodeState ->
                setState { withNodeState(nodeState) }
            }
            .launchIn(viewModelScope)
        userRepository
            .connectedUserNames()
            .onEach { names -> setState { copy(deviceNames = names) } }
            .launchIn(viewModelScope)
    }

    /** The ONE node-state -> UI-state mapping. */
    private fun NetworkUiState.withNodeState(nodeState: LocalNodeState): NetworkUiState {
        val allNodes = nodeState.originatorMessages + testEntry
        return copy(
            nodes = allNodes.map { (address, entry) ->
                NodeItem(address = address, ipAddress = address.toIpString(), entry = entry)
            },
        )
    }

    /** User tapped a node: exchange user info. Navigation stays in the UI layer.
     *  AppServer runs both calls in its own IO scope with its own error handling. */
    fun onNodeClicked(ipAddress: String) {
        val addr = InetAddress.getByName(ipAddress)
        appServer.requestRemoteUserInfo(addr)
        appServer.pushUserInfoTo(addr)
    }

    private fun Int.toIpString(): String =
        InetAddress.getByAddress(addressToByteArray()).hostAddress ?: ""
}
