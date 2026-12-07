package com.greybox.projectmesh.messaging.ui.screens

import android.os.Bundle
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.greybox.projectmesh.R
import com.greybox.projectmesh.ViewModelFactory
import com.greybox.projectmesh.messaging.ui.viewmodels.ChatScreenViewModel
import com.greybox.projectmesh.messaging.ui.viewmodels.ConversationChatUiState
import com.greybox.projectmesh.messaging.ui.viewmodels.ConversationChatViewModel
import com.greybox.projectmesh.ui.theme.MeshTheme
import org.kodein.di.compose.localDI

@Composable
fun ConversationChatScreen(
    conversationId: String,
    onBackClick: () -> Unit,
    viewModel: ConversationChatViewModel =
        viewModel(
            factory =
                ViewModelFactory(
                    di = localDI(),
                    owner = LocalSavedStateRegistryOwner.current,
                    vmFactory = { di, savedStateHandle ->
                        ConversationChatViewModel(di, savedStateHandle, conversationId)
                    },
                    defaultArgs = null,
                ),
        ),
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()

    when (val state = uiState) {
        ConversationChatUiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        ConversationChatUiState.NotFound -> LoadError(R.string.error_conversation_load_failed, onBackClick)
        ConversationChatUiState.LoadFailed -> LoadError(R.string.error_conversation_generic, onBackClick)
        is ConversationChatUiState.Loaded -> {
            val context = LocalContext.current
            ChatScreen(
                virtualAddress = state.virtualAddress,
                userName = state.conversation.userName,
                isOffline = !state.conversation.isOnline,
                onClickButton = {
                    Toast
                        .makeText(
                            context,
                            context.getString(R.string.error_offline_user),
                            Toast.LENGTH_SHORT,
                        ).show()
                },
                viewModel =
                    viewModel(
                        factory =
                            ViewModelFactory(
                                di = localDI(),
                                owner = LocalSavedStateRegistryOwner.current,
                                vmFactory = { di, savedStateHandle -> ChatScreenViewModel(di, savedStateHandle) },
                                defaultArgs =
                                    Bundle().apply {
                                        putSerializable("virtualAddress", state.virtualAddress)
                                        putString("conversationId", conversationId)
                                    },
                            ),
                    ),
            )
        }
    }
}

@Composable
private fun LoadError(
    @StringRes message: Int,
    onBackClick: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(MeshTheme.spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MeshTheme.spacing.md),
        ) {
            Text(
                text = stringResource(message),
                style = MeshTheme.typography.bodyLarge,
                color = MeshTheme.colors.error,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onBackClick) {
                Text(stringResource(R.string.back))
            }
        }
    }
}
