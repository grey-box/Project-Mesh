package com.greybox.projectmesh.viewModel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.GlobalApp
import com.greybox.projectmesh.R
import com.greybox.projectmesh.data.FileSaveResult
import com.greybox.projectmesh.data.ReceivedFileSaver
import com.greybox.projectmesh.data.SettingsRepository
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testutil.FakeSettingsRepository
import com.greybox.projectmesh.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.singleton
import java.io.File
import java.net.InetAddress
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ReceiveScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val settings = FakeSettingsRepository()
    private val server = mockk<AppServer>()
    private val fileSaver = mockk<ReceivedFileSaver>()
    private val pending = AppServer.IncomingTransferInfo(
        id = 1,
        fromHost = InetAddress.getLoopbackAddress(),
        name = "demo.txt",
        size = 10,
    )
    private val completed = pending.copy(status = AppServer.Status.COMPLETED)
    private val transfers = MutableStateFlow(listOf(pending))
    private lateinit var viewModel: ReceiveScreenViewModel

    @Before
    fun setUp() {
        every { server.incomingTransfers } returns transfers
        val di = DI {
            bind<AppServer>() with singleton { server }
            bind<SettingsRepository>() with singleton { settings }
            bind<ReceivedFileSaver>() with singleton { fileSaver }
            bind<File>(tag = GlobalApp.TAG_RECEIVE_DIR) with singleton { temporaryFolder.root }
        }
        viewModel = ReceiveScreenViewModel(di, SavedStateHandle())
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `transfer list starts with the current state and follows updates`() = runTest {
        assertEquals(listOf(pending), viewModel.state.value.incomingTransfers)

        transfers.value = listOf(completed)
        runCurrent()

        assertEquals(listOf(completed), viewModel.state.value.incomingTransfers)
    }

    @Test
    fun `accept asks the server to receive the file in the receive directory`() =
        runTest(timeout = 5.seconds) {
            val acceptedFile = CompletableDeferred<File>()
            every { server.acceptIncomingTransfer(pending, any()) } answers {
                acceptedFile.complete(secondArg<File>())
                Unit
            }

            viewModel.onAccept(pending)

            assertEquals(File(temporaryFolder.root, pending.name), acceptedFile.await())
        }

    @Test
    fun `decline and delete forward the selected transfer to the server`() = runTest {
        coEvery { server.onDeclineIncomingTransfer(pending) } returns Unit
        coEvery { server.onDeleteIncomingTransfer(completed) } returns Unit

        viewModel.onDecline(pending)
        viewModel.onDelete(completed)
        runCurrent()

        coVerify(exactly = 1) { server.onDeclineIncomingTransfer(pending) }
        coVerify(exactly = 1) { server.onDeleteIncomingTransfer(completed) }
    }

    @Test
    fun `download uses the selected folder and clears the shown success message`() = runTest {
        val destination = "content://selected-folder"
        settings.setSaveToFolder(destination)
        coEvery { fileSaver.save(completed, destination) } returns FileSaveResult.SUCCESS

        viewModel.onDownload(completed)
        runCurrent()

        coVerify(exactly = 1) { fileSaver.save(completed, destination) }
        assertEquals(R.string.receive_file_saved, viewModel.state.value.userMessage?.textRes)

        viewModel.onUserMessageShown()

        assertNull(viewModel.state.value.userMessage)
    }

    @Test
    fun `download displays the error for each unsuccessful save result`() = runTest {
        val expectedMessages = mapOf(
            FileSaveResult.FILE_UNAVAILABLE to R.string.error_file_unavailable,
            FileSaveResult.FOLDER_CREATE_FAILED to R.string.error_folder_create_failed,
            FileSaveResult.SELECTED_FOLDER_FAILED to R.string.error_save_folder_failed,
            FileSaveResult.SAVE_FAILED to R.string.error_file_save_failed,
        )
        for ((result, message) in expectedMessages) {
            coEvery { fileSaver.save(completed, any()) } returns result

            viewModel.onDownload(completed)
            runCurrent()

            assertEquals(message, viewModel.state.value.userMessage?.textRes)
        }
    }

    @Test
    fun `Auto Finish accepts pending transfers only when enabled`() = runTest(timeout = 5.seconds) {
        val finishedTransfer = completed.copy(id = 2)
        transfers.value = listOf(pending, finishedTransfer)
        every { server.acceptIncomingTransfer(any(), any()) } returns Unit

        val viewModelJob = viewModel.viewModelScope.coroutineContext.job
        val existingJobs = viewModelJob.children.toSet()
        backgroundScope.launch { viewModel.autoAcceptWhileVisible() }
        runCurrent()
        // Wait for accept actions, which use the real IO dispatcher.
        viewModelJob.children.filterNot { it in existingJobs }.toList().joinAll()
        verify(exactly = 0) { server.acceptIncomingTransfer(any(), any()) }

        settings.setAutoFinish(true)
        runCurrent()
        viewModelJob.children.filterNot { it in existingJobs }.toList().joinAll()

        verify(exactly = 1) { server.acceptIncomingTransfer(pending, any()) }
        verify(exactly = 0) { server.acceptIncomingTransfer(finishedTransfer, any()) }
    }
}
