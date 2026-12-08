package com.greybox.projectmesh.messaging.ui.viewmodels

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.DeviceStatusManager
import com.greybox.projectmesh.GlobalApp
import com.greybox.projectmesh.arch.StateViewModel
import com.greybox.projectmesh.data.SettingsRepository
import com.greybox.projectmesh.db.MeshDatabase
import com.greybox.projectmesh.messaging.data.entities.Message
import com.greybox.projectmesh.messaging.repository.ConversationRepository
import com.greybox.projectmesh.messaging.utils.ConversationUtils
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testing.TestDeviceService
import com.greybox.projectmesh.user.UserEntity
import com.greybox.projectmesh.user.UserRepository
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import timber.log.Timber
import java.io.File
import java.net.InetAddress

@Immutable
data class ChatUiState(
    // From the user table by address. Null until that read finishes, or when no user has it.
    val peerName: String? = null,
    val isPeerOnline: Boolean = false,
    val messages: List<Message> = emptyList(),
    // Send times (Message.dateReceived) of my messages whose send failed while this
    // screen was open, so each one is marked in place. In memory only: leaving the chat
    // forgets them. Not cleared when the peer comes back: reconnecting does not deliver.
    val undelivered: Set<Long> = emptySet(),
    // Files this peer has offered or sent me, in any status.
    val incomingFiles: List<AppServer.IncomingTransferInfo> = emptyList(),
    // Files I sent this peer, keyed by the send time (Message.dateReceived) of the
    // message that announced each one.
    val sentFiles: Map<Long, AppServer.OutgoingTransferInfo> = emptyMap(),
)

class ChatScreenViewModel(
    di: DI,
    savedStateHandle: SavedStateHandle,
    private val virtualAddress: InetAddress,
    conversationId: String?,
) : StateViewModel<ChatUiState>(ChatUiState()),
    DIAware {
    override val di = di
    private val settings: SettingsRepository by instance()
    private val userRepository: UserRepository by instance()
    private val conversationRepository: ConversationRepository by instance()
    private val db: MeshDatabase by instance()
    private val appServer: AppServer by instance()
    private val receiveDir: File by instance(tag = GlobalApp.TAG_RECEIVE_DIR)

    private val ipAddress: String = virtualAddress.hostAddress
    private val localUuid = settings.localUuid ?: "local-user"

    private class Peer(
        val user: UserEntity?,
        val uuid: String,
        val chatId: String,
    )

    // Sends await this too, so a message typed before the lookup finishes still
    // lands in the right chat.
    private val peer: Deferred<Peer> =
        viewModelScope.async {
            val user = userRepository.getUserByIp(ipAddress)
            val uuid =
                when {
                    TestDeviceService.isOnlineTestDevice(virtualAddress) -> "test-device-uuid"
                    ipAddress == TestDeviceService.TEST_DEVICE_IP_OFFLINE ||
                        user?.name == TestDeviceService.TEST_DEVICE_NAME_OFFLINE -> "offline-test-device-uuid"
                    else -> user?.uuid ?: "unknown-$ipAddress"
                }
            Peer(user, uuid, conversationId ?: ConversationUtils.createConversationId(localUuid, uuid))
        }

    init {
        setState {
            copy(
                incomingFiles = appServer.incomingTransfers.value.fromPeer(),
                sentFiles = appServer.outgoingTransfers.value.toPeer(),
            )
        }
        appServer.incomingTransfers
            .onEach { transfers -> setState { copy(incomingFiles = transfers.fromPeer()) } }
            .launchIn(viewModelScope)
        appServer.outgoingTransfers
            .onEach { transfers -> setState { copy(sentFiles = transfers.toPeer()) } }
            .launchIn(viewModelScope)

        if (ipAddress != "0.0.0.0" && ipAddress != TestDeviceService.TEST_DEVICE_IP_OFFLINE) {
            val statuses = DeviceStatusManager.deviceStatusMap
            setState { copy(isPeerOnline = statuses.value.isPeerOnline()) }
            statuses
                .onEach { map -> setState { copy(isPeerOnline = map.isPeerOnline()) } }
                .launchIn(viewModelScope)
        }

        viewModelScope.launch {
            val peer = this@ChatScreenViewModel.peer.await()
            setState { copy(peerName = peer.user?.name) }
            messagesFor(peer).collect { messages -> setState { copy(messages = messages) } }
        }
    }

    private fun Map<String, Boolean>.isPeerOnline() = this[ipAddress] ?: false

    private fun List<AppServer.IncomingTransferInfo>.fromPeer() = filter { it.fromHost == virtualAddress }

    private fun List<AppServer.OutgoingTransferInfo>.toPeer() = filter { it.toHost == virtualAddress }.associateBy { it.requestSentTime }

    // The echo device stores its replies under its name, not under the chat id.
    private fun messagesFor(peer: Peer): Flow<List<Message>> {
        val testDeviceName =
            when (peer.uuid) {
                "test-device-uuid" -> TestDeviceService.TEST_DEVICE_NAME
                "offline-test-device-uuid" -> TestDeviceService.TEST_DEVICE_NAME_OFFLINE
                else -> null
            }
        val dao = db.messageDao()
        return if (testDeviceName != null) {
            dao.getChatMessagesFlowMultipleNames(listOf(peer.chatId, testDeviceName))
        } else {
            dao.getChatMessagesFlow(peer.chatId)
        }
    }

    fun sendChatMessage(message: String) = send(message, System.currentTimeMillis())

    private fun send(
        message: String,
        sendTime: Long,
    ) {
        val isOnline = DeviceStatusManager.isDeviceOnline(ipAddress)

        viewModelScope.launch {
            val peer = this@ChatScreenViewModel.peer.await()
            val messageEntity = Message(0, sendTime, message, "Me", peer.chatId, null)
            db.messageDao().addMessage(messageEntity)

            if (peer.user != null) {
                try {
                    val remoteUser = UserEntity(uuid = peer.uuid, name = peer.user.name, address = peer.user.address)
                    val conversation = conversationRepository.getOrCreateConversation(localUuid, remoteUser)
                    conversationRepository.updateWithMessage(conversation.id, messageEntity)
                } catch (e: Exception) {
                    Timber.tag(TAG).w("Conversation update failed: %s", e.javaClass.simpleName)
                }
            }

            if (!isOnline) {
                setState { copy(undelivered = undelivered + sendTime) }
                return@launch
            }
            try {
                val delivered =
                    withContext(Dispatchers.IO) {
                        withTimeoutOrNull(5_000) {
                            appServer.sendChatMessageWithStatus(virtualAddress, sendTime, message, null)
                        } ?: false
                    }
                if (!delivered) {
                    setState { copy(undelivered = undelivered + sendTime) }
                    DeviceStatusManager.verifyDeviceStatus(ipAddress)
                }
            } catch (e: Exception) {
                // Class name only: socket exceptions carry the peer's address.
                Timber.tag(TAG).w("Send failed: %s", e.javaClass.simpleName)
                setState { copy(undelivered = undelivered + sendTime) }
            }
        }
    }

    // The announcement is worded by the screen, which has the string resources.
    fun onFilesPicked(
        uris: List<Uri>,
        announcement: (fileName: String) -> String,
    ) {
        val pickTime = System.currentTimeMillis()
        uris.forEachIndexed { index, uri ->
            // A millisecond apart: the send time is what ties each file to its message.
            val sendTime = pickTime + index
            val transfer = appServer.addOutgoingTransfer(uri, virtualAddress, sendTime)
            send(announcement(transfer.name), sendTime)
        }
    }

    fun onAcceptFile(transfer: AppServer.IncomingTransferInfo) {
        viewModelScope.launch(Dispatchers.IO) {
            receiveDir.mkdirs()
            appServer.acceptIncomingTransfer(transfer, File(receiveDir, transfer.name))
        }
    }

    fun onDeclineFile(transfer: AppServer.IncomingTransferInfo) {
        viewModelScope.launch { appServer.onDeclineIncomingTransfer(transfer) }
    }

    private companion object {
        const val TAG = "ChatScreenViewModel"
    }
}
