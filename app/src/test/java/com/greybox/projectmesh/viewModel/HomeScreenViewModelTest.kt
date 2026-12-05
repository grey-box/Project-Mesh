package com.greybox.projectmesh.viewModel

import androidx.lifecycle.SavedStateHandle
import com.greybox.projectmesh.data.SettingsRepository
import com.greybox.projectmesh.testutil.FakeSettingsRepository
import com.greybox.projectmesh.testutil.MainDispatcherRule
import com.ustadmobile.meshrabiya.vnet.AndroidVirtualNode
import com.ustadmobile.meshrabiya.vnet.LocalNodeState
import com.ustadmobile.meshrabiya.vnet.VirtualNode
import com.ustadmobile.meshrabiya.vnet.wifi.ConnectBand
import com.ustadmobile.meshrabiya.vnet.wifi.HotspotStatus
import com.ustadmobile.meshrabiya.vnet.wifi.HotspotType
import com.ustadmobile.meshrabiya.vnet.wifi.state.MeshrabiyaWifiState
import com.ustadmobile.meshrabiya.vnet.wifi.state.WifiDirectState
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.singleton

/** Seed and mirror tests compare the whole [HomeUiState], so a field that moved when it should not have fails too. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // A node with the hotspot started, a connect link, an address and one peer.
    private val wifiState = MeshrabiyaWifiState(wifiDirectState = WifiDirectState(hotspotStatus = HotspotStatus.STARTED))
    private val busyNodeState =
        LocalNodeState(
            address = 0x0A000001,
            wifiState = wifiState,
            connectUri = "meshrabiya://connect",
            originatorMessages = mapOf(0x0A000002 to mockk<VirtualNode.LastOriginatorMessage>(relaxed = true)),
        )
    private val busyUiState =
        HomeUiState(
            wifiState = wifiState,
            connectUri = "meshrabiya://connect",
            localAddress = 0x0A000001,
            hotspotStatus = true,
            nodesOnMesh = setOf(0x0A000002),
        )

    private fun nodeWith(
        nodeState: MutableStateFlow<LocalNodeState> = MutableStateFlow(LocalNodeState()),
        supports5Ghz: Boolean = false,
    ): AndroidVirtualNode {
        val node = mockk<AndroidVirtualNode>(relaxUnitFun = true)
        every { node.state } returns nodeState
        every { node.meshrabiyaWifiManager.is5GhzSupported } returns supports5Ghz
        return node
    }

    private fun buildVm(
        fake: FakeSettingsRepository = FakeSettingsRepository(),
        node: AndroidVirtualNode = nodeWith(),
    ): HomeScreenViewModel {
        val di =
            DI {
                bind<SettingsRepository>() with singleton { fake }
                bind<AndroidVirtualNode>() with singleton { node }
            }
        return HomeScreenViewModel(di, SavedStateHandle())
    }

    @Test
    fun `settings are seeded and node fields keep their defaults before the dispatcher runs`() {
        val fake =
            FakeSettingsRepository(
                initialDeviceName = "Pixel-QA",
                initialConcurrencyKnown = true,
                initialConcurrencySupported = false,
            )

        val vm = buildVm(fake, nodeWith(MutableStateFlow(busyNodeState)))

        assertEquals(
            HomeUiState(deviceName = "Pixel-QA", concurrencyKnown = true, concurrencySupported = false),
            vm.state.value,
        )
    }

    @Test
    fun `a node that supports 5 GHz offers both bands and starts on 5 GHz`() {
        val vm = buildVm(node = nodeWith(supports5Ghz = true))

        assertEquals(listOf(ConnectBand.BAND_5GHZ, ConnectBand.BAND_2GHZ), vm.state.value.bandMenu)
        assertEquals(ConnectBand.BAND_5GHZ, vm.state.value.band)
    }

    @Test
    fun `state follows later node updates`() =
        runTest(mainDispatcherRule.dispatcher) {
            val nodeState = MutableStateFlow(LocalNodeState())
            val vm = buildVm(node = nodeWith(nodeState))
            advanceUntilIdle()

            nodeState.value = busyNodeState
            advanceUntilIdle()

            assertEquals(busyUiState, vm.state.value)
        }

    @Test
    fun `state follows writes made directly on the repository`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository()
            val vm = buildVm(fake)
            advanceUntilIdle()
            val before = vm.state.value

            fake.setDeviceName("Pixel-QA")
            fake.setConcurrency(known = true, supported = false)
            advanceUntilIdle()

            assertEquals(
                before.copy(deviceName = "Pixel-QA", concurrencyKnown = true, concurrencySupported = false),
                vm.state.value,
            )
        }

    @Test
    fun `setBand selects the band`() {
        val vm = buildVm()

        vm.setBand(ConnectBand.BAND_5GHZ)

        assertEquals(ConnectBand.BAND_5GHZ, vm.state.value.band)
    }

    @Test
    fun `setHotspotType selects the hotspot type to create`() {
        val vm = buildVm()

        vm.setHotspotType(HotspotType.LOCALONLY_HOTSPOT)

        assertEquals(HotspotType.LOCALONLY_HOTSPOT, vm.state.value.hotspotTypeToCreate)
    }

    @Test
    fun `onConcurrencyDetected records the result as known and shows no dialog`() {
        val fake = FakeSettingsRepository()
        val vm = buildVm(fake)

        vm.onConcurrencyDetected(supported = false)
        assertTrue(fake.concurrencyKnown.value)
        assertFalse(fake.concurrencySupported.value)

        vm.onConcurrencyDetected(supported = true)
        assertTrue(fake.concurrencySupported.value)
        assertFalse(vm.state.value.showNoConcurrencyWarning)
        assertFalse(vm.state.value.showConcurrencyWarning)
    }

    @Test
    fun `disconnectStation disconnects the wifi station on the node`() =
        runTest(mainDispatcherRule.dispatcher) {
            val node = nodeWith()
            val vm = buildVm(node = node)

            vm.disconnectStation()
            advanceUntilIdle()

            coVerify(exactly = 1) { node.disconnectWifiStation() }
        }
}
