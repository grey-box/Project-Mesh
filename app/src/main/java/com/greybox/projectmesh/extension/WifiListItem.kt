package com.greybox.projectmesh.extension

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.ustadmobile.meshrabiya.ext.addressToDotNotation
import com.ustadmobile.meshrabiya.vnet.VirtualNode
import com.greybox.projectmesh.ui.theme.MeshTheme
import androidx.compose.ui.res.stringResource
import com.greybox.projectmesh.R
import com.greybox.projectmesh.components.MeshAvatar
import com.greybox.projectmesh.components.MeshAvatarSize
@Composable
// Display a single connected wifi station
fun WifiListItem(
    wifiAddress: Int,
    wifiEntry: VirtualNode.LastOriginatorMessage,
    name: String?,
    onClick: ((nodeAddress: String) -> Unit)? = null,
){
    val wifiAddressDotNotation = wifiAddress.addressToDotNotation()
    ListItem(
        modifier = Modifier.fillMaxWidth().let{
            if(onClick != null){
                it.clickable(onClick = {
                    onClick(wifiAddressDotNotation)
                })
            }
            else{
                it
            }
        },
        leadingContent = {
            // The same initial avatar as the chat screens. The name beside it carries the
            // identity, and MeshAvatar clears its own semantics.
            MeshAvatar(name = name.orEmpty(), size = MeshAvatarSize.Sm)
        },
        headlineContent = {
            Text(text = name ?: stringResource(R.string.unknown_device), fontWeight = FontWeight.Bold)
        },
        supportingContent = {
            Text(text = wifiAddressDotNotation)
        },
        trailingContent = {
            // Text only. A four-bar signal glyph used to sit here and never changed, so it
            // showed full signal for every device; the ping and hop numbers are the real data.
            Column(
                verticalArrangement = Arrangement.spacedBy(MeshTheme.spacing.xs),
                // ListItem measures trailing content first and gives the headline what
                // is left. At 200% text this column took most of the row, so the
                // device name and IP were squeezed into a narrow strip and split
                // mid-word ("Devic / e", "192.16 / 8.0.99"). Capping it at 40% of the
                // screen leaves room for the name; at normal size it is narrower than
                // the cap, so nothing changes. SC 1.4.4.
                modifier =
                    Modifier.widthIn(
                        max = LocalConfiguration.current.screenWidthDp.dp * 0.4f,
                    ),
            ) {
                Text(text = stringResource(R.string.mesh_status))
                Text(
                    stringResource(
                        R.string.mesh_ping_hops,
                        wifiEntry.originatorMessage.pingTimeSum.toString(),
                        wifiEntry.hopCount.toString(),
                    ),
                )
            }
        }
    )
    HorizontalDivider()
}
