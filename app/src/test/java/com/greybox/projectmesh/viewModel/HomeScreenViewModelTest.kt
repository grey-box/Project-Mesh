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
import com.ustadmobile.meshrabiya.vnet.wifi.LocalHotspotResponse
import com.ustadmobile.meshrabiya.vnet.wifi.WifiConnectConfig
import com.ustadmobile.meshrabiya.vnet.wifi.state.MeshrabiyaWifiState
import com.ustadmobile.meshrabiya.vnet.wifi.state.WifiDirectState
import com.ustadmobile.meshrabiya.vnet.wifi.state.WifiStationState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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

    private val stationUp =
        LocalNodeState(
            wifiState = MeshrabiyaWifiState(wifiStationState = WifiStationState(status = WifiStationState.Status.AVAILABLE)),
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

    /** Enables the hotspot on a node in state [before]; the node moves to [after] as it answers. */
    private fun TestScope.vmAfterHotspotEnabled(
        fake: FakeSettingsRepository,
        before: LocalNodeState,
        after: LocalNodeState,
    ): HomeScreenViewModel {
        val nodeState = MutableStateFlow(before)
        val node = nodeWith(nodeState)
        coEvery { node.setWifiHotspotEnabled(any(), any(), any()) } coAnswers {
            nodeState.value = after
            mockk<LocalHotspotResponse>()
        }
        val vm = buildVm(fake, node)
        advanceUntilIdle()
        vm.setIncomingConnectionsEnabled(true)
        advanceUntilIdle()
        return vm
    }

    /** Connects as a station from a node in state [before]; the node moves to [after] as it connects. */
    private fun TestScope.vmAfterConnectWifi(
        fake: FakeSettingsRepository,
        before: LocalNodeState,
        after: LocalNodeState,
    ): HomeScreenViewModel {
        val nodeState = MutableStateFlow(before)
        val node = nodeWith(nodeState)
        coEvery { node.connectAsStation(any()) } coAnswers { nodeState.value = after }
        val vm = buildVm(fake, node)
        advanceUntilIdle()
        vm.connectWifi(mockk<WifiConnectConfig>())
        advanceUntilIdle()
        return vm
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

    // Build.VERSION.SDK_INT is 0 on the JVM, so the tests below run the
    // pre-Android-11 branch that infers STA/AP concurrency from what happened.

    @Test
    fun `an answer in time means the node is asked once, with the selected band and hotspot type`() =
        runTest(mainDispatcherRule.dispatcher) {
            val node = nodeWith()
            coEvery { node.setWifiHotspotEnabled(any(), any(), any()) } returns mockk<LocalHotspotResponse>()
            val vm = buildVm(node = node)
            vm.setBand(ConnectBand.BAND_5GHZ)
            vm.setHotspotType(HotspotType.LOCALONLY_HOTSPOT)

            vm.setIncomingConnectionsEnabled(true)
            advanceUntilIdle()

            coVerify(exactly = 1) { node.setWifiHotspotEnabled(true, ConnectBand.BAND_5GHZ, HotspotType.LOCALONLY_HOTSPOT) }
            coVerify(exactly = 1) { node.setWifiHotspotEnabled(any(), any(), any()) }
        }

    @Test
    fun `no answer within 1500 ms means exactly one retry`() =
        runTest(mainDispatcherRule.dispatcher) {
            val node = nodeWith()
            coEvery { node.setWifiHotspotEnabled(any(), any(), any()) }
                .coAnswers { awaitCancellation() }
                .andThen(mockk<LocalHotspotResponse>())
            val vm = buildVm(node = node)

            vm.setIncomingConnectionsEnabled(true)
            advanceTimeBy(1_499)
            coVerify(exactly = 1) { node.setWifiHotspotEnabled(any(), any(), any()) }
            advanceTimeBy(2)

            coVerify(exactly = 2) { node.setWifiHotspotEnabled(any(), any(), any()) }
        }

    @Test
    fun `enabling the hotspot records no concurrency when the station drops`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository()

            val vm = vmAfterHotspotEnabled(fake, before = stationUp, after = LocalNodeState())

            assertTrue(fake.concurrencyKnown.value)
            assertFalse(fake.concurrencySupported.value)
            assertTrue(vm.state.value.showNoConcurrencyWarning)
        }

    @Test
    fun `enabling the hotspot records concurrency when the station stays connected`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository(initialConcurrencySupported = false)

            val vm = vmAfterHotspotEnabled(fake, before = stationUp, after = stationUp)

            assertTrue(fake.concurrencyKnown.value)
            assertTrue(fake.concurrencySupported.value)
            assertTrue(vm.state.value.showConcurrencyWarning)
        }

    @Test
    fun `enabling the hotspot infers nothing when concurrency is already known`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository(initialConcurrencyKnown = true, initialConcurrencySupported = true)

            val vm = vmAfterHotspotEnabled(fake, before = stationUp, after = LocalNodeState())

            assertTrue(fake.concurrencySupported.value)
            assertFalse(vm.state.value.showNoConcurrencyWarning)
        }

    @Test
    fun `enabling the hotspot infers nothing when the station was not connected`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository()

            val vm = vmAfterHotspotEnabled(fake, before = LocalNodeState(), after = LocalNodeState())

            assertFalse(fake.concurrencyKnown.value)
            assertFalse(vm.state.value.showNoConcurrencyWarning)
            assertFalse(vm.state.value.showConcurrencyWarning)
        }

    @Test
    fun `connecting to wifi records no concurrency when the hotspot stops`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository()

            val vm = vmAfterConnectWifi(fake, before = busyNodeState, after = LocalNodeState())

            assertTrue(fake.concurrencyKnown.value)
            assertFalse(fake.concurrencySupported.value)
            assertTrue(vm.state.value.showNoConcurrencyWarning)
        }

    @Test
    fun `connecting to wifi records concurrency when the hotspot stays up`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository(initialConcurrencySupported = false)

            val vm = vmAfterConnectWifi(fake, before = busyNodeState, after = busyNodeState)

            assertTrue(fake.concurrencyKnown.value)
            assertTrue(fake.concurrencySupported.value)
            assertTrue(vm.state.value.showConcurrencyWarning)
        }

    @Test
    fun `connecting to wifi infers nothing when concurrency is already known`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository(initialConcurrencyKnown = true, initialConcurrencySupported = true)

            val vm = vmAfterConnectWifi(fake, before = busyNodeState, after = LocalNodeState())

            assertTrue(fake.concurrencySupported.value)
            assertFalse(vm.state.value.showNoConcurrencyWarning)
        }

    @Test
    fun `connecting to wifi infers nothing when the hotspot was not up`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository()

            val vm = vmAfterConnectWifi(fake, before = LocalNodeState(), after = LocalNodeState())

            assertFalse(fake.concurrencyKnown.value)
            assertFalse(vm.state.value.showNoConcurrencyWarning)
            assertFalse(vm.state.value.showConcurrencyWarning)
        }

    @Test
    fun `a node failure while enabling the hotspot is swallowed and changes nothing`() =
        runTest(mainDispatcherRule.dispatcher) {
            val node = nodeWith()
            coEvery { node.setWifiHotspotEnabled(any(), any(), any()) } throws IllegalStateException("boom")
            val vm = buildVm(node = node)
            advanceUntilIdle()
            val before = vm.state.value

            vm.setIncomingConnectionsEnabled(true)
            advanceUntilIdle()

            assertEquals(before, vm.state.value)
        }

    @Test
    fun `a node failure while connecting to wifi is swallowed and changes nothing`() =
        runTest(mainDispatcherRule.dispatcher) {
            val node = nodeWith()
            coEvery { node.connectAsStation(any()) } throws IllegalStateException("boom")
            val vm = buildVm(node = node)
            advanceUntilIdle()
            val before = vm.state.value

            vm.connectWifi(mockk<WifiConnectConfig>())
            advanceUntilIdle()

            assertEquals(before, vm.state.value)
        }

    @Test
    fun `dismissNoConcurrencyWarning hides the warning`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = vmAfterHotspotEnabled(FakeSettingsRepository(), before = stationUp, after = LocalNodeState())
            assertTrue(vm.state.value.showNoConcurrencyWarning)

            vm.dismissNoConcurrencyWarning()

            assertFalse(vm.state.value.showNoConcurrencyWarning)
        }

    @Test
    fun `dismissConcurrencyWarning hides the warning`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = vmAfterHotspotEnabled(FakeSettingsRepository(), before = stationUp, after = stationUp)
            assertTrue(vm.state.value.showConcurrencyWarning)

            vm.dismissConcurrencyWarning()

            assertFalse(vm.state.value.showConcurrencyWarning)
        }
}
