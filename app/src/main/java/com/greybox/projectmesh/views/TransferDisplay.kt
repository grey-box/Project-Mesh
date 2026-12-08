package com.greybox.projectmesh.views

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.greybox.projectmesh.R
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.ui.theme.MeshTheme

/** The transfer state in the user's language, not the enum's name. */
@Composable
fun transferStatusLabel(status: AppServer.Status): String =
    stringResource(
        when (status) {
            AppServer.Status.PENDING -> R.string.transfer_status_pending
            AppServer.Status.IN_PROGRESS -> R.string.transfer_status_in_progress
            AppServer.Status.COMPLETED -> R.string.transfer_status_completed
            AppServer.Status.FAILED -> R.string.transfer_status_failed
            AppServer.Status.DECLINED -> R.string.transfer_status_declined
        },
    )

/** A bar while bytes are moving. The byte counts beside it stay as the exact figure. */
@Composable
fun TransferProgress(
    status: AppServer.Status,
    transferred: Int,
    size: Int,
) {
    if (status == AppServer.Status.IN_PROGRESS && size > 0) {
        LinearProgressIndicator(
            progress = { transferred.toFloat() / size },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = MeshTheme.spacing.xs),
        )
    }
}

fun autoConvertByte(byteSize: Int): String {
    val kb = Math.round(byteSize / 1024.0 * 100) / 100.0
    val mb = Math.round((byteSize / (1024.0 * 1024.0) * 100) / 100.0)
    if (byteSize == 0) {
        return "0B"
    } else if (mb < 1) {
        return "${kb}KB"
    }
    return "${mb}MB"
}

fun autoConvertMS(ms: Int): String {
    val second = Math.round(ms / 1000.0 * 100) / 100.0
    val minute = Math.round((second / 60.0) * 100) / 100.0
    return if (second >= 1 && minute < 1) {
        "${second}s"
    } else if (minute >= 1) {
        "${minute}m"
    } else {
        "${ms}ms"
    }
}
