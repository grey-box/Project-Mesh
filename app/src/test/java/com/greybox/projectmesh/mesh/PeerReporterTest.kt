package com.greybox.projectmesh.mesh

import com.greybox.projectmesh.DeviceStatusManager
import com.ustadmobile.meshrabiya.vnet.AndroidVirtualNode
import com.ustadmobile.meshrabiya.vnet.LocalNodeState
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PeerReporterTest {
    // 192.168.0.5 and 192.168.0.6 as big-endian Ints (Meshrabiya's address format)
    private val peerA = 0xC0A80005.toInt()
    private val peerB = 0xC0A80006.toInt()

    private val nodeState = MutableStateFlow(LocalNodeState())
    private val node: AndroidVirtualNode = mockk { every { state } returns nodeState }

    @Before
    fun setUp() {
        mockkObject(DeviceStatusManager)
        every { DeviceStatusManager.updateDeviceStatus(any(), any(), any()) } just runs
        every { DeviceStatusManager.handleNetworkDisconnect(any()) } just runs
    }

    @After
    fun tearDown() = unmockkAll()

    private fun hear(vararg peers: Int) {
        nodeState.value = LocalNodeState(originatorMessages = peers.associateWith { mockk(relaxed = true) })
    }

    private fun TestScope.startReporter() {
        PeerReporter(node, backgroundScope).start()
        runCurrent()
    }

    @Test
    fun `a peer that appears is reported online, unverified, with no screen open`() =
        runTest {
            startReporter()

            hear(peerA)
            runCurrent()

            verify(exactly = 1) { DeviceStatusManager.updateDeviceStatus("192.168.0.5", true, false) }
        }

    @Test
    fun `a peer still heard is reported again on the next update`() =
        runTest {
            startReporter()

            hear(peerA)
            runCurrent()
            hear(peerA, peerB)
            runCurrent()

            verify(exactly = 2) { DeviceStatusManager.updateDeviceStatus("192.168.0.5", true, false) }
        }

    @Test
    fun `a peer that disappears is reported as disconnected`() =
        runTest {
            hear(peerA, peerB)
            startReporter()

            hear(peerA)
            runCurrent()

            verify(exactly = 1) { DeviceStatusManager.handleNetworkDisconnect("192.168.0.6") }
            verify(exactly = 0) { DeviceStatusManager.handleNetworkDisconnect("192.168.0.5") }
        }
}
