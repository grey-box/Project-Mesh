package com.greybox.projectmesh.viewModel

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testutil.MainDispatcherRule
import com.greybox.projectmesh.user.UserRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
class SendScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val server = mockk<AppServer>()
    private val users = mockk<UserRepository>()
    private val sending =
        AppServer.OutgoingTransferInfo(
            id = 1,
            name = "demo.txt",
            uri = mockk<Uri>(),
            toHost = InetAddress.getByName("192.168.0.2"),
            size = 10,
        )
    private val completed = sending.copy(status = AppServer.Status.COMPLETED, transferred = 10)
    private val transfers = MutableStateFlow(listOf(sending))
    private val names = MutableStateFlow(emptyMap<String, String>())
    private lateinit var viewModel: SendScreenViewModel

    @Before
    fun setUp() {
        every { server.outgoingTransfers } returns transfers
        every { users.connectedUserNames() } returns names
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
    fun `device names follow the user repository, including a name that arrives mid-transfer`() =
        runTest(mainDispatcherRule.dispatcher) {
            runCurrent()
            assertEquals(emptyMap<String, String>(), viewModel.state.value.deviceNames)

            names.value = mapOf("192.168.0.2" to "Pixel")
            runCurrent()

            assertEquals(mapOf("192.168.0.2" to "Pixel"), viewModel.state.value.deviceNames)
        }
}
