package com.greybox.projectmesh.viewModel

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testutil.MainDispatcherRule
import com.ustadmobile.meshrabiya.vnet.AndroidVirtualNode
import com.ustadmobile.meshrabiya.vnet.LocalNodeState
import com.ustadmobile.meshrabiya.vnet.VirtualNode
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.singleton
import java.net.InetAddress
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class SelectDestNodeScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // 192.168.0.5 as a big-endian Int (Meshrabiya's address format)
    private val peer = 0xC0A80005.toInt()
    private val peerInet = InetAddress.getByName("192.168.0.5")
    private val firstUri = mockk<Uri>()
    private val secondUri = mockk<Uri>()
    private val nodeState = MutableStateFlow(LocalNodeState())
    private val node: AndroidVirtualNode = mockk { every { state } returns nodeState }
    private val server = mockk<AppServer>()
    private var popBackCount = 0
    private lateinit var viewModel: SelectDestNodeScreenViewModel

    private fun buildVm(uris: List<Uri> = listOf(firstUri, secondUri)): SelectDestNodeScreenViewModel {
        val di =
            DI {
                bind<AndroidVirtualNode>() with singleton { node }
                bind<AppServer>() with singleton { server }
            }
        return SelectDestNodeScreenViewModel(di, SavedStateHandle(), uris) { popBackCount++ }
            .also { viewModel = it }
    }

    private suspend fun awaitSendJobs(existing: Set<Job>) {
        // The transfers run on the real IO dispatcher, so wait for the launched job itself.
        viewModel.viewModelScope.coroutineContext.job.children
            .filterNot { it in existing }
            .toList()
            .joinAll()
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `node list follows the virtual node's originator messages`() =
        runTest(mainDispatcherRule.dispatcher) {
            buildVm()
            val message = mockk<VirtualNode.LastOriginatorMessage>(relaxed = true)

            nodeState.value = LocalNodeState(originatorMessages = mapOf(peer to message))
            runCurrent()

            assertEquals(mapOf(peer to message), viewModel.uiState.first().allNodes)
        }

    @Test
    fun `nobody is being contacted before a receiver is chosen`() =
        runTest(mainDispatcherRule.dispatcher) {
            buildVm()
            runCurrent()

            assertNull(viewModel.uiState.first().contactingInProgressDevice)
        }

    @Test
    fun `choosing a receiver sends every file to it and pops back once`() =
        runTest(mainDispatcherRule.dispatcher, timeout = 5.seconds) {
            every { server.addOutgoingTransfer(any(), any(), any()) } returns mockk()
            buildVm()
            val existing =
                viewModel.viewModelScope.coroutineContext.job.children
                    .toSet()

            viewModel.onClickReceiver(peer)

            assertEquals("192.168.0.5", viewModel.uiState.first().contactingInProgressDevice)
            awaitSendJobs(existing)
            verify(exactly = 1) { server.addOutgoingTransfer(firstUri, peerInet, any()) }
            verify(exactly = 1) { server.addOutgoingTransfer(secondUri, peerInet, any()) }
            assertEquals(1, popBackCount)
        }

    @Test
    fun `one file sent is enough to pop back`() =
        runTest(mainDispatcherRule.dispatcher, timeout = 5.seconds) {
            every { server.addOutgoingTransfer(firstUri, any(), any()) } throws IllegalStateException()
            every { server.addOutgoingTransfer(secondUri, any(), any()) } returns mockk()
            buildVm()
            val existing =
                viewModel.viewModelScope.coroutineContext.job.children
                    .toSet()

            viewModel.onClickReceiver(peer)
            awaitSendJobs(existing)

            assertEquals(1, popBackCount)
        }

    @Test
    fun `when every file fails the screen stays on the contacting message`() =
        runTest(mainDispatcherRule.dispatcher, timeout = 5.seconds) {
            every { server.addOutgoingTransfer(any(), any(), any()) } throws IllegalStateException()
            buildVm()
            val existing =
                viewModel.viewModelScope.coroutineContext.job.children
                    .toSet()

            viewModel.onClickReceiver(peer)
            awaitSendJobs(existing)

            assertEquals(0, popBackCount)
            assertEquals("192.168.0.5", viewModel.uiState.first().contactingInProgressDevice)
        }
}
