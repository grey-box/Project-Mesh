package com.greybox.projectmesh.messaging.ui.viewmodels

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.arch.StateViewModel
import com.greybox.projectmesh.messaging.data.entities.Conversation
import com.greybox.projectmesh.messaging.repository.ConversationRepository
import com.greybox.projectmesh.testing.TestDeviceService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import timber.log.Timber
import java.net.InetAddress

@Immutable
sealed interface ConversationChatUiState {
    data object Loading : ConversationChatUiState

    data object NotFound : ConversationChatUiState

    data object LoadFailed : ConversationChatUiState

    data class Loaded(
        val conversation: Conversation,
        val virtualAddress: InetAddress,
    ) : ConversationChatUiState
}

class ConversationChatViewModel(
    di: DI,
    savedStateHandle: SavedStateHandle,
    conversationId: String,
) : StateViewModel<ConversationChatUiState>(ConversationChatUiState.Loading),
    DIAware {
    override val di = di
    private val conversationRepository: ConversationRepository by instance()

    init {
        viewModelScope.launch {
            val next =
                try {
                    val conversation = conversationRepository.getConversationById(conversationId)
                    if (conversation == null) {
                        ConversationChatUiState.NotFound
                    } else {
                        ConversationChatUiState.Loaded(conversation, addressOf(conversation))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("ConversationChatVM").e(e, "Error loading conversation")
                    ConversationChatUiState.LoadFailed
                }
            setState { next }
        }
    }

    // Stored addresses come from hostAddress, so getByName parses without a DNS lookup.
    private fun addressOf(conversation: Conversation): InetAddress =
        when {
            !conversation.userAddress.isNullOrEmpty() -> InetAddress.getByName(conversation.userAddress)
            conversation.userName == TestDeviceService.TEST_DEVICE_NAME_OFFLINE ->
                InetAddress.getByName(TestDeviceService.TEST_DEVICE_IP_OFFLINE)
            else -> InetAddress.getByName("0.0.0.0")
        }
}
