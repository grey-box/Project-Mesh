package com.greybox.projectmesh.mesh

import com.ustadmobile.meshrabiya.vnet.wifi.HotspotStatus
import com.ustadmobile.meshrabiya.vnet.wifi.state.LocalOnlyHotspotState
import com.ustadmobile.meshrabiya.vnet.wifi.state.MeshrabiyaWifiState
import com.ustadmobile.meshrabiya.vnet.wifi.state.WifiDirectState
import com.ustadmobile.meshrabiya.vnet.wifi.state.WifiStationState
import com.ustadmobile.meshrabiya.vnet.wifi.state.WifiStationState.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkActiveTest {
    private fun station(status: Status) = MeshrabiyaWifiState(wifiStationState = WifiStationState(status = status))

    @Test
    fun `an idle node has no active link`() {
        assertFalse(MeshrabiyaWifiState().isLinkActive())
    }

    @Test
    fun `a station link is active only while connecting or available`() {
        val active = Status.entries.filter { station(it).isLinkActive() }

        assertEquals(listOf(Status.CONNECTING, Status.AVAILABLE), active)
    }

    @Test
    fun `a started Wi-Fi Direct group is an active link`() {
        val state = MeshrabiyaWifiState(wifiDirectState = WifiDirectState(hotspotStatus = HotspotStatus.STARTED))

        assertTrue(state.isLinkActive())
    }

    @Test
    fun `a started local-only hotspot is an active link`() {
        val state = MeshrabiyaWifiState(localOnlyHotspotState = LocalOnlyHotspotState(status = HotspotStatus.STARTED))

        assertTrue(state.isLinkActive())
    }

    @Test
    fun `a hotspot that is still starting is not an active link`() {
        val state = MeshrabiyaWifiState(localOnlyHotspotState = LocalOnlyHotspotState(status = HotspotStatus.STARTING))

        assertFalse(state.isLinkActive())
    }
}
