package com.greybox.projectmesh.viewModel

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testutil.MainDispatcherRule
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

@OptIn(ExperimentalCoroutinesApi::class)
class SendScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val server = mockk<AppServer>()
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
    private lateinit var viewModel: SendScreenViewModel

    @Before
    fun setUp() {
        every { server.outgoingTransfers } returns transfers
        val di =
            DI {
                bind<AppServer>() with singleton { server }
            }
        viewModel = SendScreenViewModel(di, SavedStateHandle(), onSwitchToSelectDestNode = {})
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `transfer list follows the server's outgoing transfers`() =
        runTest(mainDispatcherRule.dispatcher) {
            runCurrent()
            assertEquals(listOf(sending), viewModel.uiState.first().outgoingTransfers)

            transfers.value = listOf(completed)
            runCurrent()

            assertEquals(listOf(completed), viewModel.uiState.first().outgoingTransfers)
        }

    @Test
    fun `delete asks the server to remove the transfer by id`() =
        runTest(mainDispatcherRule.dispatcher) {
            coEvery { server.removeOutgoingTransfer(sending.id) } returns Unit

            viewModel.onDelete(sending)
            runCurrent()

            coVerify(exactly = 1) { server.removeOutgoingTransfer(sending.id) }
        }
}
