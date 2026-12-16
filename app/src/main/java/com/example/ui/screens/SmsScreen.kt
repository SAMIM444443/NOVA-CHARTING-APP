package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.models.SmsMessageItem
import com.example.data.models.SmsThread
import com.example.media.NexusSoundEffects
import com.example.telecom.PhoneController
import com.example.ui.components.NexusGlassCard
import com.example.ui.components.UserAvatarCircle
import com.example.ui.theme.JetBrainsMono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SmsScreen(
    threads: List<SmsThread>,
    activeMessages: List<SmsMessageItem>,
    isDefaultSms: Boolean,
    initialComposeNumber: String? = null,
    onClearInitialCompose: () -> Unit,
    onLoadMessages: (Long) -> Unit,
    onSendSms: (address: String, body: String, threadId: Long?) -> Unit,
    onDeleteThread: (Long) -> Unit,
    onReportSpam: (String, String, String) -> Unit,
    onRoleUpdated: () -> Unit,
    typingSoundsEnabled: Boolean = true,
    soundEffectsEnabled: Boolean = true
) {
    val context = LocalContext.current
    val phoneController = remember(context) { PhoneController(context) }
    var activeThread by remember { mutableStateOf<SmsThread?>(null) }
    var search by remember { mutableStateOf("") }
    var showCompose by remember { mutableStateOf(false) }
    var composeNumber by remember { mutableStateOf("") }
    var composeBody by remember { mutableStateOf("") }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        onRoleUpdated()
    }

    LaunchedEffect(initialComposeNumber) {
        if (!initialComposeNumber.isNullOrBlank()) {
            composeNumber = initialComposeNumber
            showCompose = true
            onClearInitialCompose()
        }
    }

    val currentThread = activeThread
    if (currentThread != null) {
        BackHandler { activeThread = null }
        LaunchedEffect(currentThread.threadId) {
            onLoadMessages(currentThread.threadId)
        }
        var replyText by remember { mutableStateOf("") }
        val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

        Column(modifier = Modifier.fillMaxSize()) {
            Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { activeThread = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to SMS Inbox")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(currentThread.contactName ?: currentThread.address, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.SimCard, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text("Carrier SMS (Unencrypted SIM Network)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = { onReportSpam(currentThread.address, "SPAM", "Reported from SMS") }) {
                        Icon(Icons.Filled.Flag, contentDescription = "Report Spam")
                    }
                    IconButton(onClick = { onDeleteThread(currentThread.threadId); activeThread = null }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete Thread")
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(activeMessages, key = { it.id }) { msg ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (msg.incoming) Alignment.Start else Alignment.End
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (msg.incoming) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.widthIn(max = 290.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(msg.body, style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.height(4.dp))
                                Text(fmt.format(Date(msg.dateMillis)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = {
                        if (it != replyText) NexusSoundEffects.playTypingClick(typingSoundsEnabled)
                        replyText = it
                    },
                    placeholder = { Text("Send Carrier SMS...") },
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (replyText.isNotBlank()) {
                            NexusSoundEffects.playSendSound(soundEffectsEnabled)
                            onSendSms(currentThread.address, replyText, currentThread.threadId)
                            replyText = ""
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send SMS", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (!isDefaultSms) {
                NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Carrier SMS Mode", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Set Nexus Connect as Default SMS app to store incoming & delete threads.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { phoneController.createRequestDefaultSmsIntent()?.let { roleLauncher.launch(it) } }) {
                            Text("Set Default")
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search carrier SMS inbox") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            val filtered = remember(threads, search) {
                if (search.isBlank()) threads
                else threads.filter {
                    it.address.contains(search, true) ||
                        (it.contactName?.contains(search, true) == true) ||
                        it.snippet.contains(search, true)
                }
            }
            val fmt = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

            LazyColumn(
                contentPadding = PaddingValues(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("No carrier SMS threads found. Grant SMS permissions or tap + to send a text.")
                        }
                    }
                } else {
                    items(filtered, key = { it.threadId }) { thread ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth().clickable { activeThread = thread }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                UserAvatarCircle(thread.contactName ?: thread.address, null, size = 44.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(thread.contactName ?: thread.address, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Spacer(Modifier.width(6.dp))
                                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                            Text("SMS", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                        }
                                    }
                                    Text(thread.snippet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(fmt.format(Date(thread.dateMillis)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMono)
                                    if (thread.unreadCount > 0) {
                                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                                            Text(thread.unreadCount.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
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
            onClick = { showCompose = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp).testTag("compose_sms_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Compose SMS")
        }
    }

    if (showCompose) {
        AlertDialog(
            onDismissRequest = { showCompose = false },
            title = { Text("Send Carrier SMS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = composeNumber, onValueChange = { composeNumber = it }, label = { Text("Phone Number") }, singleLine = true)
                    OutlinedTextField(
                        value = composeBody,
                        onValueChange = {
                            if (it != composeBody) NexusSoundEffects.playTypingClick(typingSoundsEnabled)
                            composeBody = it
                        },
                        label = { Text("Message") },
                        minLines = 3
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (composeNumber.isNotBlank() && composeBody.isNotBlank()) {
                        NexusSoundEffects.playSendSound(soundEffectsEnabled)
                        onSendSms(composeNumber, composeBody, null)
                        composeBody = ""
                        showCompose = false
                    }
                }) { Text("Send SMS") }
            },
            dismissButton = {
                TextButton(onClick = { showCompose = false }) { Text("Cancel") }
            }
        )
    }
}
