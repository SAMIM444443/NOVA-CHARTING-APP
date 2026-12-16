package com.example.ui.screens

import android.provider.CallLog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.models.BlockedEntry
import com.example.data.models.CloudCallLog
import com.example.data.models.DeviceCallLog
import com.example.data.models.DirectoryUser
import com.example.data.models.UiState
import com.example.ui.components.NexusGlassCard
import com.example.ui.components.UserAvatarCircle
import com.example.ui.theme.CallDeclineRed
import com.example.ui.theme.JetBrainsMono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CallsHistoryScreen(
    deviceCallLogs: List<DeviceCallLog>,
    cloudCallLogsState: UiState<List<CloudCallLog>>,
    peersState: UiState<List<DirectoryUser>>,
    blockedEntries: List<BlockedEntry>,
    onCallCarrier: (String) -> Unit,
    onDeleteCarrierLog: (Long) -> Unit,
    onBlockNumber: (String, String) -> Unit,
    onReportSpam: (String, String, String) -> Unit,
    onStartWebRtcCall: (DirectoryUser, Boolean) -> Unit
) {
    var tab by remember { mutableStateOf("CARRIER") }
    var search by remember { mutableStateOf("") }
    var selectedCarrierLog by remember { mutableStateOf<DeviceCallLog?>(null) }
    var spamTarget by remember { mutableStateOf<String?>(null) }
    var spamNote by remember { mutableStateOf("") }
    var spamCategory by remember { mutableStateOf("SPAM") }

    val blockedNumbers = remember(blockedEntries) {
        blockedEntries.mapNotNull { it.phoneNumber.takeIf { p -> p.isNotBlank() } }.toSet()
    }
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            placeholder = { Text("Search call history or caller ID") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == "CARRIER", onClick = { tab = "CARRIER" }, label = { Text("Carrier Calls") })
            FilterChip(selected = tab == "INTERNET", onClick = { tab = "INTERNET" }, label = { Text("Nexus Audio/Video") })
        }
        Spacer(Modifier.height(10.dp))

        if (tab == "CARRIER") {
            val filtered = remember(deviceCallLogs, search) {
                if (search.isBlank()) deviceCallLogs
                else deviceCallLogs.filter {
                    it.number.contains(search, true) || (it.cachedName?.contains(search, true) == true)
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("No carrier call history available. Grant Call Log permission to view recent calls.")
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { log ->
                        val isBlocked = blockedNumbers.contains(log.number)
                        val icon = when (log.callType) {
                            CallLog.Calls.MISSED_TYPE -> Icons.AutoMirrored.Filled.CallMissed
                            CallLog.Calls.INCOMING_TYPE -> Icons.AutoMirrored.Filled.CallReceived
                            else -> Icons.AutoMirrored.Filled.CallMade
                        }
                        val tint = if (log.callType == CallLog.Calls.MISSED_TYPE) CallDeclineRed else MaterialTheme.colorScheme.primary
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth().clickable { selectedCarrierLog = log }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatarCircle(log.cachedName ?: log.number, log.photoUri, size = 44.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = log.cachedName?.ifBlank { log.number } ?: log.number,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "${fmt.format(Date(log.dateMillis))} • ${log.durationSeconds}s",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isBlocked) {
                                        Text("Blocked Number", color = CallDeclineRed, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                IconButton(onClick = { onCallCarrier(log.number) }) {
                                    Icon(Icons.Filled.Call, contentDescription = "Call back", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val peers = (peersState as? UiState.Success)?.data.orEmpty()
            val logs = (cloudCallLogsState as? UiState.Success)?.data.orEmpty()
            LazyColumn(
                contentPadding = PaddingValues(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (peers.isNotEmpty()) {
                    item {
                        Text("Start Nexus WebRTC Call", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    items(peers.filter {
                        search.isBlank() || it.displayName.contains(search, true) || it.handle.contains(search, true)
                    }, key = { "peer_${it.userId}" }) { peer ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                UserAvatarCircle(peer.displayName, peer.photoUrl, size = 42.dp, online = peer.onlineVisible)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(peer.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text(peer.handle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onStartWebRtcCall(peer, false) }) {
                                    Icon(Icons.Filled.Call, contentDescription = "WebRTC Audio Call", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onStartWebRtcCall(peer, true) }) {
                                    Icon(Icons.Filled.Videocam, contentDescription = "WebRTC Video Call", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
                item {
                    Text("Recent Internet Call Logs", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (logs.isEmpty()) {
                    item {
                        NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("No WebRTC audio or video calls recorded yet.")
                        }
                    }
                } else {
                    items(logs, key = { it.id }) { log ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (log.callType == "VIDEO") Icons.Filled.Videocam else Icons.Filled.Call,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(log.peerName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${log.direction} • ${log.durationSeconds}s",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = JetBrainsMono
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedCarrierLog?.let { log ->
        AlertDialog(
            onDismissRequest = { selectedCarrierLog = null },
            title = { Text(log.cachedName?.ifBlank { log.number } ?: log.number) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Number: ${log.number}", fontFamily = JetBrainsMono)
                    Text("Duration: ${log.durationSeconds} seconds")
                    Text("Time: ${fmt.format(Date(log.dateMillis))}")
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCallCarrier(log.number)
                    selectedCarrierLog = null
                }) { Text("Call") }
            },
            dismissButton = {
                Row {
                    IconButton(onClick = {
                        onBlockNumber(log.number, log.cachedName ?: log.number)
                        selectedCarrierLog = null
                    }) { Icon(Icons.Filled.Block, contentDescription = "Block") }
                    IconButton(onClick = {
                        spamTarget = log.number
                        selectedCarrierLog = null
                    }) { Icon(Icons.Filled.Flag, contentDescription = "Report Spam") }
                    IconButton(onClick = {
                        onDeleteCarrierLog(log.id)
                        selectedCarrierLog = null
                    }) { Icon(Icons.Filled.Delete, contentDescription = "Delete log") }
                }
            }
        )
    }

    spamTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { spamTarget = null },
            title = { Text("Report Spam Number") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target, fontFamily = JetBrainsMono)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("SPAM", "SCAM", "ROBOCALL").forEach { cat ->
                            FilterChip(selected = spamCategory == cat, onClick = { spamCategory = cat }, label = { Text(cat) })
                        }
                    }
                    OutlinedTextField(
                        value = spamNote,
                        onValueChange = { spamNote = it },
                        label = { Text("Optional note") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onReportSpam(target, spamCategory, spamNote)
                    spamTarget = null
                    spamNote = ""
                }) { Text("Submit Report") }
            },
            dismissButton = {
                TextButton(onClick = { spamTarget = null }) { Text("Cancel") }
            }
        )
    }
}
