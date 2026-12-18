package com.greybox.projectmesh.mesh

import com.greybox.projectmesh.DeviceStatusManager
import com.ustadmobile.meshrabiya.ext.addressToDotNotation
import com.ustadmobile.meshrabiya.vnet.AndroidVirtualNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Tells [DeviceStatusManager] which peers the node can hear, for as long as the process lives.
 * A peer reaches the chat list this way, so it must not depend on any screen being open.
 */
class PeerReporter(
    private val node: AndroidVirtualNode,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    fun start() {
        scope.launch {
            var previousPeers = emptySet<Int>()
            node.state.collect { nodeState ->
                val peers = nodeState.originatorMessages.keys
                (previousPeers - peers).forEach {
                    DeviceStatusManager.handleNetworkDisconnect(it.addressToDotNotation())
                }
                // Every emission, not only new peers: one that failed its check gets another.
                peers.forEach {
                    DeviceStatusManager.updateDeviceStatus(it.addressToDotNotation(), isOnline = true)
                }
                previousPeers = peers
            }
        }
    }
}
