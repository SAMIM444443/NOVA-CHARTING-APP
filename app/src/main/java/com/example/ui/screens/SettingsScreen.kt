package com.example.ui.screens

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.admin.DeviceAdminHelper
import com.example.data.models.BlockedEntry
import com.example.data.models.ChatBackup
import com.example.data.models.UserProfile
import com.example.data.preferences.NexusPreferences
import com.example.telecom.PhoneController
import com.example.ui.components.NexusGlassCard
import com.example.ui.theme.CallDeclineRed
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NexusThemeMode

@Composable
fun SettingsScreen(
    userProfile: UserProfile?,
    preferences: NexusPreferences,
    blockedEntries: List<BlockedEntry>,
    backups: List<ChatBackup>,
    keyFingerprint: String,
    isDefaultDialer: Boolean,
    isDefaultSms: Boolean,
    onUpdateProfilePrivacy: (
        displayName: String,
        status: String,
        lastSeen: Boolean,
        online: Boolean,
        photo: Boolean,
        readReceipts: Boolean,
        syncContacts: Boolean,
        discoverable: Boolean
    ) -> Unit,
    onSetTheme: (NexusThemeMode) -> Unit,
    onSetAppLock: (Boolean) -> Unit,
    onSetHideLockContent: (Boolean) -> Unit,
    onSetNotificationsEnabled: (Boolean) -> Unit,
    onSetTypingSounds: (Boolean) -> Unit,
    onSetSoundEffects: (Boolean) -> Unit,
    onSetCallerIdSpamWarn: (Boolean) -> Unit,
    onSetSpeedDial: (String, String) -> Unit,
    onSetRingtone: (String) -> Unit,
    onSetLanguage: (String) -> Unit,
    onCreateBackup: () -> Unit,
    onUnblock: (String) -> Unit,
    onRoleUpdated: () -> Unit,
    onReopenWizard: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val context = LocalContext.current
    val phoneController = remember(context) { PhoneController(context) }

    var showProfileDialog by remember { mutableStateOf(false) }
    var showBlockedDialog by remember { mutableStateOf(false) }
    var showSpeedDialDialog by remember { mutableStateOf(false) }
    var showInfraGuide by remember { mutableStateOf(false) }
    var confirmDeleteAccount by remember { mutableStateOf(false) }
    var adminActive by remember { mutableStateOf(DeviceAdminHelper.isAdminActive(context)) }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        onRoleUpdated()
        adminActive = DeviceAdminHelper.isAdminActive(context)
    }

    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        @Suppress("DEPRECATION")
        val uri: Uri? = res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        if (uri != null) onSetRingtone(uri.toString())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(userProfile?.displayName ?: "Nexus Connect Account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(userProfile?.email ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Text("E2EE Key: $keyFingerprint", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMono)
                    }
                    OutlinedButton(onClick = { showProfileDialog = true }) { Text("Edit") }
                }
            }
        }

        item {
            SettingsSectionCard(title = "Privacy & Contacts", icon = Icons.Filled.Security) {
                val p = userProfile
                SettingToggleRow("Show Online Status", p?.onlineVisible ?: true) { v ->
                    onUpdateProfilePrivacy(p?.displayName ?: "Nexus User", "Available on Nexus Connect", p?.lastSeenVisible ?: true, v, p?.photoVisible ?: true, p?.readReceiptsEnabled ?: true, p?.syncContactsOptIn ?: false, p?.discoverable ?: true)
                }
                SettingToggleRow("Show Last Seen", p?.lastSeenVisible ?: true) { v ->
                    onUpdateProfilePrivacy(p?.displayName ?: "Nexus User", "Available on Nexus Connect", v, p?.onlineVisible ?: true, p?.photoVisible ?: true, p?.readReceiptsEnabled ?: true, p?.syncContactsOptIn ?: false, p?.discoverable ?: true)
                }
                SettingToggleRow("Read Receipts", p?.readReceiptsEnabled ?: true) { v ->
                    onUpdateProfilePrivacy(p?.displayName ?: "Nexus User", "Available on Nexus Connect", p?.lastSeenVisible ?: true, p?.onlineVisible ?: true, p?.photoVisible ?: true, v, p?.syncContactsOptIn ?: false, p?.discoverable ?: true)
                }
                SettingToggleRow("Discoverable in Nexus Directory", p?.discoverable ?: true) { v ->
                    onUpdateProfilePrivacy(p?.displayName ?: "Nexus User", "Available on Nexus Connect", p?.lastSeenVisible ?: true, p?.onlineVisible ?: true, p?.photoVisible ?: true, p?.readReceiptsEnabled ?: true, p?.syncContactsOptIn ?: false, v)
                }
                SettingToggleRow("Optional Contact Sync Consent", p?.syncContactsOptIn ?: false) { v ->
                    onUpdateProfilePrivacy(p?.displayName ?: "Nexus User", "Available on Nexus Connect", p?.lastSeenVisible ?: true, p?.onlineVisible ?: true, p?.photoVisible ?: true, p?.readReceiptsEnabled ?: true, v, p?.discoverable ?: true)
                }
                SettingActionRow(Icons.Filled.Block, "Blocked Users & Numbers (${blockedEntries.size})") { showBlockedDialog = true }
            }
        }

        item {
            SettingsSectionCard(title = "Security & Notifications", icon = Icons.Filled.Lock) {
                SettingToggleRow("Incoming Message Notifications", preferences.notificationsEnabled) { onSetNotificationsEnabled(it) }
                SettingToggleRow("Typing Keystroke Sound", preferences.typingSoundsEnabled) { onSetTypingSounds(it) }
                SettingToggleRow("Send, Receive & Call Audio Sounds", preferences.soundEffectsEnabled) { onSetSoundEffects(it) }
                SettingToggleRow("Biometric App Lock", preferences.appLockEnabled) { onSetAppLock(it) }
                SettingToggleRow("Hide Message Preview on Lock Screen", preferences.hideLockScreenContent) { onSetHideLockContent(it) }
                SettingActionRow(Icons.Filled.Notifications, "System Notification Channels") {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                    context.startActivity(intent)
                }
            }
        }

        item {
            SettingsSectionCard(title = "Phone, Calls & Roles", icon = Icons.Filled.Call) {
                SettingToggleRow("Caller ID Spam Warnings", preferences.callerIdSpamWarnEnabled) { onSetCallerIdSpamWarn(it) }
                SettingActionRow(Icons.Filled.Call, "Configure Speed Dial (Keys 1–9)") { showSpeedDialDialog = true }
                SettingActionRow(Icons.Filled.Notifications, "Select Call Ringtone") {
                    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                    }
                    ringtoneLauncher.launch(intent)
                }
                SettingActionRow(
                    Icons.Filled.VerifiedUser,
                    if (isDefaultDialer) "Default Phone App: Active" else "Set as Default Phone App"
                ) {
                    phoneController.createRequestDefaultDialerIntent()?.let { roleLauncher.launch(it) }
                }
                SettingActionRow(
                    Icons.Filled.VerifiedUser,
                    if (isDefaultSms) "Default SMS App: Active" else "Set as Default SMS App (Optional)"
                ) {
                    phoneController.createRequestDefaultSmsIntent()?.let { roleLauncher.launch(it) }
                }
            }
        }

        item {
            SettingsSectionCard(title = "Chats, Encrypted Backups & Theme", icon = Icons.Filled.Palette) {
                Text("Appearance", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    NexusThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onSetTheme(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Language (${preferences.languageTag.uppercase()})")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("en" to "EN", "es" to "ES", "hi" to "HI").forEach { (tag, label) ->
                            FilterChip(selected = preferences.languageTag == tag, onClick = { onSetLanguage(tag) }, label = { Text(label) })
                        }
                    }
                }
                SettingActionRow(Icons.Filled.Backup, "Create Encrypted Cloud Backup (${backups.size} saved)") { onCreateBackup() }
            }
        }

        item {
            SettingsSectionCard(title = "Optional Device Administration", icon = Icons.Filled.AdminPanelSettings) {
                Text(
                    "Optional: Grants explicit force-lock capability so you can lock your screen instantly from Nexus Connect. Never required for calls or messaging, and you can deactivate anytime.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!adminActive) {
                        OutlinedButton(onClick = { roleLauncher.launch(DeviceAdminHelper.createActivationIntent(context)) }) {
                            Text("Enable Device Admin")
                        }
                    } else {
                        Button(onClick = { DeviceAdminHelper.lockScreenNow(context) }) { Text("Lock Screen Now") }
                        OutlinedButton(onClick = {
                            DeviceAdminHelper.deactivateAdmin(context)
                            adminActive = DeviceAdminHelper.isAdminActive(context)
                        }) { Text("Deactivate") }
                    }
                }
            }
        }

        item {
            SettingsSectionCard(title = "Setup, Infrastructure & Account", icon = Icons.Filled.Info) {
                SettingActionRow(Icons.Filled.VerifiedUser, "Re-run First-Time Setup Wizard") { onReopenWizard() }
                SettingActionRow(Icons.Filled.Info, "Firebase, STUN/TURN & Support Guide") { showInfraGuide = true }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.weight(1f).testTag("settings_sign_out_btn")
                    ) {
                        Icon(Icons.Filled.Logout, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                    Button(
                        onClick = { confirmDeleteAccount = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CallDeclineRed),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Delete Account")
                    }
                }
            }
        }
    }

    if (showProfileDialog) {
        var name by remember { mutableStateOf(userProfile?.displayName ?: "") }
        var status by remember { mutableStateOf("Available on Nexus Connect") }
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            title = { Text("Edit Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true)
                    OutlinedTextField(value = status, onValueChange = { status = it }, label = { Text("Status Message") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val p = userProfile
                    onUpdateProfilePrivacy(name, status, p?.lastSeenVisible ?: true, p?.onlineVisible ?: true, p?.photoVisible ?: true, p?.readReceiptsEnabled ?: true, p?.syncContactsOptIn ?: false, p?.discoverable ?: true)
                    showProfileDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showProfileDialog = false }) { Text("Cancel") } }
        )
    }

    if (showBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showBlockedDialog = false },
            title = { Text("Blocked Contacts & Users") },
            text = {
                if (blockedEntries.isEmpty()) {
                    Text("No blocked entries.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        blockedEntries.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(entry.displayName)
                                TextButton(onClick = { onUnblock(entry.id) }) { Text("Unblock") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBlockedDialog = false }) { Text("Close") } }
        )
    }

    if (showSpeedDialDialog) {
        var digit by remember { mutableStateOf("2") }
        var number by remember { mutableStateOf(preferences.speedDials["2"] ?: "") }
        AlertDialog(
            onDismissRequest = { showSpeedDialDialog = false },
            title = { Text("Speed Dial Assignment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = digit, onValueChange = { if (it.length <= 1) digit = it }, label = { Text("Key (1-9)") })
                    OutlinedTextField(value = number, onValueChange = { number = it }, label = { Text("Phone Number") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (digit in "1".."9") onSetSpeedDial(digit, number)
                    showSpeedDialDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSpeedDialDialog = false }) { Text("Cancel") } }
        )
    }

    if (showInfraGuide) {
        AlertDialog(
            onDismissRequest = { showInfraGuide = false },
            title = { Text("Nexus Connect Infrastructure") },
            text = {
                Text(
                    "• Firebase: Uses provisioned Firestore database, Realtime Database (/presence, /calls, /incomingCalls), Storage, Auth, and FCM.\n" +
                        "• WebRTC STUN/TURN: Configured with Google STUN servers (stun.l.google.com:19302). For symmetric NATs in production, deploy coturn on a Linux VM with TLS/UDP 3478/5349 and configure TurnServerConfig.\n" +
                        "• E2EE: Google Tink ECIES-P256-HKDF-AES128-GCM + Android Keystore."
                )
            },
            confirmButton = { TextButton(onClick = { showInfraGuide = false }) { Text("OK") } }
        )
    }

    if (confirmDeleteAccount) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAccount = false },
            title = { Text("Delete Account & Cloud Data?") },
            text = { Text("This deletes your Nexus Connect directory profile, private settings, and Firebase account.") },
            confirmButton = {
                Button(
                    onClick = { onDeleteAccount(); confirmDeleteAccount = false },
                    colors = ButtonDefaults.buttonColors(containerColor = CallDeclineRed)
                ) { Text("Delete Permanently") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAccount = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
