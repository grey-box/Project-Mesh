// app/src/main/java/com/greybox/projectmesh/messaging/ui/screens/ChatScreen.kt

package com.greybox.projectmesh.messaging.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SignalWifiOff
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.greybox.projectmesh.ViewModelFactory
import com.greybox.projectmesh.components.MeshAvatar
import com.greybox.projectmesh.components.MeshAvatarSize
import com.greybox.projectmesh.components.MeshScreenScaffold
import com.greybox.projectmesh.messaging.data.entities.Message
import com.greybox.projectmesh.messaging.ui.viewmodels.ChatScreenViewModel
import com.greybox.projectmesh.server.AppServer
import com.greybox.projectmesh.ui.theme.MeshTheme
import com.greybox.projectmesh.views.TransferProgress
import com.greybox.projectmesh.views.autoConvertByte
import com.greybox.projectmesh.views.openReceivedFile
import com.greybox.projectmesh.views.transferStatusLabel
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
import androidx.compose.ui.text.font.FontWeight
import com.greybox.projectmesh.R
import org.kodein.di.compose.localDI
import java.net.InetAddress
import android.text.format.DateFormat
import androidx.compose.ui.semantics.text
import java.net.URI
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization

@Composable
fun ChatScreen(
    virtualAddress: InetAddress,
    onBackClick: () -> Unit,
    conversationId: String? = null,
    userName: String? = null,
    viewModel: ChatScreenViewModel =
        viewModel(
            factory =
                ViewModelFactory(
                    di = localDI(),
                    owner = LocalSavedStateRegistryOwner.current,
                    vmFactory = { di, savedStateHandle ->
                        ChatScreenViewModel(di, savedStateHandle, virtualAddress, conversationId)
                    },
                    defaultArgs = null,
                ),
        ),
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val pickFileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri?.let { viewModel.onFilePicked(it) { name -> context.getString(R.string.chat_file_sent, name) } }
        }
    var textMessage by rememberSaveable { mutableStateOf("") }

    val scrollState = rememberScrollState()

    // The input row is the Scaffold's bottomBar rather than a Box overlay with a
    // bottom-padding spacer underneath the message list. That 72dp was never
    // nav-bar clearance — it was reserving room for this row, and it was a guess: the
    // TextField grows to five lines, so a tall input used to ride up over the last
    // message. As a bottomBar the Scaffold measures the row and insets the content by
    // its real height, whatever that turns out to be.
    MeshScreenScaffold(
        topBar = {
            ChatTopBar(
                userName = userName ?: uiState.peerName ?: stringResource(R.string.chat_unknown_user),
                isOnline = uiState.isPeerOnline,
                userAddress = virtualAddress.hostAddress,
                onBackClick = onBackClick,
            )
        },
        bottomBar = {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(MeshTheme.spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(MeshTheme.spacing.sm),
                // Bottom, so the buttons stay on the last line when the TextField grows
                // instead of floating in the middle of it.
                verticalAlignment = Alignment.Bottom,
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
                    enabled = uiState.isPeerOnline, // nothing can be sent while the peer is offline
                    onClick = { pickFileLauncher.launch("*/*") }
                ) {
                    Icon(
                        imageVector = Icons.Default.AttachFile,
                        contentDescription = stringResource(R.string.chat_attach_file)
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
                    placeholder = { Text(stringResource(R.string.chat_message_hint)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    enabled = uiState.isPeerOnline // disable text input when user is offline
                )
                // An icon, not the word: it cannot split at 200% text the way "Se / nd"
                // did, and the label still reaches TalkBack. Disabled while blank, so it
                // never looks tappable and then does nothing.
                FilledIconButton(
                    onClick = {
                        viewModel.sendChatMessage(textMessage.trimEnd())
                        textMessage = ""
                    },
                    modifier = Modifier.size(MeshTheme.size.touchTargetMin),
                    enabled = uiState.isPeerOnline && textMessage.isNotBlank(),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.chat_send),
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Show device status indicator
            if (!uiState.isPeerOnline) {
                ChatErrorBanner(
                    icon = Icons.Default.SignalWifiOff,
                    text = stringResource(R.string.chat_peer_offline_banner),
                )
            }

            DisplayAllMessages(
                messages = uiState.messages,
                peerName = uiState.peerName,
                showOfflineHint = !uiState.isPeerOnline,
                undelivered = uiState.undelivered,
                incomingFiles = uiState.incomingFiles,
                sentFiles = uiState.sentFiles,
                onAcceptFile = viewModel::onAcceptFile,
                onDeclineFile = viewModel::onDeclineFile,
            )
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

/**
 * A slim bar, as in other chat apps, in place of the large status card. A Row, not a
 * TopAppBar: TopAppBar has a fixed height, and two lines of text in it clip at large
 * font scales. This one grows with the text.
 */
@Composable
fun ChatTopBar(
    userName: String,
    isOnline: Boolean,
    userAddress: String,
    onBackClick: () -> Unit,
) {
    Surface(color = MeshTheme.colors.surface) {
        Column {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = MeshTheme.spacing.xs, top = MeshTheme.spacing.xs, bottom = MeshTheme.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Back is otherwise only the system gesture, which not every user finds. Larger
                // than the 48dp floor: at 48dp in the top corner it was hard to hit.
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.size(MeshTheme.size.topBarAction),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                    )
                }
                // MeshAvatar falls back to "?" on an empty name, where userName.first() threw.
                MeshAvatar(
                    name = userName,
                    size = MeshAvatarSize.Md,
                    isOnline = isOnline,
                    showStatusDot = true,
                )
                Spacer(modifier = Modifier.width(MeshTheme.spacing.sm))
                Column(modifier = Modifier.weight(1f).padding(end = MeshTheme.spacing.md)) {
                    Text(
                        text = userName,
                        style = MeshTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // A heading, so TalkBack's "navigate by heading" gesture can jump
                        // here. SC 1.3.1 (Info and Relationships).
                        modifier = Modifier.semantics { heading() },
                    )
                    // The word carries the online state for screen readers; the avatar's dot
                    // alone would not.
                    Text(
                        text = stringResource(if (isOnline) R.string.chat_status_online else R.string.chat_status_offline) +
                            " · " + userAddress,
                        style = MeshTheme.typography.bodySmall,
                        color = MeshTheme.colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
fun DisplayAllMessages(
    messages: List<Message>,
    peerName: String? = null,
    showOfflineHint: Boolean = false,
    undelivered: Set<Long> = emptySet(),
    incomingFiles: List<AppServer.IncomingTransferInfo> = emptyList(),
    sentFiles: Map<Long, AppServer.OutgoingTransferInfo> = emptyMap(),
    onAcceptFile: (AppServer.IncomingTransferInfo) -> Unit = {},
    onDeclineFile: (AppServer.IncomingTransferInfo) -> Unit = {},
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val copyLabel = stringResource(R.string.copy_message)
    val optionsLabel = stringResource(R.string.message_options)
    val copiedText = stringResource(R.string.chat_text_copied)
    val me = stringResource(R.string.chat_sender_me)

    val rows = remember(messages, incomingFiles) { chatRows(messages, ZoneId.systemDefault(), incomingFiles) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var openedAtNewest by rememberSaveable { mutableStateOf(false) }

    // Scroll targets are row indices, not message indices: date headers are rows too.
    LaunchedEffect(rows.size) {
        if (rows.isEmpty()) return@LaunchedEffect
        val lastRow = rows.lastIndex
        val newestIsMine = (rows.last() as? ChatRow.Bubble)?.message?.sender == "Me"
        when {
            // First load: jump, do not animate through the whole history.
            !openedAtNewest -> {
                listState.scrollToItem(lastRow)
                openedAtNewest = true
            }
            // My own message, or I was already reading the newest: follow it.
            newestIsMine || listState.isNearEnd() -> listState.animateScrollToItem(lastRow)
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

    val showJump by remember { derivedStateOf { !listState.isNearEnd() } }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            if (rows.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(MeshTheme.spacing.md),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.chat_empty),
                            modifier = Modifier.padding(MeshTheme.spacing.md),
                            style = MeshTheme.typography.bodyLarge,
                        )
                        if (showOfflineHint) {
                            Text(
                                text = stringResource(R.string.chat_peer_offline_hint),
                                modifier = Modifier.padding(horizontal = MeshTheme.spacing.md),
                                style = MeshTheme.typography.bodyMedium,
                                color = MeshTheme.colors.error,
                            )
                        }
                    }
                }
            }

            items(rows) { row ->
                when (row) {
                    is ChatRow.Day -> DayHeader(row.date)
                    is ChatRow.IncomingFile ->
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = MeshTheme.spacing.sm, end = MeshTheme.spacing.sm, top = MeshTheme.spacing.sm),
                        ) {
                            IncomingFileCard(
                                transfer = row.transfer,
                                onAccept = { onAcceptFile(row.transfer) },
                                onDecline = { onDeclineFile(row.transfer) },
                                onOpen = { openReceivedFile(context, row.transfer) },
                            )
                        }
                    is ChatRow.Bubble -> {
                        val chatMessage = row.message
                        val sentBySelf = chatMessage.sender == "Me"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                // Tight inside a run from one sender, a full gap between runs.
                                .padding(
                                    start = MeshTheme.spacing.sm,
                                    end = MeshTheme.spacing.sm,
                                    top = if (row.startsGroup) MeshTheme.spacing.sm else MeshTheme.spacing.xs / 2,
                                ),
                            horizontalArrangement = if (sentBySelf) Arrangement.End else Arrangement.Start,
                        ) {
                            MessageBubble(
                                chatMessage = chatMessage,
                                sentBySelf = sentBySelf,
                                messageContent = {
                                    Text(
                                        text = chatMessage.content,
                                        // Plain Text rather than BasicText, so the colour
                                        // comes from the bubble's onBubble* content token.
                                        style = MeshTheme.typography.bodyLarge,
                                    )
                                },
                                sender = if (sentBySelf) me else peerName ?: chatMessage.sender,
                                modifier = Modifier,
                                onCopy = {
                                    clipboardManager.setText(AnnotatedString(chatMessage.content))
                                    Toast.makeText(context, copiedText, Toast.LENGTH_SHORT).show()
                                },
                                copyLabel = copyLabel,
                                optionsLabel = optionsLabel,
                                endsGroup = row.endsGroup,
                                notDelivered = sentBySelf && chatMessage.dateReceived in undelivered,
                                fileStatus = if (sentBySelf) sentFiles[chatMessage.dateReceived]?.status else null,
                            )
                        }
                    }
                }
            }
        }

        // Shown whenever the newest message is off screen, so a message that arrives
        // while reading history (the list deliberately stays put) is one tap away.
        if (showJump) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(rows.lastIndex) } },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(MeshTheme.spacing.md),
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.chat_jump_to_newest),
                )
            }
        }
    }
}

@Composable
private fun DayHeader(date: LocalDate) {
    val today = LocalDate.now()
    val label = when (date) {
        today -> stringResource(R.string.chat_date_today)
        today.minusDays(1) -> stringResource(R.string.chat_date_yesterday)
        else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(LocalConfiguration.current.locales[0])
            .format(date)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MeshTheme.spacing.md, bottom = MeshTheme.spacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MeshTheme.typography.labelMedium,
            color = MeshTheme.colors.onSurfaceVariant,
            // A heading, so TalkBack's heading navigation can jump between days.
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** One row of the chat list: a day header, or a message with its place in a run. */
internal sealed interface ChatRow {
    data class Day(val date: LocalDate) : ChatRow

    /** A run is consecutive messages from one sender, on one day, a few minutes apart. */
    data class Bubble(val message: Message, val startsGroup: Boolean, val endsGroup: Boolean) : ChatRow

    /** A file the peer offered, placed by the time the offer arrived. */
    data class IncomingFile(
        val transfer: AppServer.IncomingTransferInfo,
    ) : ChatRow
}

private const val GROUP_GAP_MILLIS = 5 * 60 * 1000L

/**
 * Messages in display order with received files slotted in by arrival time, and a
 * [ChatRow.Day] before the first row of each day.
 */
internal fun chatRows(
    messages: List<Message>,
    zone: ZoneId,
    incomingFiles: List<AppServer.IncomingTransferInfo> = emptyList(),
): List<ChatRow> {
    fun dayOf(time: Long) = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
    fun Message.day() = dayOf(dateReceived)
    fun sameRun(a: Message, b: Message) =
        a.sender == b.sender && a.day() == b.day() && b.dateReceived - a.dateReceived <= GROUP_GAP_MILLIS

    val rows = mutableListOf<ChatRow>()
    var lastDay: LocalDate? = null

    fun dayHeader(time: Long) {
        val day = dayOf(time)
        if (day != lastDay) rows += ChatRow.Day(day)
        lastDay = day
    }
    val files = ArrayDeque(incomingFiles.sortedBy { it.requestReceivedTime })

    fun filesUpTo(time: Long) {
        while (files.isNotEmpty() && files.first().requestReceivedTime <= time) {
            val file = files.removeFirst()
            dayHeader(file.requestReceivedTime)
            rows += ChatRow.IncomingFile(file)
        }
    }

    messages.forEachIndexed { i, message ->
        val previous = messages.getOrNull(i - 1)
        val next = messages.getOrNull(i + 1)
        filesUpTo(message.dateReceived)
        dayHeader(message.dateReceived)
        rows += ChatRow.Bubble(
            message = message,
            startsGroup = previous == null || !sameRun(previous, message),
            endsGroup = next == null || !sameRun(message, next),
        )
    }
    filesUpTo(Long.MAX_VALUE)
    return rows
}

/** A file the peer offered: the decision while it waits, then its progress and result. */
@Composable
private fun IncomingFileCard(
    transfer: AppServer.IncomingTransferInfo,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onOpen: () -> Unit,
) {
    Card(
        colors =
            CardDefaults.cardColors(
                containerColor = MeshTheme.mesh.bubbleReceived,
                contentColor = MeshTheme.mesh.onBubbleReceived,
            ),
        shape = MeshTheme.shapes.large,
        modifier = Modifier.widthIn(max = MeshTheme.size.bubbleMaxWidth),
    ) {
        Column(
            modifier =
                Modifier
                    // Inside the card, so the ripple is clipped to its shape.
                    .then(
                        if (transfer.status == AppServer.Status.COMPLETED) {
                            Modifier.clickable(onClickLabel = stringResource(R.string.open), onClick = onOpen)
                        } else {
                            Modifier
                        },
                    ).padding(horizontal = MeshTheme.spacing.md, vertical = MeshTheme.spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AttachFile,
                    contentDescription = stringResource(R.string.chat_attachment),
                    modifier = Modifier.size(MeshTheme.size.iconXs),
                )
                Spacer(modifier = Modifier.width(MeshTheme.spacing.xs))
                Text(text = transfer.name, style = MeshTheme.typography.bodyLarge)
            }
            Text(
                text = transferStatusLabel(transfer.status) + " · " + autoConvertByte(transfer.size),
                style = MeshTheme.typography.bodySmall,
                // The status changes on its own once the download starts. SC 4.1.3.
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            TransferProgress(transfer.status, transfer.transferred, transfer.size)
            if (transfer.status == AppServer.Status.PENDING) {
                Row(
                    modifier = Modifier.padding(top = MeshTheme.spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(MeshTheme.spacing.sm),
                ) {
                    Button(onClick = onAccept) { Text(stringResource(R.string.accept)) }
                    OutlinedButton(onClick = onDecline) { Text(stringResource(R.string.decline)) }
                }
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
    copyLabel: String = stringResource(R.string.copy_message),
    optionsLabel: String = stringResource(R.string.message_options),
    // The last bubble of a run gets a small corner on the sender's side, like a tail.
    endsGroup: Boolean = true,
    notDelivered: Boolean = false,
    // Set on the message that announced a file I sent: where that transfer has got to.
    fileStatus: AppServer.Status? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        // The old hardcoded cyan, with no content colour, measured about 1.9:1 in dark. Both
        // sides now use a paired container/content token, so the text colour can no
        // longer drift away from whatever the bubble is sitting on.
        colors = CardDefaults.cardColors(
            containerColor = if (sentBySelf) MeshTheme.mesh.bubbleSent
            else MeshTheme.mesh.bubbleReceived,
            contentColor = if (sentBySelf) MeshTheme.mesh.onBubbleSent
            else MeshTheme.mesh.onBubbleReceived
        ),
        shape = when {
            !endsGroup -> MeshTheme.shapes.large
            sentBySelf -> MeshTheme.shapes.large.copy(bottomEnd = MeshTheme.shapes.extraSmall.bottomEnd)
            else -> MeshTheme.shapes.large.copy(bottomStart = MeshTheme.shapes.extraSmall.bottomStart)
        },
        modifier = modifier
            .widthIn(max = MeshTheme.size.bubbleMaxWidth)
            // One focus stop per message instead of four. Unmerged, TalkBack stopped
            // separately on the sender, the body, the attachment name and the timestamp,
            // so reading a short conversation meant four swipes per message and the
            // timestamp arrived detached from the message it belonged to. Merged, the
            // bubble announces as "Ana, see you at six, 14:30". SC 1.3.1.
            // The name is not drawn: every chat is one-to-one, so the side and colour
            // show who sent it. It stays first in what TalkBack reads, which the side
            // and colour cannot tell a screen reader user.
            // Only when inert: with onCopy the clickable content below is the merged
            // node and carries the sender, and a second one here would be a second stop.
            .then(
                if (onCopy != null) {
                    Modifier
                } else {
                    Modifier.semantics(mergeDescendants = true) { text = AnnotatedString(sender) }
                },
            ),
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
                                // clickable is its own merge boundary, so the card's
                                // sender text would be a separate stop without this.
                                text = AnnotatedString(sender)
                                customActions =
                                    listOf(
                                        CustomAccessibilityAction(copyLabel) {
                                            onCopy()
                                            true
                                        },
                                    )
                            }
                            .combinedClickable(
                                onClickLabel = optionsLabel,
                                onClick = { menuOpen = true },
                                onLongClick = onCopy
                            )
                    )
                    // Roomier than the old 4dp all round, which made bubbles look cramped.
                    .padding(horizontal = MeshTheme.spacing.md, vertical = MeshTheme.spacing.sm)
            ) {
                messageContent()
                //ONLY SHOW FILE ATTACHMENT IF PRESENT
                if (chatMessage.file != null) {
                    Spacer(modifier = Modifier.height(MeshTheme.spacing.xs))
                    Row(
                        modifier = Modifier
                            .background(
                                MeshTheme.colors.surfaceVariant.copy(alpha = 0.3f),
                                MeshTheme.shapes.extraSmall
                            )
                            .padding(MeshTheme.spacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AttachFile,
                            contentDescription = stringResource(R.string.chat_attachment),
                            // iconXs, not iconLg. The checklist says "the 32dp attachment
                            // icon" but the literal in this file was 16dp, and page 05 defines
                            // iconXs as exactly "attachment icon inside a message bubble".
                            modifier = Modifier.size(MeshTheme.size.iconXs)
                        )
                        Spacer(modifier = Modifier.width(MeshTheme.spacing.xs))
                        Text(
                            text = attachmentName(chatMessage.file) ?: stringResource(R.string.chat_attachment),
                            style = MeshTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // Adding timestamp to bottom right of message bubble
                // align, not a fillMaxWidth row: filling would stretch every bubble to the cap.
                Text(
                    // The phone's own 12/24-hour setting, not a fixed "HH:mm".
                    text = DateFormat.getTimeFormat(LocalContext.current).format(Date(chatMessage.dateReceived)),
                    style = MeshTheme.typography.labelSmall,
                    // Lighter, not smaller: 11sp is already the floor.
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.align(Alignment.End).padding(top = MeshTheme.spacing.xs),
                )
                if (fileStatus != null) {
                    Text(
                        text = transferStatusLabel(fileStatus),
                        style = MeshTheme.typography.labelSmall,
                        modifier =
                            Modifier
                                .align(Alignment.End)
                                // Changes when the peer accepts or declines. SC 4.1.3.
                                .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (notDelivered) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.End)
                            // Polite live region: a failed send is announced, as the
                            // banner it replaces was. SC 4.1.3.
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(MeshTheme.size.iconXs),
                        )
                        Spacer(modifier = Modifier.width(MeshTheme.spacing.xs))
                        Text(
                            text = stringResource(R.string.chat_not_delivered),
                            style = MeshTheme.typography.labelSmall,
                        )
                    }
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

/**
 * The last path segment of an attachment, or null when the URI has none (an opaque or
 * content URI from the other phone). The raw URI is never shown: it is meaningless here
 * and can carry the sender's storage path.
 */
internal fun attachmentName(file: URI?): String? =
    file?.path?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
