package com.greybox.projectmesh.messaging.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.DeviceStatusManager
import com.greybox.projectmesh.data.SettingsRepository
import com.greybox.projectmesh.messaging.data.entities.Conversation
import com.greybox.projectmesh.messaging.repository.ConversationRepository
import com.greybox.projectmesh.testutil.FakeSettingsRepository
import com.greybox.projectmesh.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.singleton

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationsHomeScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // Stands in for the Room flow: a new collector gets the latest list, and
    // subscriptionCount shows how many collectors are attached.
    private val conversationsFlow =
        MutableSharedFlow<List<Conversation>>(
            replay = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    private val statusMap = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val repository = mockk<ConversationRepository>()

    @Before
    fun setUp() {
        every { repository.getAllConversations() } returns conversationsFlow
        coEvery { repository.updateUserStatus(any(), any(), any()) } returns Unit
        coEvery { repository.markAsRead(any()) } returns Unit

        // The real object logs through android.util.Log when its status changes.
        mockkObject(DeviceStatusManager)
        every { DeviceStatusManager.deviceStatusMap } returns statusMap
    }

    @After
    fun tearDown() = unmockkAll()

    private fun buildVm(settings: SettingsRepository = FakeSettingsRepository(localUuid = "me")): ConversationsHomeScreenViewModel {
        val di =
            DI {
                bind<ConversationRepository>() with singleton { repository }
                bind<SettingsRepository>() with singleton { settings }
            }
        return ConversationsHomeScreenViewModel(di, SavedStateHandle())
    }

    private fun conversation(
        userUuid: String,
        address: String? = null,
        online: Boolean = false,
    ) = Conversation(
        id = "me-$userUuid",
        userUuid = userUuid,
        userName = "name-$userUuid",
        userAddress = address,
        lastMessage = null,
        lastMessageTime = 0,
        isOnline = online,
    )

    @Test
    fun `state is Loading until the conversations flow emits`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()
            assertEquals(ConversationsHomeUiState.Loading, vm.state.value)

            advanceUntilIdle()

            assertEquals(ConversationsHomeUiState.Loading, vm.state.value)
        }

    @Test
    fun `an emitted list is shown without the local user's own conversation`() =
        runTest(mainDispatcherRule.dispatcher) {
            val peer = conversation("peer-a")
            conversationsFlow.tryEmit(listOf(conversation("me"), peer))

            val vm = buildVm()
            advanceUntilIdle()

            assertEquals(ConversationsHomeUiState.Loaded(listOf(peer)), vm.state.value)
        }

    @Test
    fun `an empty list is Loaded, not Loading`() =
        runTest(mainDispatcherRule.dispatcher) {
            conversationsFlow.tryEmit(emptyList())

            val vm = buildVm()
            advanceUntilIdle()

            assertEquals(ConversationsHomeUiState.Loaded(emptyList()), vm.state.value)
        }

    @Test
    fun `a missing local uuid filters the local-user conversation`() =
        runTest(mainDispatcherRule.dispatcher) {
            val peer = conversation("peer-a")
            conversationsFlow.tryEmit(listOf(conversation("local-user"), peer))

            val vm = buildVm(FakeSettingsRepository(localUuid = null))
            advanceUntilIdle()

            assertEquals(ConversationsHomeUiState.Loaded(listOf(peer)), vm.state.value)
        }

    @Test
    fun `the list follows later emissions`() =
        runTest(mainDispatcherRule.dispatcher) {
            val first = conversation("peer-a")
            val second = conversation("peer-b")
            conversationsFlow.tryEmit(listOf(first))
            val vm = buildVm()
            advanceUntilIdle()

            conversationsFlow.tryEmit(listOf(second, first))
            advanceUntilIdle()

            assertEquals(ConversationsHomeUiState.Loaded(listOf(second, first)), vm.state.value)
        }

    @Test
    fun `a failing conversations flow shows LoadFailed`() =
        runTest(mainDispatcherRule.dispatcher) {
            every { repository.getAllConversations() } returns failingFlow()

            val vm = buildVm()
            advanceUntilIdle()

            assertEquals(ConversationsHomeUiState.LoadFailed, vm.state.value)
        }

    @Test
    fun `retry after a failure shows Loading and then the list`() =
        runTest(mainDispatcherRule.dispatcher) {
            val peer = conversation("peer-a")
            conversationsFlow.tryEmit(listOf(peer))
            every { repository.getAllConversations() } returnsMany listOf(failingFlow(), conversationsFlow)
            val vm = buildVm()
            advanceUntilIdle()
            assertEquals(ConversationsHomeUiState.LoadFailed, vm.state.value)

            vm.onRetry()
            assertEquals(ConversationsHomeUiState.Loading, vm.state.value)
            advanceUntilIdle()

            assertEquals(ConversationsHomeUiState.Loaded(listOf(peer)), vm.state.value)
        }

    // Reproduces the stacked collectors: the old refresh launched a new collector
    // on every call and never cancelled the previous one.
    @Test
    fun `retrying leaves one collector on the conversations flow`() =
        runTest(mainDispatcherRule.dispatcher) {
            conversationsFlow.tryEmit(listOf(conversation("peer-a")))
            val vm = buildVm()
            advanceUntilIdle()

            repeat(3) { vm.onRetry() }
            advanceUntilIdle()

            assertEquals(1, conversationsFlow.subscriptionCount.value)
        }

    @Test
    fun `a status change writes only the conversations whose status differs`() =
        runTest(mainDispatcherRule.dispatcher) {
            statusMap.value = mapOf("192.168.0.5" to true, "192.168.0.6" to true)
            conversationsFlow.tryEmit(
                listOf(
                    conversation("stays-online", address = "192.168.0.5", online = true),
                    conversation("no-address", address = null, online = false),
                    conversation("goes-offline", address = "192.168.0.6", online = true),
                    conversation("comes-online", address = "192.168.0.7", online = false),
                ),
            )
            buildVm()
            advanceUntilIdle()

            statusMap.value = mapOf("192.168.0.5" to true, "192.168.0.7" to true)
            advanceUntilIdle()

            // The writes run in list order on the real IO dispatcher, so once the
            // last one is seen the earlier conversations have been handled.
            coVerify(timeout = 5_000, exactly = 1) {
                repository.updateUserStatus("comes-online", true, "192.168.0.7")
            }
            coVerify(exactly = 1) { repository.updateUserStatus("goes-offline", false, any()) }
            coVerify(exactly = 0) { repository.updateUserStatus("stays-online", any(), any()) }
            coVerify(exactly = 0) { repository.updateUserStatus("no-address", any(), any()) }
        }

    // Reproduces the spinner flash: the old ViewModel restarted the load after
    // every status write, which put the screen back into its loading state.
    @Test
    fun `a status change does not restart the load`() =
        runTest(mainDispatcherRule.dispatcher) {
            val peer = conversation("peer-a", address = "192.168.0.5", online = false)
            conversationsFlow.tryEmit(listOf(peer))
            val vm = buildVm()
            advanceUntilIdle()
            val vmJob = vm.viewModelScope.coroutineContext.job
            val collectors = vmJob.children.toSet()

            statusMap.value = mapOf("192.168.0.5" to true)
            advanceUntilIdle()
            // The write runs on the real IO dispatcher. Wait for that job to end, so
            // anything it started on Main is queued before the last advance.
            vmJob.children
                .filterNot { it in collectors }
                .toList()
                .joinAll()
            advanceUntilIdle()

            coVerify(exactly = 1) { repository.updateUserStatus("peer-a", true, "192.168.0.5") }
            verify(exactly = 1) { repository.getAllConversations() }
            assertEquals(ConversationsHomeUiState.Loaded(listOf(peer)), vm.state.value)
        }

    @Test
    fun `markConversationAsRead clears the unread count through the repository`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()

            vm.markConversationAsRead("me-peer-a")
            advanceUntilIdle()

            coVerify(exactly = 1) { repository.markAsRead("me-peer-a") }
        }

    private fun failingFlow() = flow<List<Conversation>> { throw IllegalStateException("database closed") }
}
