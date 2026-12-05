package com.greybox.projectmesh.viewModel

import androidx.lifecycle.SavedStateHandle
import com.greybox.projectmesh.R
import com.greybox.projectmesh.data.SettingsRepository
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.testutil.FakeSettingsRepository
import com.greybox.projectmesh.testutil.MainDispatcherRule
import com.greybox.projectmesh.ui.theme.AppTheme
import com.greybox.projectmesh.ui.theme.TextSizeOption
import com.greybox.projectmesh.user.UserEntity
import com.greybox.projectmesh.user.UserRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.singleton
import java.io.IOException
import java.net.InetAddress

/**
 * Each test binds only what its path touches: Kodein resolves `by instance()`
 * lazily, so an unbound AppServer or UserRepository is never asked for.
 * restartServer and the setDeviceName broadcast run on Dispatchers.IO, which
 * the test dispatcher cannot drive, so those tests wait in real time.
 *
 * The seed, mirror and emission tests compare the whole [SettingsUiState] in
 * one assertion, so a field dropped from the seed or the mirror cannot hide
 * behind an earlier assertion that already passed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsScreenViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun buildVm(
        fake: FakeSettingsRepository = FakeSettingsRepository(),
        appServer: AppServer? = null,
        userRepository: UserRepository? = null,
    ): SettingsScreenViewModel {
        val di =
            DI {
                bind<SettingsRepository>() with singleton { fake }
                if (appServer != null) bind<AppServer>() with singleton { appServer }
                if (userRepository != null) bind<UserRepository>() with singleton { userRepository }
            }
        return SettingsScreenViewModel(di, SavedStateHandle())
    }

    private fun appServerAt(localAddress: String): AppServer {
        val appServer = mockk<AppServer>(relaxed = true)
        every { appServer.localVirtualAddr } returns InetAddress.getByName(localAddress)
        return appServer
    }

    private fun userRepositoryWith(vararg connected: UserEntity): UserRepository {
        val userRepository = mockk<UserRepository>(relaxed = true)
        coEvery { userRepository.getAllConnectedUsers() } returns connected.toList()
        return userRepository
    }

    @Test
    fun `state is seeded from the repository before the dispatcher runs`() {
        val vm =
            buildVm(
                FakeSettingsRepository(
                    initialTheme = AppTheme.DARK,
                    initialTextSize = TextSizeOption.LARGE,
                    initialLanguage = "es",
                    initialDeviceName = "Pixel-QA",
                    initialAutoFinish = true,
                    initialSaveToFolder = "/sdcard/qa",
                ),
            )

        assertEquals(
            SettingsUiState(
                theme = AppTheme.DARK,
                textSize = TextSizeOption.LARGE,
                languageCode = "es",
                deviceName = "Pixel-QA",
                autoFinish = true,
                saveToFolder = "/sdcard/qa",
            ),
            vm.state.value,
        )
    }

    @Test
    fun `state follows writes made directly on the repository`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository()
            val vm = buildVm(fake)
            // Start the mirror before writing, so the test proves it reacts to
            // a change instead of reading the latest values when it starts.
            advanceUntilIdle()

            fake.setTheme(AppTheme.DARK)
            fake.setTextSize(TextSizeOption.LARGE)
            fake.setLanguage("es")
            fake.setDeviceName("Pixel-QA")
            fake.setAutoFinish(true)
            fake.setSaveToFolder("/sdcard/qa")
            advanceUntilIdle()

            assertEquals(
                SettingsUiState(
                    theme = AppTheme.DARK,
                    textSize = TextSizeOption.LARGE,
                    languageCode = "es",
                    deviceName = "Pixel-QA",
                    autoFinish = true,
                    saveToFolder = "/sdcard/qa",
                ),
                vm.state.value,
            )
        }

    @Test
    fun `a repository emission leaves the rename dialog flag and the user message alone`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeSettingsRepository()
            val vm = buildVm(fake)
            advanceUntilIdle()
            vm.showDeviceNameDialog()
            vm.resetConcurrency()
            val before = vm.state.value
            assertTrue(before.showDeviceNameDialog)
            assertEquals(R.string.concurrency_reset, before.userMessage?.textRes)

            fake.setLanguage("fr")
            advanceUntilIdle()

            assertEquals(before.copy(languageCode = "fr"), vm.state.value)
        }

    @Test
    fun `setTheme writes the theme to the repository`() {
        val fake = FakeSettingsRepository()

        buildVm(fake).setTheme(AppTheme.DARK)

        assertEquals(AppTheme.DARK, fake.theme.value)
    }

    @Test
    fun `setTextSize writes the text size to the repository`() {
        val fake = FakeSettingsRepository()

        buildVm(fake).setTextSize(TextSizeOption.LARGE)

        assertEquals(TextSizeOption.LARGE, fake.textSize.value)
    }

    @Test
    fun `setLanguage writes the language code to the repository`() {
        val fake = FakeSettingsRepository()

        buildVm(fake).setLanguage("es")

        assertEquals("es", fake.languageCode.value)
    }

    @Test
    fun `setAutoFinish writes the flag to the repository`() {
        val fake = FakeSettingsRepository()

        buildVm(fake).setAutoFinish(true)

        assertTrue(fake.autoFinish.value)
    }

    @Test
    fun `setSaveToFolder writes the path to the repository`() {
        val fake = FakeSettingsRepository()

        buildVm(fake).setSaveToFolder("/sdcard/qa")

        assertEquals("/sdcard/qa", fake.saveToFolder.value)
    }

    @Test
    fun `showDeviceNameDialog raises the rename dialog flag`() {
        val vm = buildVm()

        vm.showDeviceNameDialog()

        assertTrue(vm.state.value.showDeviceNameDialog)
    }

    @Test
    fun `dismissDeviceNameDialog lowers the rename dialog flag`() {
        val vm = buildVm()
        vm.showDeviceNameDialog()

        vm.dismissDeviceNameDialog()

        assertFalse(vm.state.value.showDeviceNameDialog)
    }

    @Test
    fun `resetConcurrency sets the repository to unknown and supported`() {
        val fake = FakeSettingsRepository(initialConcurrencyKnown = true, initialConcurrencySupported = false)

        buildVm(fake).resetConcurrency()

        assertFalse(fake.concurrencyKnown.value)
        assertTrue(fake.concurrencySupported.value)
    }

    @Test
    fun `resetConcurrency raises the concurrency reset message`() {
        val vm = buildVm()

        vm.resetConcurrency()

        val message = vm.state.value.userMessage
        assertEquals(R.string.concurrency_reset, message?.textRes)
    }

    @Test
    fun `onUserMessageShown clears the user message`() {
        val vm = buildVm()
        vm.resetConcurrency()

        vm.onUserMessageShown()

        assertNull(vm.state.value.userMessage)
    }

    @Test
    fun `a second message raised before onUserMessageShown replaces the first`() {
        val vm = buildVm()
        vm.resetConcurrency()
        val first = vm.state.value.userMessage

        vm.resetConcurrency()

        // Both messages carry the same text, so identity is what tells them apart.
        val second = vm.state.value.userMessage
        assertNotSame(first, second)
        assertEquals(R.string.concurrency_reset, second?.textRes)
        vm.onUserMessageShown()
        assertNull(vm.state.value.userMessage)
    }

    @Test
    fun `setDeviceName with no local UUID still writes the name to the repository`() {
        val fake = FakeSettingsRepository(localUuid = null)

        buildVm(fake).setDeviceName("Pixel-QA")

        assertEquals("Pixel-QA", fake.deviceName.value)
    }

    @Test
    fun `restartServer restarts the server once then raises the completion message`() {
        val appServer = mockk<AppServer>(relaxed = true)
        val vm = buildVm(appServer = appServer)

        vm.restartServer()

        val message = runBlocking { withTimeout(2_000) { vm.state.first { it.userMessage != null }.userMessage } }
        assertEquals(R.string.server_restart_complete, message?.textRes)
        verify(exactly = 1) { appServer.restart() }
    }

    @Test
    fun `setDeviceName stores the local user with the new name and the server address`() {
        val userRepository = userRepositoryWith()
        val vm = buildVm(appServer = appServerAt("10.0.0.1"), userRepository = userRepository)

        vm.setDeviceName("Pixel-QA")

        coVerify(timeout = 2_000) { userRepository.insertOrUpdateUser("local-user", "Pixel-QA", "10.0.0.1") }
    }

    @Test
    fun `setDeviceName pushes user info once to each connected user that has an address`() {
        val appServer = appServerAt("10.0.0.1")
        val userRepository =
            userRepositoryWith(
                UserEntity(uuid = "u2", name = "Two", address = "10.0.0.2"),
                UserEntity(uuid = "u3", name = "No address", address = null),
                UserEntity(uuid = "u4", name = "Four", address = "10.0.0.4"),
            )
        val vm = buildVm(appServer = appServer, userRepository = userRepository)

        vm.setDeviceName("Pixel-QA")

        verify(timeout = 2_000, exactly = 1) { appServer.pushUserInfoTo(InetAddress.getByName("10.0.0.2"), any()) }
        verify(timeout = 2_000, exactly = 1) { appServer.pushUserInfoTo(InetAddress.getByName("10.0.0.4"), any()) }
        verify(exactly = 2) { appServer.pushUserInfoTo(any(), any()) }
        coVerifyOrder {
            userRepository.insertOrUpdateUser(any(), any(), any())
            appServer.pushUserInfoTo(any(), any())
        }
    }

    @Test
    fun `a peer whose push fails does not stop the pushes to later peers`() {
        val appServer = appServerAt("10.0.0.1")
        every { appServer.pushUserInfoTo(InetAddress.getByName("10.0.0.2"), any()) } throws IOException("unreachable")
        val userRepository =
            userRepositoryWith(
                UserEntity(uuid = "u2", name = "Two", address = "10.0.0.2"),
                UserEntity(uuid = "u4", name = "Four", address = "10.0.0.4"),
            )
        val vm = buildVm(appServer = appServer, userRepository = userRepository)

        vm.setDeviceName("Pixel-QA")

        verify(timeout = 2_000) { appServer.pushUserInfoTo(InetAddress.getByName("10.0.0.4"), any()) }
    }
}
