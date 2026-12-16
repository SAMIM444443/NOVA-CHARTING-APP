package com.example.ui.screens

import android.content.Intent
import android.provider.CallLog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.models.DeviceCallLog
import com.example.data.models.DeviceContact
import com.example.data.models.SimAccountInfo
import com.example.media.NexusSoundEffects
import com.example.telecom.PhoneController
import com.example.ui.components.NexusGlassCard
import com.example.ui.components.UserAvatarCircle
import com.example.ui.theme.CallDeclineRed
import com.example.ui.theme.JetBrainsMono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhoneDialerScreen(
    contacts: List<DeviceContact>,
    callLogs: List<DeviceCallLog>,
    simAccounts: List<SimAccountInfo>,
    selectedSimId: String,
    speedDials: Map<String, String>,
    isDefaultDialer: Boolean,
    unreadChatsCount: Int,
    unreadSmsCount: Int,
    prefilledNumber: String? = null,
    onConsumePrefilledNumber: () -> Unit = {},
    onSelectSim: (String) -> Unit,
    onPlaceCall: (String, String) -> Unit,
    onQuickSms: (String) -> Unit,
    onAddContact: (String) -> Unit,
    onOpenChats: () -> Unit,
    onRoleUpdated: () -> Unit,
    soundEffectsEnabled: Boolean = true
) {
    val context = LocalContext.current
    val phoneController = remember(context) { PhoneController(context) }
    var dialedNumber by rememberSaveable { mutableStateOf("") }
    var showKeypad by rememberSaveable { mutableStateOf(true) }
    var recentFilter by rememberSaveable { mutableStateOf("ALL") }

    androidx.compose.runtime.LaunchedEffect(prefilledNumber) {
        if (!prefilledNumber.isNullOrBlank()) {
            dialedNumber = prefilledNumber
            showKeypad = true
            onConsumePrefilledNumber()
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        onRoleUpdated()
    }

    val favoriteContacts = remember(contacts) { contacts.filter { it.starred }.take(10) }
    val t9Matches = remember(dialedNumber, contacts) {
        phoneController.filterT9Contacts(dialedNumber, contacts)
    }
    val filteredLogs = remember(callLogs, recentFilter) {
        when (recentFilter) {
            "MISSED" -> callLogs.filter { it.callType == CallLog.Calls.MISSED_TYPE }
            "INCOMING" -> callLogs.filter { it.callType == CallLog.Calls.INCOMING_TYPE }
            "OUTGOING" -> callLogs.filter { it.callType == CallLog.Calls.OUTGOING_TYPE }
            else -> callLogs
        }.take(25)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (showKeypad) 370.dp else 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!isDefaultDialer) {
                item {
                    NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("Set as Default Phone", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Handle SIM calls & native caller ID directly",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    phoneController.createRequestDefaultDialerIntent()?.let { roleLauncher.launch(it) }
                                },
                                modifier = Modifier.testTag("set_default_dialer_banner_btn")
                            ) {
                                Text("Enable")
                            }
                        }
                    }
                }
            }

            // Dashboard Summary Strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DashboardStatPill(
                        title = "Unread Chats",
                        value = unreadChatsCount.toString(),
                        modifier = Modifier.weight(1f).clickable { onOpenChats() }
                    )
                    DashboardStatPill(
                        title = "Unread SMS",
                        value = unreadSmsCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    DashboardStatPill(
                        title = "Missed Calls",
                        value = callLogs.count { it.callType == CallLog.Calls.MISSED_TYPE }.toString(),
                        modifier = Modifier.weight(1f).clickable { recentFilter = "MISSED"; showKeypad = false }
                    )
                }
            }

            if (favoriteContacts.isNotEmpty() && dialedNumber.isBlank()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Favorites & Speed Access",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(favoriteContacts, key = { it.id }) { contact ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onPlaceCall(contact.primaryPhone, selectedSimId) }
                                        .padding(vertical = 4.dp)
                                ) {
                                    UserAvatarCircle(contact.displayName, contact.photoUri, size = 48.dp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (dialedNumber.isNotBlank() && t9Matches.isNotEmpty()) {
                item {
                    Text(
                        "Smart T9 Matches",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(t9Matches, key = { "t9_${it.id}" }) { contact ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                dialedNumber = contact.primaryPhone
                                onPlaceCall(contact.primaryPhone, selectedSimId)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatarCircle(contact.displayName, contact.photoUri, size = 42.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(contact.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    contact.primaryPhone,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = JetBrainsMono,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onQuickSms(contact.primaryPhone) }) {
                                Icon(Icons.Filled.Sms, contentDescription = "Send SMS", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { onPlaceCall(contact.primaryPhone, selectedSimId) }) {
                                Icon(Icons.Filled.Call, contentDescription = "Call", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("ALL" to "Recent", "MISSED" to "Missed", "INCOMING" to "Incoming", "OUTGOING" to "Outgoing").forEach { (key, label) ->
                            FilterChip(
                                selected = recentFilter == key,
                                onClick = { recentFilter = key },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                if (filteredLogs.isEmpty()) {
                    item {
                        NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "No carrier calls recorded yet. Enter a number below to place a SIM call.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filteredLogs, key = { "rec_${it.id}" }) { log ->
                        RecentCallCompactRow(
                            log = log,
                            onCall = { onPlaceCall(log.number, selectedSimId) },
                            onFillNumber = { dialedNumber = log.number; showKeypad = true }
                        )
                    }
                }
            }
        }

        if (!showKeypad) {
            FloatingActionButton(
                onClick = { showKeypad = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(18.dp)
                    .testTag("show_keypad_fab")
            ) {
                Icon(Icons.Filled.Dialpad, contentDescription = "Open Dialpad")
            }
        }

        AnimatedVisibility(
            visible = showKeypad,
            enter = expandVertically(),
            exit = shrinkVertically(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            DialPadSheet(
                dialedNumber = dialedNumber,
                simAccounts = simAccounts,
                selectedSimId = selectedSimId,
                speedDials = speedDials,
                onDigit = {
                    it.firstOrNull()?.let { ch -> NexusSoundEffects.playDtmfDigit(ch, soundEffectsEnabled) }
                    dialedNumber += it
                },
                onBackspace = { if (dialedNumber.isNotEmpty()) dialedNumber = dialedNumber.dropLast(1) },
                onClear = { dialedNumber = "" },
                onSelectSim = onSelectSim,
                onCall = {
                    if (dialedNumber.isNotBlank()) {
                        onPlaceCall(dialedNumber, selectedSimId)
                    } else if (callLogs.isNotEmpty()) {
                        dialedNumber = callLogs.first().number
                    }
                },
                onSms = { if (dialedNumber.isNotBlank()) onQuickSms(dialedNumber) },
                onAddContact = { if (dialedNumber.isNotBlank()) onAddContact(dialedNumber) },
                onHide = { showKeypad = false },
                onSpeedDialLongPress = { digit ->
                    val target = speedDials[digit]
                    if (!target.isNullOrBlank()) {
                        dialedNumber = target
                        onPlaceCall(target, selectedSimId)
                    } else {
                        digit.firstOrNull()?.let { ch -> NexusSoundEffects.playDtmfDigit(ch, soundEffectsEnabled) }
                        dialedNumber += digit
                    }
                }
            )
        }
    }
}

@Composable
private fun DashboardStatPill(title: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMono)
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun RecentCallCompactRow(
    log: DeviceCallLog,
    onCall: () -> Unit,
    onFillNumber: () -> Unit
) {
    val icon = when (log.callType) {
        CallLog.Calls.MISSED_TYPE -> Icons.AutoMirrored.Filled.CallMissed
        CallLog.Calls.INCOMING_TYPE -> Icons.AutoMirrored.Filled.CallReceived
        else -> Icons.AutoMirrored.Filled.CallMade
    }
    val tint = if (log.callType == CallLog.Calls.MISSED_TYPE) CallDeclineRed else MaterialTheme.colorScheme.primary
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onFillNumber)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UserAvatarCircle(log.cachedName ?: log.number, log.photoUri, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = log.cachedName?.ifBlank { log.number } ?: log.number,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = fmt.format(Date(log.dateMillis)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onCall) {
                Icon(Icons.Filled.Call, contentDescription = "Call ${log.number}", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialPadSheet(
    dialedNumber: String,
    simAccounts: List<SimAccountInfo>,
    selectedSimId: String,
    speedDials: Map<String, String>,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSelectSim: (String) -> Unit,
    onCall: () -> Unit,
    onSms: () -> Unit,
    onAddContact: () -> Unit,
    onHide: () -> Unit,
    onSpeedDialLongPress: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val keys = listOf(
        listOf("1" to "SD", "2" to "ABC", "3" to "DEF"),
        listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
        listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
        listOf("*" to "", "0" to "+", "#" to "")
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (dialedNumber.isNotBlank()) {
                    IconButton(onClick = onAddContact) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = "Save to Contacts", tint = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    IconButton(onClick = onHide) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Hide Dialpad")
                    }
                }

                Text(
                    text = dialedNumber.ifBlank { "Enter number" },
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = JetBrainsMono,
                        fontSize = if (dialedNumber.length > 13) 20.sp else 26.sp
                    ),
                    color = if (dialedNumber.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .combinedClickable(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onBackspace()
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onClear()
                            }
                        )
                        .testTag("dialpad_backspace"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Delete digit")
                }
            }

            if (simAccounts.size > 1) {
                Row(
                    modifier = Modifier.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    simAccounts.forEach { sim ->
                        val active = selectedSimId == sim.id || (selectedSimId.isBlank() && sim.slotIndex == 0)
                        FilterChip(
                            selected = active,
                            onClick = { onSelectSim(sim.id) },
                            leadingIcon = { Icon(Icons.Filled.SimCard, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text(sim.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            keys.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { (digit, sub) ->
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val scale by animateFloatAsState(
                            targetValue = if (pressed) 0.91f else 1f,
                            animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
                            label = "keyScale"
                        )
                        val hasSpeedDial = speedDials[digit]?.isNotBlank() == true
                        Surface(
                            modifier = Modifier
                                .size(width = 88.dp, height = 56.dp)
                                .scale(scale)
                                .clip(RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDigit(digit)
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        when (digit) {
                                            "0" -> onDigit("+")
                                            in "1".."9" -> onSpeedDialLongPress(digit)
                                        }
                                    }
                                )
                                .testTag("dialpad_key_$digit"),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = digit,
                                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontSize = 22.sp),
                                    fontWeight = FontWeight.Bold
                                )
                                if (sub.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (hasSpeedDial) {
                                            Icon(
                                                Icons.Filled.Star,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(9.dp)
                                            )
                                            Spacer(Modifier.width(2.dp))
                                        }
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSms,
                    enabled = dialedNumber.isNotBlank(),
                    modifier = Modifier.height(50.dp)
                ) {
                    Icon(Icons.Filled.Sms, contentDescription = "SMS", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("SMS")
                }

                Button(
                    onClick = onCall,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .size(width = 132.dp, height = 56.dp)
                        .testTag("dialer_call_button")
                ) {
                    Icon(Icons.Filled.Call, contentDescription = "Place Call")
                    Spacer(Modifier.width(8.dp))
                    Text("Call", fontWeight = FontWeight.Bold)
                }

                IconButton(onClick = onHide, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Collapse Dialpad")
                }
            }
        }
    }
}
