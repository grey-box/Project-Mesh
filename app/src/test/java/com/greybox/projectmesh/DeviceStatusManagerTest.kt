package com.greybox.projectmesh

import com.greybox.projectmesh.testing.TestDeviceService
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceStatusManagerTest {
    // A process restart with messages already in the database skips
    // GlobalApp.insertTestConversations, the only startup writer of these
    // statuses, so the manager's starting state is what the chat screen reads.
    @Test
    fun `test devices report their fixed status before anything writes it`() {
        val statuses = DeviceStatusManager.deviceStatusMap.value

        assertEquals(true, statuses[TestDeviceService.TEST_DEVICE_IP])
        assertEquals(false, statuses[TestDeviceService.TEST_DEVICE_IP_OFFLINE])
    }
}
