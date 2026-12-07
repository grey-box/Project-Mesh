package com.greybox.projectmesh.messaging.ui.viewmodels

import android.content.SharedPreferences
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.DeviceStatusManager
import com.greybox.projectmesh.GlobalApp
import com.greybox.projectmesh.db.MeshDatabase
import com.greybox.projectmesh.messaging.data.dao.MessageDao
import com.greybox.projectmesh.messaging.data.entities.Conversation
import com.greybox.projectmesh.messaging.data.entities.Message
import com.greybox.projectmesh.messaging.repository.ConversationRepository
import com.greybox.projectmesh.messaging.ui.models.ChatScreenModel
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testing.TestDeviceService
import com.greybox.projectmesh.testutil.MainDispatcherRule
import com.greybox.projectmesh.user.UserEntity
import com.greybox.projectmesh.user.UserRepository
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.singleton
import java.net.InetAddress

/**
 * Characterization tests: they pin what ChatScreenViewModel does today, bugs
 * included, so the StateViewModel rewrite can be checked against them. Tests
 * whose names start "pins a bug" assert behaviour that is wrong on purpose.
 *
 * The ViewModel hops to Dispatchers.IO and back, which a queued test dispatcher
 * cannot drive from a real-time wait, so Main is unconfined here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private val peer = UserEntity(uuid = PEER_UUID, name = "Peer", address = PEER_IP)
    private val peerAddress = InetAddress.getByName(PEER_IP)

    private val statusMap = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val messagesFlow =
        MutableSharedFlow<List<Message>>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val dao = mockk<MessageDao>()
    private val db = mockk<MeshDatabase>()
    private val prefs = mockk<SharedPreferences>()
    private val appServer = mockk<AppServer>()
    private val userRepository = mockk<UserRepository>()
    private val conversationRepository = mockk<ConversationRepository>()

    @Before
    fun setUp() {
        every { prefs.getString("UUID", null) } returns LOCAL_UUID
        every { db.messageDao() } returns dao
        every { dao.getAll() } returns emptyList()
        every { dao.getChatMessagesSync(any()) } returns emptyList()
        every { dao.getChatMessagesFlow(any()) } returns messagesFlow
        every { dao.getChatMessagesFlowMultipleNames(any()) } returns messagesFlow
        coEvery { dao.addMessage(any()) } just Runs
        coEvery { appServer.sendChatMessageWithStatus(any(), any(), any(), any()) } returns true
        coEvery { conversationRepository.getOrCreateConversation(any(), any()) } answers {
            Conversation(
                id = "conv",
                userUuid = secondArg<UserEntity>().uuid,
                userName = "Peer",
                userAddress = null,
                lastMessage = null,
                lastMessageTime = 0,
            )
        }
        coEvery { conversationRepository.updateWithMessage(any(), any()) } just Runs

        mockkObject(GlobalApp.GlobalUserRepo)
        every { GlobalApp.GlobalUserRepo.userRepository } returns userRepository

        mockkObject(DeviceStatusManager)
        every { DeviceStatusManager.deviceStatusMap } returns statusMap
        every { DeviceStatusManager.isDeviceOnline(any()) } answers { statusMap.value[firstArg<String>()] ?: false }
        every { DeviceStatusManager.verifyDeviceStatus(any()) } just Runs
    }

    @After
    fun tearDown() = unmockkAll()

    private fun buildVm(
        address: String = PEER_IP,
        user: UserEntity? = peer,
        conversationId: String? = null,
    ): ChatScreenViewModel {
        coEvery { userRepository.getUserByIp(address) } returns user
        val args =
            buildMap<String, Any> {
                put("virtualAddress", InetAddress.getByName(address))
                conversationId?.let { put("conversationId", it) }
            }
        val di =
            DI {
                bind<SharedPreferences>(tag = "settings") with singleton { prefs }
                bind<MeshDatabase>() with singleton { db }
                bind<AppServer>() with singleton { appServer }
                bind<ConversationRepository>() with singleton { conversationRepository }
            }
        return ChatScreenViewModel(di, SavedStateHandle(args))
    }

    private fun message(
        content: String,
        chat: String = CHAT,
    ) = Message(id = 0, dateReceived = 1, content = content, sender = "Peer", chat = chat)

    private fun ChatScreenViewModel.awaitState(predicate: (ChatScreenModel) -> Boolean): ChatScreenModel =
        runBlocking { withTimeout(2_000) { uiState.first(predicate) } }

    // Waits for the coroutines this send launches, but not the init collectors,
    // which never finish.
    private fun ChatScreenViewModel.sendAndWait(
        text: String,
        address: InetAddress = peerAddress,
    ) = runBlocking {
        val job = viewModelScope.coroutineContext.job
        val running = job.children.toSet()
        sendChatMessage(address, text, null)
        withTimeout(2_000) {
            job.children
                .filterNot { it in running }
                .toList()
                .joinAll()
        }
    }

    private fun ChatScreenViewModel.currentState(): ChatScreenModel = awaitState { true }

    // --- Which chat is read ---

    @Test
    fun `messages come from the Room flow for the chat built from both uuids`() {
        val stored = listOf(message("hi"))
        messagesFlow.tryEmit(stored)

        val vm = buildVm()

        assertEquals(stored, vm.awaitState { it.allChatMessages.isNotEmpty() }.allChatMessages)
        verify { dao.getChatMessagesFlow(CHAT) }
    }

    @Test
    fun `a passed conversation id is the chat that is read`() {
        buildVm(conversationId = "stored-chat")

        verify(timeout = 2_000) { dao.getChatMessagesFlow("stored-chat") }
    }

    @Test
    fun `stored messages show from the one-shot read before the flow emits`() {
        val stored = listOf(message("from disk"))
        every { dao.getChatMessagesSync(CHAT) } returns stored

        val vm = buildVm()

        assertEquals(stored, vm.awaitState { it.allChatMessages.isNotEmpty() }.allChatMessages)
    }

    @Test
    fun `the online test device reads its chat and its device-name chat`() {
        buildVm(address = TestDeviceService.TEST_DEVICE_IP, user = null)

        verify(timeout = 2_000) {
            dao.getChatMessagesFlowMultipleNames(
                listOf("local-user-test-device-uuid", TestDeviceService.TEST_DEVICE_NAME),
            )
        }
    }

    @Test
    fun `the offline test device reads its chat and its device-name chat`() {
        buildVm(address = TestDeviceService.TEST_DEVICE_IP_OFFLINE, user = null)

        verify(timeout = 2_000) {
            dao.getChatMessagesFlowMultipleNames(
                listOf("local-user-offline-test-device-uuid", TestDeviceService.TEST_DEVICE_NAME_OFFLINE),
            )
        }
    }

    @Test
    fun `deviceName is the stored user's name`() {
        assertEquals("Peer", buildVm().currentState().deviceName)
    }

    @Test
    fun `deviceName is Unknown when no user has the address`() {
        assertEquals("Unknown", buildVm(user = null).currentState().deviceName)
    }

    // --- Peer status ---

    @Test
    fun `a peer going offline sets the offline warning`() {
        statusMap.value = mapOf(PEER_IP to true)
        val vm = buildVm()

        statusMap.value = mapOf(PEER_IP to false)

        assertNotNull(vm.awaitState { it.offlineWarning != null }.offlineWarning)
    }

    @Test
    fun `a peer coming back online clears the offline warning`() {
        statusMap.value = mapOf(PEER_IP to true)
        val vm = buildVm()
        statusMap.value = mapOf(PEER_IP to false)
        vm.awaitState { it.offlineWarning != null }

        statusMap.value = mapOf(PEER_IP to true)

        assertNull(vm.awaitState { it.offlineWarning == null }.offlineWarning)
    }

    @Test
    fun `a peer coming online reloads the chat's messages`() {
        val vm = buildVm()
        verify(timeout = 2_000) { dao.getChatMessagesSync(CHAT) }
        val refreshed = listOf(message("while away"))
        every { dao.getChatMessagesSync(CHAT) } returns refreshed

        statusMap.value = mapOf(PEER_IP to true)

        assertEquals(refreshed, vm.awaitState { it.allChatMessages.isNotEmpty() }.allChatMessages)
    }

    @Test
    fun `status is not watched for the placeholder or the offline test address`() {
        buildVm(address = "0.0.0.0", user = null)
        buildVm(address = TestDeviceService.TEST_DEVICE_IP_OFFLINE, user = null)

        verify(exactly = 0) { DeviceStatusManager.deviceStatusMap }
    }

    // --- Sending ---

    @Test
    fun `a send stores the message as Me in this chat`() {
        val vm = buildVm()

        vm.sendAndWait("hello")

        coVerify(exactly = 1) {
            dao.addMessage(match { it.content == "hello" && it.sender == "Me" && it.chat == CHAT && it.file == null })
        }
    }

    @Test
    fun `a send to a known peer updates its conversation`() {
        val vm = buildVm()

        vm.sendAndWait("hello")

        coVerify(exactly = 1) { conversationRepository.getOrCreateConversation(LOCAL_UUID, peer) }
        coVerify(exactly = 1) { conversationRepository.updateWithMessage("conv", match { it.content == "hello" }) }
    }

    @Test
    fun `pins a bug - a passed conversation id with dashed uuids gives the wrong peer uuid`() {
        val vm = buildVm(conversationId = CHAT)

        vm.sendAndWait("hello")

        // split("-") cuts the uuids themselves, so the first fragment wins.
        coVerify(exactly = 1) {
            conversationRepository.getOrCreateConversation(LOCAL_UUID, peer.copy(uuid = "aaaa"))
        }
    }

    @Test
    fun `a send to an unknown peer leaves conversations alone`() {
        val vm = buildVm(user = null)

        vm.sendAndWait("hello")

        coVerify(exactly = 0) { conversationRepository.getOrCreateConversation(any(), any()) }
    }

    @Test
    fun `a delivered send leaves nothing undelivered`() {
        statusMap.value = mapOf(PEER_IP to true)
        val vm = buildVm()

        vm.sendAndWait("hello")

        coVerify(exactly = 1) { appServer.sendChatMessageWithStatus(peerAddress, any(), "hello", null) }
        assertEquals(emptyList<String>(), vm.currentState().undelivered)
        verify(exactly = 0) { DeviceStatusManager.verifyDeviceStatus(any()) }
    }

    @Test
    fun `an undelivered send is listed, warned about, and the peer is rechecked`() {
        statusMap.value = mapOf(PEER_IP to true)
        coEvery { appServer.sendChatMessageWithStatus(any(), any(), any(), any()) } returns false
        val vm = buildVm()

        vm.sendAndWait("hello")

        val state = vm.currentState()
        assertEquals(listOf("hello"), state.undelivered)
        assertNotNull(state.offlineWarning)
        verify(exactly = 1) { DeviceStatusManager.verifyDeviceStatus(PEER_IP) }
    }

    @Test
    fun `a send that throws is listed as undelivered`() {
        statusMap.value = mapOf(PEER_IP to true)
        coEvery { appServer.sendChatMessageWithStatus(any(), any(), any(), any()) } throws IllegalStateException("socket")
        val vm = buildVm()

        vm.sendAndWait("hello")

        assertEquals(listOf("hello"), vm.currentState().undelivered)
    }

    @Test
    fun `a send while the peer is offline is listed and never reaches the server`() {
        val vm = buildVm()

        vm.sendAndWait("hello")

        assertEquals(listOf("hello"), vm.currentState().undelivered)
        coVerify(exactly = 0) { appServer.sendChatMessageWithStatus(any(), any(), any(), any()) }
    }

    @Test
    fun `a new send clears the earlier undelivered list`() {
        val vm = buildVm()
        vm.sendAndWait("first")

        vm.sendAndWait("second")

        assertEquals(listOf("second"), vm.currentState().undelivered)
    }

    @Test
    fun `addOutgoingTransfer hands the file to the server`() {
        val uri = mockk<Uri>()
        val transfer = AppServer.OutgoingTransferInfo(id = 1, name = "f", uri = uri, toHost = peerAddress, size = 1)
        every { appServer.addOutgoingTransfer(uri, peerAddress) } returns transfer

        assertEquals(transfer, buildVm().addOutgoingTransfer(uri, peerAddress))
    }

    private companion object {
        const val LOCAL_UUID = "aaaa-1111"
        const val PEER_UUID = "bbbb-2222"
        const val PEER_IP = "192.168.0.5"
        const val CHAT = "aaaa-1111-bbbb-2222"
    }
}
