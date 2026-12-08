package com.greybox.projectmesh.viewModel

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testutil.MainDispatcherRule
import com.greybox.projectmesh.user.UserEntity
import com.greybox.projectmesh.user.UserRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.singleton
import java.net.InetAddress
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class SendScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val server = mockk<AppServer>()
    private val users = mockk<UserRepository>()
    private val knownHost = "192.168.0.2"
    private val unknownHost = "192.168.0.3"
    private val sending =
        AppServer.OutgoingTransferInfo(
            id = 1,
            name = "demo.txt",
            uri = mockk<Uri>(),
            toHost = InetAddress.getByName(knownHost),
            size = 10,
        )
    private val completed = sending.copy(status = AppServer.Status.COMPLETED, transferred = 10)
    private val toUnknownPeer = sending.copy(id = 2, toHost = InetAddress.getByName(unknownHost))
    private val transfers = MutableStateFlow(listOf(sending))
    private lateinit var viewModel: SendScreenViewModel

    @Before
    fun setUp() {
        every { server.outgoingTransfers } returns transfers
        coEvery { users.getUserByIp(any()) } returns null
        coEvery { users.getUserByIp(knownHost) } returns UserEntity(uuid = "1", name = "Pixel")
        val di =
            DI {
                bind<AppServer>() with singleton { server }
                bind<UserRepository>() with singleton { users }
            }
        viewModel = SendScreenViewModel(di, SavedStateHandle())
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `transfer list follows the server's outgoing transfers`() =
        runTest(mainDispatcherRule.dispatcher) {
            runCurrent()
            assertEquals(listOf(sending), viewModel.state.value.outgoingTransfers)

            transfers.value = listOf(completed)
            runCurrent()

            assertEquals(listOf(completed), viewModel.state.value.outgoingTransfers)
        }

    @Test
    fun `delete asks the server to remove the transfer by id`() =
        runTest(mainDispatcherRule.dispatcher) {
            coEvery { server.removeOutgoingTransfer(sending.id) } returns Unit

            viewModel.onDelete(sending)
            runCurrent()

            coVerify(exactly = 1) { server.removeOutgoingTransfer(sending.id) }
        }

    @Test
    fun `recipient names hold only the peers found in the user database`() =
        runTest(mainDispatcherRule.dispatcher, timeout = 5.seconds) {
            transfers.value = listOf(sending, toUnknownPeer)

            val names = viewModel.state.first { it.recipientNames.isNotEmpty() }.recipientNames

            assertEquals(mapOf(knownHost to "Pixel"), names)
            coVerify(exactly = 1) { users.getUserByIp(unknownHost) }
        }

    @Test
    fun `progress updates do not look the recipient up again`() =
        runTest(mainDispatcherRule.dispatcher, timeout = 5.seconds) {
            viewModel.state.first { knownHost in it.recipientNames }

            transfers.value = listOf(sending.copy(transferred = 5))
            runCurrent()
            // Any lookup the progress update started finishes before this one, because
            // the name collector handles one recipient set at a time.
            transfers.value = listOf(toUnknownPeer)
            viewModel.state.first { knownHost !in it.recipientNames }

            coVerify(exactly = 1) { users.getUserByIp(knownHost) }
        }
}
