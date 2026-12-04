// app/src/main/java/com/greybox/projectmesh/messaging/ui/screens/ChatScreen.kt

package com.greybox.projectmesh.messaging.ui.screens

import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SignalWifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.viewmodel.compose.viewModel
import com.greybox.projectmesh.DeviceStatusManager
import com.greybox.projectmesh.GlobalApp
import com.greybox.projectmesh.ViewModelFactory
import com.greybox.projectmesh.components.MeshAvatar
import com.greybox.projectmesh.components.MeshAvatarSize
import com.greybox.projectmesh.components.MeshScreenScaffold
import com.greybox.projectmesh.messaging.data.entities.Message
import com.greybox.projectmesh.messaging.ui.models.ChatScreenModel
import com.greybox.projectmesh.messaging.ui.viewmodels.ChatScreenViewModel
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.ui.theme.MeshTheme
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.AnnotatedString
import com.greybox.projectmesh.R
import com.greybox.projectmesh.testing.TestDeviceService
import kotlinx.coroutines.runBlocking
import org.kodein.di.compose.localDI
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import android.provider.OpenableColumns
import org.kodein.di.instance
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import timber.log.Timber

@Composable
fun ChatScreen(
    virtualAddress: InetAddress,
    userName: String? = null,
    isOffline: Boolean = false,
    onClickButton: () -> Unit,
    viewModel: ChatScreenViewModel = viewModel(
        factory = ViewModelFactory(
            di = localDI(),
            owner = LocalSavedStateRegistryOwner.current,
            vmFactory = { di, savedStateHandle ->
                ChatScreenViewModel(di, savedStateHandle)
            },
            defaultArgs = Bundle().apply {
                putSerializable("virtualAddress", virtualAddress)

            }
        )
    )
) {

    //get user info
    val userInfo = remember {
        if (userName != null) {
            //use provided userName if available
            userName
        } else {
            //else try to look it up from the repository
            runBlocking {
                GlobalApp.GlobalUserRepo.userRepository.getUserByIp(virtualAddress.hostAddress)?.name
                    ?: "Unknown User"
            }
        }
    }

    // Track device status from DeviceStatusManager
    var deviceStatus by remember { mutableStateOf(false) }

    // Only observe for real devices (not placeholders)
    val shouldTrackStatus = remember {
        virtualAddress.hostAddress != "0.0.0.0" &&
                virtualAddress.hostAddress != TestDeviceService.TEST_DEVICE_IP_OFFLINE
    }

    if (shouldTrackStatus) {
        // Collect directly from DeviceStatusManager
        val statusMap by DeviceStatusManager.deviceStatusMap.collectAsState()

        // Use LaunchedEffect with a key derived from the status map entry for this device
        LaunchedEffect(statusMap[virtualAddress.hostAddress]) {
            val newStatus = statusMap[virtualAddress.hostAddress] ?: false
            if (deviceStatus != newStatus) {
                Timber.tag(
                    "ChatScreen")
                    .d("Device status changed: ${virtualAddress.hostAddress} is now ${if
                            (newStatus) "online" else "offline"}"
                )
                deviceStatus = newStatus
            }
        }
    }

    //Grab AppServer fromm local DI
    val di = localDI()
    val appServer: AppServer by di.instance()

    val contextMessageForFile = LocalContext.current

    // set up the system file-picker
    val pickFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { selectedUri ->
            // 1) start the transfer
            appServer.addOutgoingTransfer(selectedUri, virtualAddress)

            //Get name of file
            var displayName = "unknown"
            contextMessageForFile.contentResolver
                .query(selectedUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            .takeIf { it >= 0 }
                            ?.let { idx ->
                                displayName = cursor.getString(idx)
                            }
                    }
                }
            //Send a chat message when file is sent via file transfer
            viewModel.sendChatMessage(
                virtualAddress,
                "File $displayName was sent",
                null
            )
        }
    }
    // declare the UI state, we can use the uiState to access the current state of the viewModel
    val uiState: ChatScreenModel by viewModel.uiState.collectAsState(initial = ChatScreenModel())
    var textMessage by rememberSaveable { mutableStateOf("") }

    val scrollState = rememberScrollState()

    // The input row is the Scaffold's bottomBar rather than a Box overlay with a
    // bottom-padding spacer underneath the message list. That 72dp was never
    // nav-bar clearance — it was reserving room for this row, and it was a guess: the
    // TextField grows to five lines, so a tall input used to ride up over the last
    // message. As a bottomBar the Scaffold measures the row and insets the content by
    // its real height, whatever that turns out to be.
    MeshScreenScaffold(
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MeshTheme.spacing.xs),
                verticalAlignment = Alignment.Bottom //Change the Alignment So that it does not
                // increase the height together with the TextField and be floating in the middle of the
                // screen
            ) {

                //File Picker Button
                // OutlinedIconButton instead of a hand-rolled clip + border + size: the
                // outline comes from Material 3, so neither the 2dp width nor the grey
                // needs a literal, and no border token has to be invented for one call site.
                OutlinedIconButton(
                    // touchTargetMin, not iconXl. iconXl (40dp) is the size of icon
                    // *content*; using it for the button itself left the tap target 8dp
                    // under the 48dp floor, which is hard to hit with a tremor, a
                    // prosthetic, or one thumb on a moving bus. The TextField directly
                    // below was already corrected for this exact reason — see its
                    // comment — and this control was missed in the same pass.
                    modifier = Modifier.size(MeshTheme.size.touchTargetMin),
                    enabled = deviceStatus, // nothing can be sent while the peer is offline
                    onClick = { pickFileLauncher.launch("*/*") }
                ) {
                    Icon(
                        imageVector = Icons.Default.AttachFile,
                        contentDescription = "Select a file to send"
                    )
                }
                TextField(
                    // min is the accessibility touch-target floor; the old 40dp sat under
                    // it. The previous 120dp max is dropped because `maxLines = 5`
                    // already bounds the growth, and five lines is what 120dp encoded.
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = MeshTheme.size.touchTargetMin)
                        .verticalScroll(scrollState),
                    value = textMessage,
                    onValueChange = {
                        textMessage = it
                    },
                    maxLines = 5,
                    enabled = deviceStatus // disable text input when user is offline
                )
                // Sized to its own label, not weight(1f). As a fixed quarter of the row it
                // was too narrow for the word at 200% text and split it ("Se / nd"). The
                // text field takes whatever is left. At normal size the widths are within
                // a few dp of the old 3:1 split. SC 1.4.4.
                Button(onClick = {
                    val message = textMessage.trimEnd()
                    //val imgpath = "sdcard/padorubastard.jpg"//test image path
                    //future implementation should implement file picker
                    //val filepath = Uri.parse(imgpath)
                    if(message.isNotEmpty()) {
                        viewModel.sendChatMessage(virtualAddress,message, null)
                        // resets the text field
                        textMessage = ""
                    }
                },
                    enabled = deviceStatus //disable button when user is offline
                ) {
                    Text(text = "Send")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {

            //add a status bar at the top of the chat
            UserStatusBar(
                userName = userInfo,
                isOnline = deviceStatus,
                userAddress = virtualAddress.hostAddress
            )

            // Show device status indicator
            if (!deviceStatus) {
                ChatErrorBanner(
                    icon = Icons.Default.SignalWifiOff,
                    text = "User is offline. Messages cannot be sent.",
                )
            }

            if (uiState.undelivered.isNotEmpty()) {
                val count = uiState.undelivered.size
                ChatErrorBanner(
                    icon = Icons.Default.ErrorOutline,
                    text = if (count == 1) {
                        stringResource(
                            R.string.chat_undelivered_one,
                            undeliveredPreview(uiState.undelivered.last()),
                        )
                    } else {
                        stringResource(R.string.chat_undelivered_many, count)
                    },
                )
            }

            DisplayAllMessages(uiState, onClickButton)
        }
    }
}

@Composable
private fun ChatErrorBanner(
    icon: ImageVector,
    text: String,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MeshTheme.spacing.sm)
            // A live region: these banners appear mid-conversation (the other device
            // drops off the mesh, a send fails) and nothing else announces them. A
            // sighted user sees a red card appear; a screen reader user would keep
            // typing into a chat that cannot send, or never learn a message failed.
            // Polite, not Assertive, so it waits for a pause rather than cutting
            // across whatever is being read. SC 4.1.3.
            .semantics { liveRegion = LiveRegionMode.Polite },
        colors = CardDefaults.cardColors(
            containerColor = MeshTheme.colors.errorContainer,
            // onErrorContainer, not error: `error` is the colour for content on
            // a neutral surface, and on errorContainer it is the washed-out
            // pairing the on* rule exists to stop.
            contentColor = MeshTheme.colors.onErrorContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MeshTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MeshTheme.colors.onErrorContainer,
            )
            Spacer(modifier = Modifier.width(MeshTheme.spacing.sm))
            Text(
                text = text,
                color = MeshTheme.colors.onErrorContainer,
            )
        }
    }
}

// Cut by code point, not by Char, so an emoji at the cut is not split in half.
internal fun undeliveredPreview(
    text: String,
    maxCodePoints: Int = 40,
): String =
    if (text.codePointCount(0, text.length) <= maxCodePoints) {
        text
    } else {
        text.substring(0, text.offsetByCodePoints(0, maxCodePoints)) + "…"
    }

@Composable
fun UserStatusBar(
    userName: String,
    isOnline: Boolean,
    userAddress: String
){
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MeshTheme.spacing.sm),
        colors = CardDefaults.cardColors(
            containerColor = if (isOnline)
                MeshTheme.colors.primaryContainer
            else
                MeshTheme.colors.surfaceVariant,
            contentColor = if (isOnline)
                MeshTheme.colors.onPrimaryContainer
            else
                MeshTheme.colors.onSurfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MeshTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            //User avatar/icon
            // MeshAvatar also removes a latent crash: the old code called
            // userName.first(), which throws on an empty name. The component falls back
            // to "?" instead.
            MeshAvatar(
                name = userName,
                size = MeshAvatarSize.Sm,
                isOnline = isOnline,
                showStatusDot = true
            )

            Spacer(modifier = Modifier.width(MeshTheme.spacing.md))

            //User name and status
            Column {
                Text(
                    text = userName,
                    style = MeshTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    // Marked as a heading so TalkBack's "navigate by heading" gesture can
                    // jump straight here. Without any headings in the app, the only way
                    // to move around a screen was to swipe through every element in turn.
                    // SC 1.3.1 (Info and Relationships).
                    modifier = Modifier.semantics { heading() }
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // The separate inline status dot that used to sit here is gone: the
                    // avatar above now carries the status dot, and two dots 20dp apart
                    // driven by one boolean is the same duplicate-indicator bug as the
                    // twice-drawn unread badge in ConversationsHomeScreen. The word
                    // "Online"/"Offline" still carries the state, and carries it to
                    // screen readers too, which a coloured circle never did.
                    Text(
                        text = if (isOnline) "Online" else "Offline",
                        style = MeshTheme.typography.bodySmall,
                        color = MeshTheme.colors.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.width(MeshTheme.spacing.md))

                    // IP address
                    Text(
                        text = userAddress,
                        style = MeshTheme.typography.labelSmall,
                        color = MeshTheme.colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun DisplayAllMessages(uiState: ChatScreenModel, onClickButton: () -> Unit) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val copyLabel = stringResource(R.string.copy_message)
    val optionsLabel = stringResource(R.string.message_options)

    //track if messages are showing:
    val hasMessages = uiState.allChatMessages.isNotEmpty()

    val listState = rememberLazyListState()
    val messageCount = uiState.allChatMessages.size
    var openedAtNewest by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(messageCount) {
        if (messageCount == 0) return@LaunchedEffect
        val lastIndex = messageCount - 1
        val newestIsMine = uiState.allChatMessages[lastIndex].sender == "Me"
        when {
            // First load: jump, do not animate through the whole history.
            !openedAtNewest -> {
                listState.scrollToItem(lastIndex)
                openedAtNewest = true
            }
            // My own message, or I was already reading the newest: follow it.
            newestIsMine || listState.isNearEnd() -> listState.animateScrollToItem(lastIndex)
            // Otherwise I am reading history. Leave the list alone.
        }
    }

    // A list that gets shorter (keyboard, a taller input, a banner) keeps its top row
    // and loses rows off the bottom, which hides the newest message. Go back to it.
    LaunchedEffect(listState) {
        var previousHeight = 0
        snapshotFlow { listState.layoutInfo.viewportSize.height }.collect { height ->
            val shrank = height < previousHeight
            previousHeight = height
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (shrank && lastIndex >= 0) listState.animateScrollToItem(lastIndex)
        }
    }

    LazyColumn(state = listState) {
        if (!hasMessages) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(MeshTheme.spacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No messages yet. Start a conversation!",
                        modifier = Modifier.padding(MeshTheme.spacing.md),
                        style = MeshTheme.typography.bodyLarge
                    )
                    if (uiState.offlineWarning != null) {
                        Text(
                            text = stringResource(R.string.chat_peer_offline_hint),
                            modifier = Modifier.padding(horizontal = MeshTheme.spacing.md),
                            style = MeshTheme.typography.bodyMedium,
                            color = MeshTheme.colors.error
                        )
                    }
                }
            }
        }

        items(
            items = uiState.allChatMessages
        ){ chatMessage ->
            Timber.tag("ChatDebug").d("Rendering message: ${chatMessage.content}")
            val sender: String = if (chatMessage.sender == "Me") {
                "Me"
            } else {
                val ipStr = uiState.virtualAddress.hostAddress
                val user = runBlocking {
                    GlobalApp.GlobalUserRepo.userRepository.getUserByIp(ipStr)
                }
                user?.name ?: chatMessage.sender
            }

            val sentBySelf = chatMessage.sender == "Me"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (sentBySelf) Arrangement.End else Arrangement.Start
            ) {
                MessageBubble(
                    chatMessage = chatMessage,
                    sentBySelf = sentBySelf,
                    messageContent = {
                        Text(
                            text = chatMessage.content,
                            // was textSize = 15, which sat between bodyMedium (14) and
                            // bodyLarge (16). Message content is body text at the reading
                            // size, so bodyLarge. Plain Text rather than BasicText, so
                            // the colour comes from the bubble's onBubble* content token.
                            style = MeshTheme.typography.bodyLarge
                        )
                    },
                    sender = sender,
                    modifier = Modifier,
                    onCopy = {
                        clipboardManager.setText(AnnotatedString(chatMessage.content))
                        Toast.makeText(context, "Text copied to clipboard!", Toast.LENGTH_SHORT)
                            .show()
                    },
                    copyLabel = copyLabel,
                    optionsLabel = optionsLabel
                )
            }
        }
    }
}

// True when the last row, or the one before it, is on screen.
private fun LazyListState.isNearEnd(): Boolean {
    val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return true
    return lastVisible >= layoutInfo.totalItemsCount - 2
}

@OptIn(ExperimentalFoundationApi::class) // combinedClickable
@Composable
fun MessageBubble(
    chatMessage: Message,
    sentBySelf: Boolean,
    messageContent: @Composable () -> Unit,
    sender: String,
    modifier: Modifier,
    // Null keeps the bubble inert (previews, tests). When set, a tap opens a small menu
    // with Copy and a long press copies straight away.
    onCopy: (() -> Unit)? = null,
    copyLabel: String = "Copy",
    optionsLabel: String = "Message options"
){
    var menuOpen by remember { mutableStateOf(false) }
    ElevatedCard(
        // The old hardcoded cyan, with no content colour, measured about 1.9:1 in dark. Both
        // sides now use a paired container/content token, so the text colour can no
        // longer drift away from whatever the bubble is sitting on.
        colors = CardDefaults.cardColors(
            containerColor = if (sentBySelf) MeshTheme.mesh.bubbleSent
            else MeshTheme.mesh.bubbleReceived,
            contentColor = if (sentBySelf) MeshTheme.mesh.onBubbleSent
            else MeshTheme.mesh.onBubbleReceived
        ),
        shape = MeshTheme.shapes.medium,
        elevation = CardDefaults.elevatedCardElevation(
            defaultElevation = MeshTheme.elevation.level1
        ),
        modifier = modifier
            .padding(MeshTheme.spacing.sm)
            .widthIn(max = MeshTheme.size.bubbleMaxWidth)
            // One focus stop per message instead of four. Unmerged, TalkBack stopped
            // separately on the sender, the body, the attachment name and the timestamp,
            // so reading a short conversation meant four swipes per message and the
            // timestamp arrived detached from the message it belonged to. Merged, the
            // bubble announces as "Ana, see you at six, 14:30". SC 1.3.1.
            .semantics(mergeDescendants = true) { }
    ) {
      Box {
        Column(
            modifier = Modifier
                .then(
                    if (onCopy == null) Modifier
                    else Modifier
                        // Copy used to be long-press only, which shut out anyone who
                        // cannot hold a steady press. A tap now opens a menu with a
                        // visible Copy item, and long press still copies directly for
                        // people who know it. Opening a menu by accident is harmless, so
                        // a stray tap while scrolling costs nothing. Inside the card, so
                        // the ripple is clipped to the bubble's shape. SC 2.1.1.
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction(copyLabel) {
                                    onCopy()
                                    true
                                }
                            )
                        }
                        .combinedClickable(
                            onClickLabel = optionsLabel,
                            onClick = { menuOpen = true },
                            onLongClick = onCopy
                        )
                )
                .padding(MeshTheme.spacing.xs)
        ) {
            Text(
                text = sender,
                style = MeshTheme.typography.labelMedium
            )

            messageContent()
            //ONLY SHOW FILE ATTACHMENT IF PRESENT
            if (chatMessage.file != null) {
                Spacer(modifier = Modifier.height(MeshTheme.spacing.xs))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MeshTheme.colors.surfaceVariant.copy(alpha = 0.3f),
                            MeshTheme.shapes.extraSmall
                        )
                        .padding(MeshTheme.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AttachFile,
                        contentDescription = "File",
                        // iconXs, not iconLg. The checklist says "the 32dp attachment
                        // icon" but the literal in this file was 16dp, and page 05 defines
                        // iconXs as exactly "attachment icon inside a message bubble".
                        modifier = Modifier.size(MeshTheme.size.iconXs)
                    )
                    Spacer(modifier = Modifier.width(MeshTheme.spacing.xs))
                    Text(
                        text = chatMessage.file.toString(),
                        style = MeshTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // Adding timestamp to bottom right of message bubble
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = SimpleDateFormat("HH:mm").format(Date(chatMessage.dateReceived)),
                    style = MeshTheme.typography.labelSmall
                )
            }
        }
        if (onCopy != null) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(copyLabel) },
                    onClick = {
                        menuOpen = false
                        onCopy()
                    }
                )
            }
        }
      }
    }
}
