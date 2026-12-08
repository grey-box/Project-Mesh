package com.greybox.projectmesh.mesh

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.ustadmobile.meshrabiya.vnet.AndroidVirtualNode
import com.ustadmobile.meshrabiya.vnet.wifi.ConnectBand
import com.ustadmobile.meshrabiya.vnet.wifi.HotspotType
import com.ustadmobile.meshrabiya.vnet.wifi.state.MeshrabiyaWifiState
import com.ustadmobile.meshrabiya.vnet.wifi.state.WifiStationState.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

fun MeshrabiyaWifiState.isLinkActive(): Boolean =
    hotspotIsStarted || wifiStationState.status == Status.CONNECTING || wifiStationState.status == Status.AVAILABLE

/**
 * Starts [MeshService] whenever a link becomes active. The service stops itself when the last
 * link ends, so a start can never be followed by a stop before the service is in the foreground.
 */
class MeshServiceController(
    private val appContext: Context,
    private val node: AndroidVirtualNode,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun start() {
        scope.launch {
            node.state
                .map { it.wifiState.isLinkActive() }
                .distinctUntilChanged()
                .filter { it }
                .collect { startService() }
        }
    }

    /** Turns the hotspot off and leaves the joined network. Outlives the service that asks for it. */
    fun disconnectAll() {
        scope.launch {
            // The band and type are only read when enabling.
            node.setWifiHotspotEnabled(enabled = false, preferredBand = ConnectBand.BAND_UNKNOWN, hotspotType = HotspotType.AUTO)
            node.disconnectWifiStation()
        }
    }

    private fun startService() {
        val intent = Intent(appContext, MeshService::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            ContextCompat.startForegroundService(appContext, intent)
            return
        }
        try {
            ContextCompat.startForegroundService(appContext, intent)
        } catch (e: ForegroundServiceStartNotAllowedException) {
            // Android 12+ refuses the start when a link comes up while the app is in the background.
            Timber.w(e, "Link is active but the mesh service could not start from the background")
        }
    }
}
