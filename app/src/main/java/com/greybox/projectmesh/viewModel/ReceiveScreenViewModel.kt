package com.greybox.projectmesh.viewModel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.GlobalApp
import com.greybox.projectmesh.R
import com.greybox.projectmesh.arch.StateViewModel
import com.greybox.projectmesh.arch.UserMessage
import com.greybox.projectmesh.data.FileSaveResult
import com.greybox.projectmesh.data.ReceivedFileSaver
import com.greybox.projectmesh.data.SettingsRepository
import com.greybox.projectmesh.server.AppServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.kodein.di.DI
import org.kodein.di.instance
import java.io.File

@Immutable
data class ReceiveUiState(
    val incomingTransfers: List<AppServer.IncomingTransferInfo> = emptyList(),
    val userMessage: UserMessage? = null,
)

class ReceiveScreenViewModel(di: DI, savedStateHandle: SavedStateHandle) :
    StateViewModel<ReceiveUiState>(ReceiveUiState()) {
    private val appServer: AppServer by di.instance()
    private val settings: SettingsRepository by di.instance()
    private val fileSaver: ReceivedFileSaver by di.instance()
    private val receiveDir: File by di.instance(tag = GlobalApp.TAG_RECEIVE_DIR)

    init {
        setState { withTransfers(appServer.incomingTransfers.value) }
        viewModelScope.launch {
            appServer.incomingTransfers.collect { transfers ->
                setState { withTransfers(transfers) }
            }
        }
    }

    private fun ReceiveUiState.withTransfers(transfers: List<AppServer.IncomingTransferInfo>) =
        copy(incomingTransfers = transfers.toList())

    internal suspend fun autoAcceptWhileVisible() {
        combine(settings.autoFinish, appServer.incomingTransfers) { enabled, transfers ->
            if (enabled) {
                transfers.filter { it.status == AppServer.Status.PENDING }
            } else {
                emptyList()
            }
        }.collect { pendingTransfers ->
            pendingTransfers.forEach { transfer -> onAccept(transfer) }
        }
    }

    /*
    If user accept the file, then the file will be downloaded to specific directory
    1. Make sure the destination directory exist, if not, then create one.
    2. Process the file transfer by using "acceptIncomingTransfer" function from the Server side
     */
    fun onAccept(transfer: AppServer.IncomingTransferInfo){
        viewModelScope.launch {
            withContext(Dispatchers.IO){
                if (!receiveDir.exists()){
                    receiveDir.mkdirs()
                }
                val file = File(receiveDir, transfer.name)
                appServer.acceptIncomingTransfer(transfer, file)
            }
        }
    }

    /*
    If user decline the file, then call "onDeclineIncomingTransfer" function from the Server side
     */
    fun onDecline(transfer: AppServer.IncomingTransferInfo){
        viewModelScope.launch{
            appServer.onDeclineIncomingTransfer(transfer)
        }
    }

    /*
    If user delete the file, then call "onDeleteIncomingTransfer" function from the Server side
     */
    fun onDelete(transfer: AppServer.IncomingTransferInfo){
        viewModelScope.launch {
            appServer.onDeleteIncomingTransfer(transfer)
        }
    }

    fun onDownload(transfer: AppServer.IncomingTransferInfo) {
        viewModelScope.launch {
            val result = fileSaver.save(transfer, settings.saveToFolder.value)
            val message = when (result) {
                FileSaveResult.SUCCESS -> R.string.receive_file_saved
                FileSaveResult.FILE_UNAVAILABLE -> R.string.error_file_unavailable
                FileSaveResult.FOLDER_CREATE_FAILED -> R.string.error_folder_create_failed
                FileSaveResult.SELECTED_FOLDER_FAILED -> R.string.error_save_folder_failed
                FileSaveResult.SAVE_FAILED -> R.string.error_file_save_failed
            }
            setState { copy(userMessage = UserMessage(message)) }
        }
    }

    fun onUserMessageShown() {
        setState { copy(userMessage = null) }
    }
}
