package com.greybox.projectmesh.messaging.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import com.greybox.projectmesh.messaging.data.entities.Conversation
import com.greybox.projectmesh.messaging.repository.ConversationRepository
import com.greybox.projectmesh.testing.TestDeviceService
import com.greybox.projectmesh.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.singleton
import java.net.InetAddress

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationChatViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = mockk<ConversationRepository>()

    private fun buildVm(): ConversationChatViewModel {
        val di = DI { bind<ConversationRepository>() with singleton { repository } }
        return ConversationChatViewModel(di, SavedStateHandle(), "c1")
    }

    private fun conversation(
        address: String?,
        name: String = "Peer",
    ) = Conversation(
        id = "c1",
        userUuid = "peer",
        userName = name,
        userAddress = address,
        lastMessage = null,
        lastMessageTime = 0,
    )

    private fun TestScope.loadedState(conversation: Conversation): ConversationChatUiState {
        coEvery { repository.getConversationById("c1") } returns conversation
        val vm = buildVm()
        advanceUntilIdle()
        return vm.state.value
    }

    @Test
    fun `state is Loading until the conversation arrives`() =
        runTest(mainDispatcherRule.dispatcher) {
            val pending = CompletableDeferred<Conversation?>()
            coEvery { repository.getConversationById("c1") } coAnswers { pending.await() }
            val vm = buildVm()
            advanceUntilIdle()

            assertEquals(ConversationChatUiState.Loading, vm.state.value)

            val found = conversation("192.168.0.5")
            pending.complete(found)
            advanceUntilIdle()

            assertEquals(
                ConversationChatUiState.Loaded(found, InetAddress.getByName("192.168.0.5")),
                vm.state.value,
            )
        }

    @Test
    fun `the conversation is loaded once, by the id it was given`() =
        runTest(mainDispatcherRule.dispatcher) {
            loadedState(conversation("192.168.0.5"))

            coVerify(exactly = 1) { repository.getConversationById(any()) }
            coVerify(exactly = 1) { repository.getConversationById("c1") }
        }

    @Test
    fun `a missing address on the offline test device uses its fixed address`() =
        runTest(mainDispatcherRule.dispatcher) {
            val offlineTestDevice = conversation(null, name = TestDeviceService.TEST_DEVICE_NAME_OFFLINE)

            val state = loadedState(offlineTestDevice) as ConversationChatUiState.Loaded

            assertEquals(InetAddress.getByName(TestDeviceService.TEST_DEVICE_IP_OFFLINE), state.virtualAddress)
        }

    @Test
    fun `a missing address on any other peer uses the placeholder`() =
        runTest(mainDispatcherRule.dispatcher) {
            val state = loadedState(conversation(null)) as ConversationChatUiState.Loaded

            assertEquals(InetAddress.getByName("0.0.0.0"), state.virtualAddress)
        }

    @Test
    fun `an empty address is treated as missing`() =
        runTest(mainDispatcherRule.dispatcher) {
            val state = loadedState(conversation("")) as ConversationChatUiState.Loaded

            assertEquals(InetAddress.getByName("0.0.0.0"), state.virtualAddress)
        }

    @Test
    fun `an unknown id is NotFound`() =
        runTest(mainDispatcherRule.dispatcher) {
            coEvery { repository.getConversationById("c1") } returns null

            val vm = buildVm()
            advanceUntilIdle()

            assertEquals(ConversationChatUiState.NotFound, vm.state.value)
        }

    @Test
    fun `a failed read is LoadFailed`() =
        runTest(mainDispatcherRule.dispatcher) {
            coEvery { repository.getConversationById("c1") } throws IllegalStateException("db closed")

            val vm = buildVm()
            advanceUntilIdle()

            assertEquals(ConversationChatUiState.LoadFailed, vm.state.value)
        }
}
