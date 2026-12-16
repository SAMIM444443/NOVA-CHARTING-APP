package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.models.ChatMessage
import com.example.data.models.Conversation
import com.example.data.models.DeviceContact
import com.example.data.models.PresenceState
import com.example.data.models.UiState
import com.example.media.NexusSoundEffects
import com.example.media.VoiceNoteHelper
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.UserAvatarCircle
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatThreadScreen(
    conversation: Conversation,
    currentUserId: String,
    messagesFlow: Flow<UiState<List<ChatMessage>>>,
    peerPresenceFlow: Flow<PresenceState>?,
    allConversations: List<Conversation>,
    deviceContacts: List<DeviceContact>,
    onBack: () -> Unit,
    onSendText: (text: String, replyToId: String?, replyPreview: String?) -> Unit,
    onUploadMedia: (uri: Uri, messageType: String, folder: String, fileName: String, durationMs: Long?) -> Unit,
    onShareContact: (DeviceContact) -> Unit,
    onEditMessage: (messageId: String, newText: String) -> Unit,
    onDeleteMessage: (messageId: String) -> Unit,
    onReactMessage: (ChatMessage, String) -> Unit,
    onForwardMessage: (Conversation, ChatMessage) -> Unit,
    onMarkRead: (List<ChatMessage>) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onStartAudioCall: () -> Unit,
    onStartVideoCall: () -> Unit,
    onBlockPeer: () -> Unit,
    onReportPeer: (String) -> Unit,
    typingSoundsEnabled: Boolean = true,
    soundEffectsEnabled: Boolean = true
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val voiceHelper = remember(context) { VoiceNoteHelper(context) }
    val messagesState by messagesFlow.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val peerPresence by (peerPresenceFlow?.collectAsStateWithLifecycle(initialValue = PresenceState())
        ?: remember { mutableStateOf(PresenceState()) })

    var input by remember { mutableStateOf("") }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showContactPicker by remember { mutableStateOf(false) }
    var replyTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var actionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var editTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var forwardTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var showReportDialog by remember { mutableStateOf(false) }

    var isRecording by remember { mutableStateOf(false) }
    var recAmplitude by remember { mutableFloatStateOf(0.1f) }

    val photoVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: ""
            val isVid = mime.startsWith("video")
            NexusSoundEffects.playSendSound(soundEffectsEnabled)
            onUploadMedia(
                uri,
                if (isVid) "VIDEO" else "IMAGE",
                if (isVid) "videos" else "images",
                if (isVid) "video_${System.currentTimeMillis()}.mp4" else "photo_${System.currentTimeMillis()}.jpg",
                null
            )
        }
    }

    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            NexusSoundEffects.playSendSound(soundEffectsEnabled)
            onUploadMedia(uri, "DOCUMENT", "docs", "document_${System.currentTimeMillis()}.pdf", null)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && voiceHelper.startRecording()) {
            NexusSoundEffects.playVoiceCue(isStart = true, enabled = soundEffectsEnabled)
            isRecording = true
        }
    }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            recAmplitude = voiceHelper.getAmplitudeNormalized()
            delay(120)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceHelper.stopPlayback()
            onTypingChanged(false)
        }
    }

    val title = conversationDisplayTitle(conversation, currentUserId)
    val othersTyping = conversation.typingUids.any { it != currentUserId }
    val subtitle = when {
        othersTyping -> "typing..."
        conversation.conversationType == "GROUP" -> "${conversation.memberUids.size} members • E2EE"
        peerPresence.online -> "Online • E2EE"
        peerPresence.lastSeenMillis > 0L -> "Last seen ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(peerPresence.lastSeenMillis))}"
        else -> "End-to-End Encrypted"
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
        topBar = {
            Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        UserAvatarCircle(title, null, size = 40.dp, online = peerPresence.online)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onStartAudioCall, modifier = Modifier.testTag("chat_audio_call_btn")) {
                            Icon(Icons.Filled.Call, contentDescription = "WebRTC Audio Call", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onStartVideoCall, modifier = Modifier.testTag("chat_video_call_btn")) {
                            Icon(Icons.Filled.Videocam, contentDescription = "WebRTC Video Call", tint = MaterialTheme.colorScheme.primary)
                        }
                        Box {
                            IconButton(onClick = { showMoreMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Chat Options")
                            }
                            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Search messages") },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                    onClick = { showSearchBar = !showSearchBar; showMoreMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Report user") },
                                    onClick = { showReportDialog = true; showMoreMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Block user") },
                                    onClick = { onBlockPeer(); showMoreMenu = false }
                                )
                            }
                        }
                    }
                    AnimatedVisibility(visible = showSearchBar) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search in conversation") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = { searchQuery = ""; showSearchBar = false }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Close search")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        },
        bottomBar = {
            Surface(tonalElevation = 6.dp, color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                    AnimatedVisibility(visible = replyTarget != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Replying to: ${replyTarget?.text?.take(60) ?: ""}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { replyTarget = null }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Filled.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    if (isRecording) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AudioWaveformVisualizer(recAmplitude, true, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = {
                                    isRecording = false
                                    NexusSoundEffects.playVoiceCue(isStart = false, enabled = soundEffectsEnabled)
                                    voiceHelper.stopRecording()?.let { (uri, dur) ->
                                        NexusSoundEffects.playSendSound(soundEffectsEnabled)
                                        onUploadMedia(uri, "VOICE", "voice", "voice_${System.currentTimeMillis()}.m4a", dur)
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = "Stop & Send Voice", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                IconButton(onClick = { showAttachMenu = true }) {
                                    Icon(Icons.Filled.AttachFile, contentDescription = "Attach")
                                }
                                DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Photo or Video") },
                                        leadingIcon = { Icon(Icons.Filled.Photo, contentDescription = null) },
                                        onClick = {
                                            showAttachMenu = false
                                            photoVideoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Document") },
                                        leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                                        onClick = {
                                            showAttachMenu = false
                                            documentPicker.launch(arrayOf("*/*"))
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Share Contact") },
                                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                                        onClick = {
                                            showAttachMenu = false
                                            showContactPicker = true
                                        }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = input,
                                onValueChange = {
                                    if (it != input) {
                                        NexusSoundEffects.playTypingClick(typingSoundsEnabled)
                                    }
                                    input = it
                                    onTypingChanged(it.isNotBlank())
                                },
                                placeholder = { Text("Encrypted message") },
                                shape = RoundedCornerShape(24.dp),
                                maxLines = 4,
                                modifier = Modifier.weight(1f).testTag("chat_message_input")
                            )
                            Spacer(Modifier.width(6.dp))
                            if (input.isBlank()) {
                                IconButton(
                                    onClick = {
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                            if (voiceHelper.startRecording()) {
                                                NexusSoundEffects.playVoiceCue(isStart = true, enabled = soundEffectsEnabled)
                                                isRecording = true
                                            }
                                        } else {
                                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                ) {
                                    Icon(Icons.Filled.Mic, contentDescription = "Record Voice Message", tint = MaterialTheme.colorScheme.onPrimary)
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        NexusSoundEffects.playSendSound(soundEffectsEnabled)
                                        onSendText(input.trim(), replyTarget?.id, replyTarget?.text?.take(80))
                                        input = ""
                                        replyTarget = null
                                        onTypingChanged(false)
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .testTag("chat_send_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = MaterialTheme.colorScheme.onPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        when (val state = messagesState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    Text("Decrypting messages...")
                }
            }
            is UiState.Error -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    Text(state.message, color = MaterialTheme.colorScheme.error)
                }
            }
            is UiState.Success -> {
                var lastMessageId by remember(conversation.id) { mutableStateOf<String?>(null) }
                var seededMessages by remember(conversation.id) { mutableStateOf(false) }
                LaunchedEffect(state.data.size, state.data.lastOrNull()?.id) {
                    val newest = state.data.lastOrNull()
                    if (!seededMessages) {
                        lastMessageId = newest?.id
                        seededMessages = true
                    } else if (newest != null && newest.id != lastMessageId) {
                        lastMessageId = newest.id
                        if (newest.senderId != currentUserId) {
                            NexusSoundEffects.playReceiveSound(soundEffectsEnabled)
                        }
                    }
                    onMarkRead(state.data)
                }
                val filtered = remember(state.data, searchQuery) {
                    if (searchQuery.isBlank()) state.data
                    else state.data.filter { it.text.contains(searchQuery, true) }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { msg ->
                        val isMine = msg.senderId == currentUserId
                        MessageBubble(
                            msg = msg,
                            isMine = isMine,
                            onPlayVoice = { url -> voiceHelper.playUrl(url) {} },
                            onOpenMedia = { url ->
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                } catch (_: Exception) {
                                }
                            },
                            onLongPress = { actionTarget = msg }
                        )
                    }
                }
            }
        }
    }

    actionTarget?.let { msg ->
        val isMine = msg.senderId == currentUserId
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text("Message Options") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                        listOf("👍", "❤️", "😂", "🔥", "👏").forEach { emoji ->
                            TextButton(onClick = { onReactMessage(msg, emoji); actionTarget = null }) {
                                Text(emoji, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                    TextButton(onClick = { replyTarget = msg; actionTarget = null }) { Text("Reply") }
                    TextButton(onClick = { forwardTarget = msg; actionTarget = null }) { Text("Forward") }
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Message", msg.text))
                        actionTarget = null
                    }) { Text("Copy Text") }
                    if (isMine && !msg.deletedForAll && msg.messageType == "TEXT") {
                        TextButton(onClick = { editTarget = msg; actionTarget = null }) { Text("Edit Message") }
                    }
                    if (isMine && !msg.deletedForAll) {
                        TextButton(onClick = { onDeleteMessage(msg.id); actionTarget = null }) {
                            Text("Delete for Everyone", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTarget = null }) { Text("Close") }
            }
        )
    }

    editTarget?.let { msg ->
        var newText by remember(msg) { mutableStateOf(msg.text) }
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("Edit Message") },
            text = { OutlinedTextField(value = newText, onValueChange = { newText = it }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = { onEditMessage(msg.id, newText); editTarget = null }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editTarget = null }) { Text("Cancel") } }
        )
    }

    forwardTarget?.let { msg ->
        AlertDialog(
            onDismissRequest = { forwardTarget = null },
            title = { Text("Forward to Chat") },
            text = {
                LazyColumn(modifier = Modifier.height(220.dp)) {
                    items(allConversations, key = { "fwd_${it.id}" }) { conv ->
                        TextButton(onClick = { onForwardMessage(conv, msg); forwardTarget = null }) {
                            Text(conversationDisplayTitle(conv, currentUserId))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { forwardTarget = null }) { Text("Cancel") } }
        )
    }

    if (showContactPicker) {
        AlertDialog(
            onDismissRequest = { showContactPicker = false },
            title = { Text("Share Device Contact") },
            text = {
                LazyColumn(modifier = Modifier.height(240.dp)) {
                    items(deviceContacts.take(30), key = { "share_${it.id}" }) { c ->
                        TextButton(onClick = {
                            NexusSoundEffects.playSendSound(soundEffectsEnabled)
                            onShareContact(c)
                            showContactPicker = false
                        }) {
                            Text("${c.displayName} (${c.primaryPhone})")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showContactPicker = false }) { Text("Close") } }
        )
    }

    if (showReportDialog) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Report Conversation") },
            text = {
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason") })
            },
            confirmButton = {
                Button(onClick = { onReportPeer(reason.ifBlank { "Abuse / Spam" }); showReportDialog = false }) { Text("Submit") }
            },
            dismissButton = { TextButton(onClick = { showReportDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    msg: ChatMessage,
    isMine: Boolean,
    onPlayVoice: (String) -> Unit,
    onOpenMedia: (String) -> Unit,
    onLongPress: () -> Unit
) {
    val bg = if (isMine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val fg = if (isMine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isMine) 18.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 18.dp
            ),
            color = bg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
                .widthIn(max = 300.dp)
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isMine) {
                    Text(msg.senderName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (msg.forwarded) {
                    Text("Forwarded", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (msg.replyToPreview.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.35f)
                    ) {
                        Text(
                            msg.replyToPreview,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(6.dp)
                        )
                    }
                }

                when (msg.messageType) {
                    "IMAGE" -> {
                        if (msg.mediaUrl.isNotBlank()) {
                            AsyncImage(
                                model = msg.mediaUrl,
                                contentDescription = "Shared photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .combinedClickable(onClick = { onOpenMedia(msg.mediaUrl) }, onLongClick = onLongPress)
                            )
                        }
                    }
                    "VOICE" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { if (msg.mediaUrl.isNotBlank()) onPlayVoice(msg.mediaUrl) }) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Play voice note", tint = MaterialTheme.colorScheme.primary)
                            }
                            Text("Voice Note • ${msg.mediaDurationMs / 1000L}s", color = fg)
                        }
                    }
                    "VIDEO", "DOCUMENT" -> {
                        TextButton(onClick = { if (msg.mediaUrl.isNotBlank()) onOpenMedia(msg.mediaUrl) }) {
                            Icon(Icons.Filled.Description, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(msg.mediaName.ifBlank { msg.messageType })
                        }
                    }
                    else -> {
                        Text(msg.text, style = MaterialTheme.typography.bodyLarge, color = fg)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    if (msg.encrypted) {
                        Icon(Icons.Filled.Lock, contentDescription = "E2EE", modifier = Modifier.size(11.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                    }
                    if (msg.edited) {
                        Text("edited • ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val ts = msg.createdAt?.toDate()
                    if (ts != null) {
                        Text(fmt.format(ts), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMono)
                    }
                    if (isMine) {
                        Spacer(Modifier.width(4.dp))
                        val isRead = msg.readByUids.size > 1
                        Icon(
                            Icons.Filled.DoneAll,
                            contentDescription = if (isRead) "Read" else "Sent",
                            modifier = Modifier.size(14.dp),
                            tint = if (isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        if (msg.reactions.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Text(
                    text = msg.reactions.values.joinToString(" "),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}
