package com.greybox.projectmesh.messaging.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.DeviceStatusManager
import com.greybox.projectmesh.GlobalApp
import com.greybox.projectmesh.data.SettingsRepository
import com.greybox.projectmesh.db.MeshDatabase
import com.greybox.projectmesh.messaging.data.dao.MessageDao
import com.greybox.projectmesh.messaging.data.entities.Conversation
import com.greybox.projectmesh.messaging.data.entities.Message
import com.greybox.projectmesh.messaging.repository.ConversationRepository
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testing.TestDeviceService
import com.greybox.projectmesh.testutil.FakeSettingsRepository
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.singleton
import java.io.File
import java.net.InetAddress

/**
 * Started as characterization tests before the StateViewModel migration and kept
 * through it. Everything runs on Main except the network send, which hops to
 * Dispatchers.IO; [sendAndWait] joins the send's coroutine so runTest waits for it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val receiveDir = TemporaryFolder()

    private val peer = UserEntity(uuid = PEER_UUID, name = "Peer", address = PEER_IP)
    private val peerAddress = InetAddress.getByName(PEER_IP)

    private val statusMap = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val messagesFlow =
        MutableSharedFlow<List<Message>>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val incoming = MutableStateFlow(emptyList<AppServer.IncomingTransferInfo>())
    private val outgoing = MutableStateFlow(emptyList<AppServer.OutgoingTransferInfo>())

    private val dao = mockk<MessageDao>()
    private val db = mockk<MeshDatabase>()
    private val appServer = mockk<AppServer>()
    private val userRepository = mockk<UserRepository>()
    private val conversationRepository = mockk<ConversationRepository>()

    // Every message the ViewModel stores, so a test can read the send time it chose.
    private val stored = mutableListOf<Message>()

    @Before
    fun setUp() {
        every { db.messageDao() } returns dao
        every { dao.getChatMessagesFlow(any()) } returns messagesFlow
        every { dao.getChatMessagesFlowMultipleNames(any()) } returns messagesFlow
        coEvery { dao.addMessage(capture(stored)) } just Runs
        coEvery { appServer.sendChatMessageWithStatus(any(), any(), any(), any()) } returns true
        every { appServer.incomingTransfers } returns incoming
        every { appServer.outgoingTransfers } returns outgoing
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
        val di =
            DI {
                bind<SettingsRepository>() with singleton { FakeSettingsRepository(localUuid = LOCAL_UUID) }
                bind<UserRepository>() with singleton { userRepository }
                bind<MeshDatabase>() with singleton { db }
                bind<AppServer>() with singleton { appServer }
                bind<ConversationRepository>() with singleton { conversationRepository }
                bind<File>(tag = GlobalApp.TAG_RECEIVE_DIR) with singleton { receiveDir.root }
            }
        return ChatScreenViewModel(di, SavedStateHandle(), InetAddress.getByName(address), conversationId)
    }

    private fun message(content: String) = Message(id = 0, dateReceived = 1, content = content, sender = "Peer", chat = CHAT)

    // Joins only the coroutines this call launches, not the collectors that never end.
    private suspend fun ChatScreenViewModel.sendAndWait(send: ChatScreenViewModel.() -> Unit) {
        val job = viewModelScope.coroutineContext.job
        val running = job.children.toSet()
        send()
        job.children
            .filterNot { it in running }
            .toList()
            .joinAll()
    }

    private fun outgoingFile(
        id: Int,
        sentAt: Long,
        to: String = PEER_IP,
        name: String = "file$id.txt",
    ) = AppServer.OutgoingTransferInfo(
        id = id,
        name = name,
        uri = mockk(),
        toHost = InetAddress.getByName(to),
        requestSentTime = sentAt,
        size = 1,
    )

    // A uri the server accepts the way the real one does: the transfer joins its list.
    private fun pickable(
        name: String,
        id: Int,
    ): Uri {
        val uri = mockk<Uri>()
        every { appServer.addOutgoingTransfer(uri, peerAddress, any()) } answers {
            outgoingFile(id = id, sentAt = thirdArg(), name = name).also { outgoing.value = listOf(it) + outgoing.value }
        }
        return uri
    }

    private fun incomingFile(
        id: Int,
        from: String = PEER_IP,
    ) = AppServer.IncomingTransferInfo(id = id, fromHost = InetAddress.getByName(from), name = "file$id.txt", size = 10)

    private suspend fun ChatScreenViewModel.sendAndWait(text: String) = sendAndWait { sendChatMessage(text) }

    // --- Which chat is read ---

    @Test
    fun `messages come from the Room flow for the chat built from both uuids`() =
        runTest(mainDispatcherRule.dispatcher) {
            val stored = listOf(message("hi"))
            messagesFlow.tryEmit(stored)

            val vm = buildVm()
            advanceUntilIdle()

            assertEquals(stored, vm.state.value.messages)
            verify { dao.getChatMessagesFlow(CHAT) }
        }

    @Test
    fun `a passed conversation id is the chat that is read`() =
        runTest(mainDispatcherRule.dispatcher) {
            buildVm(conversationId = "stored-chat")
            advanceUntilIdle()

            verify { dao.getChatMessagesFlow("stored-chat") }
        }

    @Test
    fun `the online test device reads its chat and its device-name chat`() =
        runTest(mainDispatcherRule.dispatcher) {
            buildVm(address = TestDeviceService.TEST_DEVICE_IP, user = null)
            advanceUntilIdle()

            verify {
                dao.getChatMessagesFlowMultipleNames(listOf("local-user-test-device-uuid", TestDeviceService.TEST_DEVICE_NAME))
            }
        }

    @Test
    fun `the offline test device reads its chat and its device-name chat`() =
        runTest(mainDispatcherRule.dispatcher) {
            buildVm(address = TestDeviceService.TEST_DEVICE_IP_OFFLINE, user = null)
            advanceUntilIdle()

            verify {
                dao.getChatMessagesFlowMultipleNames(
                    listOf("local-user-offline-test-device-uuid", TestDeviceService.TEST_DEVICE_NAME_OFFLINE),
                )
            }
        }

    @Test
    fun `peerName is the stored user's name`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()
            advanceUntilIdle()

            assertEquals("Peer", vm.state.value.peerName)
        }

    @Test
    fun `peerName is null when no user has the address`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm(user = null)
            advanceUntilIdle()

            assertNull(vm.state.value.peerName)
        }

    // --- Peer status ---

    @Test
    fun `isPeerOnline is read from the status map before the dispatcher runs`() {
        statusMap.value = mapOf(PEER_IP to true)

        val vm = buildVm()

        assertTrue(vm.state.value.isPeerOnline)
    }

    @Test
    fun `isPeerOnline follows the status map`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()
            advanceUntilIdle()

            statusMap.value = mapOf(PEER_IP to true)
            advanceUntilIdle()
            assertTrue(vm.state.value.isPeerOnline)

            statusMap.value = mapOf(PEER_IP to false)
            advanceUntilIdle()
            assertFalse(vm.state.value.isPeerOnline)
        }

    @Test
    fun `status is not watched for the placeholder or the offline test address`() =
        runTest(mainDispatcherRule.dispatcher) {
            statusMap.value = mapOf("0.0.0.0" to true, TestDeviceService.TEST_DEVICE_IP_OFFLINE to true)

            val placeholder = buildVm(address = "0.0.0.0", user = null)
            val offlineTestDevice = buildVm(address = TestDeviceService.TEST_DEVICE_IP_OFFLINE, user = null)
            advanceUntilIdle()

            assertFalse(placeholder.state.value.isPeerOnline)
            assertFalse(offlineTestDevice.state.value.isPeerOnline)
            verify(exactly = 0) { DeviceStatusManager.deviceStatusMap }
        }

    // --- Sending ---

    @Test
    fun `a send stores the message as Me in this chat`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()

            vm.sendAndWait("hello")

            coVerify(exactly = 1) {
                dao.addMessage(match { it.content == "hello" && it.sender == "Me" && it.chat == CHAT && it.file == null })
            }
        }

    @Test
    fun `a send made before the user lookup finishes waits for it`() =
        runTest(mainDispatcherRule.dispatcher) {
            val lookup = CompletableDeferred<UserEntity?>()
            val vm = buildVm()
            // The lookup is queued, not yet run, so this stub is the one it meets.
            coEvery { userRepository.getUserByIp(PEER_IP) } coAnswers { lookup.await() }

            vm.sendChatMessage("early")
            advanceUntilIdle()
            coVerify(exactly = 0) { dao.addMessage(match { it.content == "early" }) }

            lookup.complete(peer)
            advanceUntilIdle()
            coVerify(exactly = 1) { dao.addMessage(match { it.content == "early" && it.chat == CHAT }) }
        }

    @Test
    fun `a send to a known peer updates its conversation`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()

            vm.sendAndWait("hello")

            coVerify(exactly = 1) { conversationRepository.getOrCreateConversation(LOCAL_UUID, peer) }
            coVerify(exactly = 1) { conversationRepository.updateWithMessage("conv", match { it.content == "hello" }) }
        }

    @Test
    fun `a passed conversation id still updates the peer's own conversation`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm(conversationId = CHAT)

            vm.sendAndWait("hello")

            coVerify(exactly = 1) { conversationRepository.getOrCreateConversation(LOCAL_UUID, peer) }
        }

    @Test
    fun `a send to an unknown peer leaves conversations alone`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm(user = null)

            vm.sendAndWait("hello")

            coVerify(exactly = 0) { conversationRepository.getOrCreateConversation(any(), any()) }
        }

    @Test
    fun `a delivered send leaves nothing undelivered`() =
        runTest(mainDispatcherRule.dispatcher) {
            statusMap.value = mapOf(PEER_IP to true)
            val vm = buildVm()

            vm.sendAndWait("hello")

            coVerify(exactly = 1) { appServer.sendChatMessageWithStatus(peerAddress, any(), "hello", null) }
            assertEquals(emptySet<Long>(), vm.state.value.undelivered)
            verify(exactly = 0) { DeviceStatusManager.verifyDeviceStatus(any()) }
        }

    @Test
    fun `an undelivered send is marked by its send time and the peer is rechecked`() =
        runTest(mainDispatcherRule.dispatcher) {
            statusMap.value = mapOf(PEER_IP to true)
            coEvery { appServer.sendChatMessageWithStatus(any(), any(), any(), any()) } returns false
            val vm = buildVm()

            vm.sendAndWait("hello")

            assertEquals(setOf(stored.single().dateReceived), vm.state.value.undelivered)
            verify(exactly = 1) { DeviceStatusManager.verifyDeviceStatus(PEER_IP) }
        }

    @Test
    fun `a send that throws is marked undelivered`() =
        runTest(mainDispatcherRule.dispatcher) {
            statusMap.value = mapOf(PEER_IP to true)
            coEvery { appServer.sendChatMessageWithStatus(any(), any(), any(), any()) } throws IllegalStateException("socket")
            val vm = buildVm()

            vm.sendAndWait("hello")

            assertEquals(setOf(stored.single().dateReceived), vm.state.value.undelivered)
        }

    @Test
    fun `a send while the peer is offline is marked and never reaches the server`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()

            vm.sendAndWait("hello")

            assertEquals(setOf(stored.single().dateReceived), vm.state.value.undelivered)
            coVerify(exactly = 0) { appServer.sendChatMessageWithStatus(any(), any(), any(), any()) }
        }

    @Test
    fun `a later send leaves earlier failures marked`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()
            vm.sendAndWait("first")

            vm.sendAndWait("second")

            assertEquals(2, stored.size)
            assertEquals(stored.map { it.dateReceived }.toSet(), vm.state.value.undelivered)
        }

    // --- Files ---

    @Test
    fun `a picked file starts a transfer and posts its name in the chat`() =
        runTest(mainDispatcherRule.dispatcher) {
            val uri = pickable("photo.jpg", id = 1)
            val vm = buildVm()

            vm.sendAndWait { onFilesPicked(listOf(uri)) { "sent $it" } }

            verify(exactly = 1) { appServer.addOutgoingTransfer(uri, peerAddress, any()) }
            coVerify(exactly = 1) { dao.addMessage(match { it.content == "sent photo.jpg" && it.chat == CHAT }) }
        }

    @Test
    fun `a picked file's transfer is kept under its message's send time and follows the server`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()

            vm.sendAndWait { onFilesPicked(listOf(pickable("photo.jpg", id = 1))) { "sent $it" } }
            val sendTime = stored.single().dateReceived
            val transfer = outgoing.value.single()
            assertEquals(mapOf(sendTime to transfer), vm.state.value.sentFiles)

            val declined = transfer.copy(status = AppServer.Status.DECLINED)
            outgoing.value = listOf(declined)
            advanceUntilIdle()

            assertEquals(mapOf(sendTime to declined), vm.state.value.sentFiles)
        }

    @Test
    fun `several picked files each get their own message and send time`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()

            vm.sendAndWait { onFilesPicked(listOf(pickable("a.jpg", id = 1), pickable("b.jpg", id = 2))) { "sent $it" } }

            assertEquals(listOf("sent a.jpg", "sent b.jpg"), stored.sortedBy { it.dateReceived }.map { it.content })
            val sentFiles = vm.state.value.sentFiles
            val sentNames = sentFiles.mapValues { it.value.name }
            assertEquals(stored.associate { it.dateReceived to it.content.removePrefix("sent ") }, sentNames)
        }

    @Test
    fun `files sent to this peer before the chat was opened are in state before the dispatcher runs`() {
        val toPeer = outgoingFile(id = 1, sentAt = 42)
        outgoing.value = listOf(toPeer, outgoingFile(id = 2, sentAt = 43, to = "192.168.0.9"))

        val vm = buildVm()

        assertEquals(mapOf(42L to toPeer), vm.state.value.sentFiles)
    }

    @Test
    fun `files this peer sent are in state before the dispatcher runs`() {
        val fromPeer = incomingFile(1)
        incoming.value = listOf(fromPeer, incomingFile(2, from = "192.168.0.9"))

        val vm = buildVm()

        assertEquals(listOf(fromPeer), vm.state.value.incomingFiles)
    }

    @Test
    fun `a file arriving from this peer while the chat is open is added`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = buildVm()
            advanceUntilIdle()

            val fromPeer = incomingFile(1)
            incoming.value = listOf(incomingFile(2, from = "192.168.0.9"), fromPeer)
            advanceUntilIdle()

            assertEquals(listOf(fromPeer), vm.state.value.incomingFiles)
        }

    @Test
    fun `accepting a file downloads it into the receive directory`() =
        runTest(mainDispatcherRule.dispatcher) {
            val file = incomingFile(1)
            every { appServer.acceptIncomingTransfer(any(), any()) } just Runs
            val vm = buildVm()

            vm.sendAndWait { onAcceptFile(file) }

            verify(exactly = 1) { appServer.acceptIncomingTransfer(file, File(receiveDir.root, "file1.txt")) }
        }

    @Test
    fun `declining a file tells the server`() =
        runTest(mainDispatcherRule.dispatcher) {
            val file = incomingFile(1)
            coEvery { appServer.onDeclineIncomingTransfer(file) } just Runs
            val vm = buildVm()

            vm.sendAndWait { onDeclineFile(file) }

            coVerify(exactly = 1) { appServer.onDeclineIncomingTransfer(file) }
        }

    private companion object {
        const val LOCAL_UUID = "aaaa-1111"
        const val PEER_UUID = "bbbb-2222"
        const val PEER_IP = "192.168.0.5"
        const val CHAT = "aaaa-1111-bbbb-2222"
    }
}
