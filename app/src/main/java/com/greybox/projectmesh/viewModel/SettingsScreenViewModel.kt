package com.greybox.projectmesh.viewModel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.greybox.projectmesh.R
import com.greybox.projectmesh.arch.StateViewModel
import com.greybox.projectmesh.arch.UserMessage
import com.greybox.projectmesh.data.SettingsRepository
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.ui.theme.AppTheme
import com.greybox.projectmesh.ui.theme.TextSizeOption
import com.greybox.projectmesh.user.UserRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import timber.log.Timber
import java.net.InetAddress

@Immutable
data class SettingsUiState(
    val theme: AppTheme = AppTheme.SYSTEM,
    val textSize: TextSizeOption = TextSizeOption.DEFAULT,
    val languageCode: String = "en",
    val deviceName: String = "",
    val autoFinish: Boolean = false,
    val saveToFolder: String = "",
    val showDeviceNameDialog: Boolean = false,
    val userMessage: UserMessage? = null,
)

class SettingsScreenViewModel(
    di: DI,
    savedStateHandle: SavedStateHandle,
) : StateViewModel<SettingsUiState>(SettingsUiState()), DIAware {

    override val di = di
    private val settings: SettingsRepository by instance()
    private val appServer: AppServer by instance()
    private val userRepository: UserRepository by instance()

    /** combine() takes ≤5 flows, so textSize is chained on; carrier groups the six mirrored repo fields. */
    private data class FormSettings(
        val theme: AppTheme, val languageCode: String, val deviceName: String,
        val autoFinish: Boolean, val saveToFolder: String,
        val textSize: TextSizeOption,
    )

    init {
        // seed synchronously before the mirror launches
        // (see StateViewModel contract KDoc).
        setState { withFormSettings(currentFormSettings()) }

        combine(
            settings.theme, settings.languageCode, settings.deviceName,
            settings.autoFinish, settings.saveToFolder,
        ) { theme, lang, name, autoFinish, folder ->
            // textSize is a placeholder; the chained combine supplies the flow's value
            FormSettings(theme, lang, name, autoFinish, folder, settings.textSize.value)
        }.combine(settings.textSize) { s, size -> s.copy(textSize = size) }
            .onEach { s -> setState { withFormSettings(s) } }
            .launchIn(viewModelScope)
    }

    /** Snapshot of the repo's current values — synchronous, because they're StateFlows. */
    private fun currentFormSettings() = FormSettings(
        theme = settings.theme.value,
        languageCode = settings.languageCode.value,
        deviceName = settings.deviceName.value,
        autoFinish = settings.autoFinish.value,
        saveToFolder = settings.saveToFolder.value,
        textSize = settings.textSize.value,
    )

    /** The ONE carrier→state mapping, shared by seed and mirror. Repo-owned fields
     *  only — never showDeviceNameDialog/userMessage (VM-owned). */
    private fun SettingsUiState.withFormSettings(s: FormSettings) = copy(
        theme = s.theme, languageCode = s.languageCode, deviceName = s.deviceName,
        autoFinish = s.autoFinish, saveToFolder = s.saveToFolder,
        textSize = s.textSize,
    )
    // --- simple pass-throughs to the repository (single writer) ---
    fun setTheme(theme: AppTheme) = settings.setTheme(theme)
    fun setTextSize(option: TextSizeOption) = settings.setTextSize(option)
    fun setLanguage(code: String) = settings.setLanguage(code)
    fun setAutoFinish(value: Boolean) = settings.setAutoFinish(value)
    fun setSaveToFolder(path: String) = settings.setSaveToFolder(path)

    // --- pure UI state for the rename dialog ---
    fun showDeviceNameDialog() = setState { copy(showDeviceNameDialog = true) }
    fun dismissDeviceNameDialog() = setState { copy(showDeviceNameDialog = false) }

    /** Write the new name, then broadcast it to every connected peer (off the main thread). */
    fun setDeviceName(newDeviceName: String) {
        settings.setDeviceName(newDeviceName)
        Timber.tag("SettingsVM").d("Device name changed to: $newDeviceName")
        val localUuid = settings.localUuid
        if (localUuid == null) {
            Timber.tag("SettingsVM").e("Local UUID not found; cannot update user")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            userRepository.insertOrUpdateUser(
                uuid = localUuid,
                name = newDeviceName,
                address = appServer.localVirtualAddr.hostAddress,
            )
            userRepository.getAllConnectedUsers().forEach { user ->
                user.address?.let { ip ->
                    try {
                        appServer.pushUserInfoTo(InetAddress.getByName(ip))
                    } catch (e: Exception) {
                        Timber.tag("SettingsVM").e(e, "Error processing IP address:$ip")
                    }
                }
            }
        }
    }

    /** Restart the embedded server off the main thread, then surface a one-shot toast. */
    fun restartServer() {
        viewModelScope.launch(Dispatchers.IO) {
            appServer.restart()
            setState { copy(userMessage = UserMessage(R.string.server_restart_complete)) }
        }
    }

    fun resetConcurrency() {
        settings.setConcurrency(known = false, supported = true)
        setState { copy(userMessage = UserMessage(R.string.concurrency_reset)) }
    }

    fun onUserMessageShown() = setState { copy(userMessage = null) }
}
