package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.models.Conversation
import com.example.data.models.DirectoryUser
import com.example.data.models.UiState
import com.example.ui.components.NexusGlassCard
import com.example.ui.components.SkeletonLoaderRow
import com.example.ui.components.UserAvatarCircle
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    currentUserId: String,
    conversationsState: UiState<List<Conversation>>,
    peersState: UiState<List<DirectoryUser>>,
    onOpenConversation: (Conversation) -> Unit,
    onStartDirectChat: (DirectoryUser) -> Unit,
    onCreateGroupChat: (String, List<DirectoryUser>) -> Unit,
    onTogglePin: (Conversation) -> Unit,
    onToggleArchive: (Conversation) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ACTIVE") }
    var showNewChatDialog by remember { mutableStateOf(false) }
    var showNewGroupDialog by remember { mutableStateOf(false) }
    var convOptionsTarget by remember { mutableStateOf<Conversation?>(null) }

    val peers = (peersState as? UiState.Success)?.data.orEmpty()
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Search encrypted chats") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showNewGroupDialog = true }) {
                    Icon(Icons.Filled.GroupAdd, contentDescription = "New Group Chat", tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = filter == "ACTIVE", onClick = { filter = "ACTIVE" }, label = { Text("Inbox") })
                FilterChip(selected = filter == "UNREAD", onClick = { filter = "UNREAD" }, label = { Text("Unread") })
                FilterChip(selected = filter == "ARCHIVED", onClick = { filter = "ARCHIVED" }, label = { Text("Archived") })
            }
            Spacer(Modifier.height(8.dp))

            when (conversationsState) {
                is UiState.Loading -> {
                    Column { repeat(4) { SkeletonLoaderRow() } }
                }
                is UiState.Error -> {
                    NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(conversationsState.message, color = MaterialTheme.colorScheme.error)
                    }
                }
                is UiState.Success -> {
                    val list = remember(conversationsState.data, filter, search, currentUserId) {
                        conversationsState.data
                            .filter { conv ->
                                val archived = conv.archivedByUids.contains(currentUserId)
                                when (filter) {
                                    "ARCHIVED" -> archived
                                    "UNREAD" -> !archived && (conv.unreadCounts[currentUserId] ?: 0L) > 0L
                                    else -> !archived
                                }
                            }
                            .filter { conv ->
                                if (search.isBlank()) true
                                else conversationDisplayTitle(conv, currentUserId).contains(search, true) ||
                                    conv.lastMessageText.contains(search, true)
                            }
                            .sortedWith(
                                compareByDescending<Conversation> { it.pinnedByUids.contains(currentUserId) }
                                    .thenByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                            )
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (list.isEmpty()) {
                            item {
                                NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text("No conversations here yet. Tap the chat button to message any Nexus Connect user with end-to-end encryption.")
                                }
                            }
                        } else {
                            items(list, key = { it.id }) { conv ->
                                val title = conversationDisplayTitle(conv, currentUserId)
                                val unread = conv.unreadCounts[currentUserId] ?: 0L
                                val pinned = conv.pinnedByUids.contains(currentUserId)
                                val othersTyping = conv.typingUids.any { it != currentUserId }
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = { onOpenConversation(conv) },
                                            onLongClick = { convOptionsTarget = conv }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        UserAvatarCircle(title, null, size = 48.dp, online = conv.conversationType == "DIRECT")
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = title,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Icon(Icons.Filled.Lock, contentDescription = "E2EE", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                                if (pinned) {
                                                    Spacer(Modifier.width(4.dp))
                                                    Icon(Icons.Filled.PushPin, contentDescription = "Pinned", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                                }
                                            }
                                            Text(
                                                text = if (othersTyping) "Typing..." else conv.lastMessageText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (othersTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            val ts = conv.updatedAt?.toDate()
                                            if (ts != null) {
                                                Text(timeFmt.format(ts), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (unread > 0L) {
                                                Spacer(Modifier.height(4.dp))
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primary
                                                ) {
                                                    Text(
                                                        text = unread.toString(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showNewChatDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp).testTag("new_chat_fab")
        ) {
            Icon(Icons.Filled.Chat, contentDescription = "Start New Chat")
        }
    }

    if (showNewChatDialog) {
        AlertDialog(
            onDismissRequest = { showNewChatDialog = false },
            title = { Text("Start Encrypted Chat") },
            text = {
                if (peers.isEmpty()) {
                    Text("No other discoverable Nexus users found yet. Invite friends to sign in with Google!")
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(peers, key = { it.userId }) { peer ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth().combinedClickable(onClick = {
                                    onStartDirectChat(peer)
                                    showNewChatDialog = false
                                })
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    UserAvatarCircle(peer.displayName, peer.photoUrl, size = 38.dp, online = peer.onlineVisible)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(peer.displayName, style = MaterialTheme.typography.titleMedium)
                                        Text(peer.handle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNewChatDialog = false }) { Text("Close") }
            }
        )
    }

    if (showNewGroupDialog) {
        var groupTitle by remember { mutableStateOf("") }
        val selected = remember { mutableStateListOf<DirectoryUser>() }
        AlertDialog(
            onDismissRequest = { showNewGroupDialog = false },
            title = { Text("Create Group Chat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = groupTitle,
                        onValueChange = { groupTitle = it },
                        label = { Text("Group Name") },
                        singleLine = true
                    )
                    LazyColumn(modifier = Modifier.height(180.dp)) {
                        items(peers, key = { "grp_${it.userId}" }) { peer ->
                            val checked = selected.any { it.userId == peer.userId }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { c ->
                                        if (c) selected.add(peer) else selected.removeAll { it.userId == peer.userId }
                                    }
                                )
                                Text(peer.displayName)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateGroupChat(groupTitle, selected.toList())
                        showNewGroupDialog = false
                    },
                    enabled = groupTitle.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewGroupDialog = false }) { Text("Cancel") }
            }
        )
    }

    convOptionsTarget?.let { conv ->
        val pinned = conv.pinnedByUids.contains(currentUserId)
        val archived = conv.archivedByUids.contains(currentUserId)
        AlertDialog(
            onDismissRequest = { convOptionsTarget = null },
            title = { Text(conversationDisplayTitle(conv, currentUserId)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onTogglePin(conv); convOptionsTarget = null }) {
                        Icon(Icons.Filled.PushPin, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (pinned) "Unpin Conversation" else "Pin Conversation")
                    }
                    TextButton(onClick = { onToggleArchive(conv); convOptionsTarget = null }) {
                        Icon(Icons.Filled.Archive, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (archived) "Unarchive Chat" else "Archive Chat")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { convOptionsTarget = null }) { Text("Done") }
            }
        )
    }
}

fun conversationDisplayTitle(conv: Conversation, currentUserId: String): String {
    if (conv.conversationType == "GROUP" && conv.title.isNotBlank()) return conv.title
    val otherUid = conv.memberUids.firstOrNull { it != currentUserId } ?: currentUserId
    return conv.memberNames[otherUid]?.ifBlank { "Nexus Contact" } ?: "Nexus Contact"
}
