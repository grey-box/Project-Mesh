package com.greybox.projectmesh.messaging.ui.viewmodels

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.DeviceStatusManager
import com.greybox.projectmesh.arch.StateViewModel
import com.greybox.projectmesh.data.SettingsRepository
import com.greybox.projectmesh.messaging.data.entities.Conversation
import com.greybox.projectmesh.messaging.repository.ConversationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import timber.log.Timber

/** An empty list is [Loaded]: the load finished and found nothing. */
@Immutable
sealed interface ConversationsHomeUiState {
    data object Loading : ConversationsHomeUiState

    data object LoadFailed : ConversationsHomeUiState

    data class Loaded(
        val conversations: List<Conversation>,
    ) : ConversationsHomeUiState
}

class ConversationsHomeScreenViewModel(
    di: DI,
    savedStateHandle: SavedStateHandle,
) : StateViewModel<ConversationsHomeUiState>(ConversationsHomeUiState.Loading),
    DIAware {
    override val di = di
    private val conversationRepository: ConversationRepository by instance()
    private val settings: SettingsRepository by instance()

    private var loadJob: Job? = null

    init {
        loadConversations()

        DeviceStatusManager.deviceStatusMap
            .onEach { statuses -> syncConversationStatuses(statuses) }
            .launchIn(viewModelScope)
    }

    // The Room flow emits again after every write to the table, so one collector
    // keeps the list current. A second one is only ever needed after a failure.
    private fun loadConversations() {
        loadJob?.cancel()
        setState { ConversationsHomeUiState.Loading }

        val localUuid = settings.localUuid ?: "local-user"
        loadJob =
            conversationRepository
                .getAllConversations()
                .onEach { conversations ->
                    val withoutSelf = conversations.filter { it.userUuid != localUuid }
                    setState { ConversationsHomeUiState.Loaded(withoutSelf) }
                }.catch { e ->
                    Timber.tag("ConversationsViewModel").e(e, "Error loading conversations")
                    setState { ConversationsHomeUiState.LoadFailed }
                }.launchIn(viewModelScope)
    }

    private fun syncConversationStatuses(deviceStatusMap: Map<String, Boolean>) {
        val conversations =
            (currentState as? ConversationsHomeUiState.Loaded)?.conversations ?: return

        viewModelScope.launch(Dispatchers.IO) {
            conversations.forEach { conversation ->
                val address = conversation.userAddress ?: return@forEach
                val isOnline = deviceStatusMap[address] ?: false
                if (conversation.isOnline != isOnline) {
                    conversationRepository.updateUserStatus(
                        userUuid = conversation.userUuid,
                        isOnline = isOnline,
                        userAddress = if (isOnline) address else null,
                    )
                }
            }
        }
    }

    fun onRetry() = loadConversations()

    fun markConversationAsRead(conversationId: String) {
        viewModelScope.launch {
            try {
                conversationRepository.markAsRead(conversationId)
            } catch (e: Exception) {
                Timber.tag("ConversationsViewModel").e(e, "Error marking conversation as read")
            }
        }
    }
}
