package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.admin.DeviceAdminHelper
import com.example.telecom.PhoneController
import com.example.ui.components.NexusGlassCard

@Composable
fun OnboardingWizardScreen(
    initialDisplayName: String,
    keyFingerprint: String,
    onSaveProfileStep: (displayName: String, discoverable: Boolean) -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val phoneController = remember(context) { PhoneController(context) }
    var step by remember { mutableIntStateOf(1) }
    var stepActionDone by remember { mutableStateOf(false) }
    var displayName by remember { mutableStateOf(initialDisplayName.ifBlank { "Nexus User" }) }
    var discoverable by remember { mutableStateOf(true) }

    val multiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        stepActionDone = true
    }
    val singlePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        stepActionDone = true
    }
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        stepActionDone = true
    }

    val totalSteps = 11

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (step > 1) {
                        IconButton(onClick = { step -= 1; stepActionDone = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous step")
                        }
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                    Text(
                        text = "Step $step of $totalSteps",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = onFinish) {
                        Text("Skip Setup")
                    }
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { step / totalSteps.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                )
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "wizardStep"
            ) { currentStep ->
                val info = wizardStepMeta(currentStep)
                NexusGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = info.icon,
                                contentDescription = info.title,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        Text(
                            text = info.title,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = info.description,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        if (currentStep == 10) {
                            OutlinedTextField(
                                value = displayName,
                                onValueChange = { displayName = it },
                                label = { Text("Display Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Discoverable on Nexus Directory", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = discoverable, onCheckedChange = { discoverable = it })
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "E2EE Key Fingerprint: $keyFingerprint",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (stepActionDone && currentStep in 2..9) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "System prompt completed",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }

                        if (currentStep in 2..9) {
                            OutlinedButton(
                                onClick = {
                                    when (currentStep) {
                                        2 -> multiPermLauncher.launch(
                                            arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
                                        )
                                        3 -> multiPermLauncher.launch(
                                            buildList {
                                                add(Manifest.permission.CALL_PHONE)
                                                add(Manifest.permission.READ_PHONE_STATE)
                                                add(Manifest.permission.READ_CALL_LOG)
                                                add(Manifest.permission.WRITE_CALL_LOG)
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                    add(Manifest.permission.ANSWER_PHONE_CALLS)
                                                }
                                            }.toTypedArray()
                                        )
                                        4 -> singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        5 -> singlePermLauncher.launch(Manifest.permission.CAMERA)
                                        6 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            singlePermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            stepActionDone = true
                                        }
                                        7 -> phoneController.createRequestDefaultDialerIntent()?.let { roleLauncher.launch(it) }
                                            ?: run { stepActionDone = true }
                                        8 -> {
                                            multiPermLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.READ_SMS,
                                                    Manifest.permission.SEND_SMS,
                                                    Manifest.permission.RECEIVE_SMS
                                                )
                                            )
                                            phoneController.createRequestDefaultSmsIntent()?.let { roleLauncher.launch(it) }
                                        }
                                        9 -> roleLauncher.launch(DeviceAdminHelper.createActivationIntent(context))
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("wizard_action_button")
                            ) {
                                Text(info.actionLabel)
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (step == 10) {
                        onSaveProfileStep(displayName, discoverable)
                    }
                    if (step < totalSteps) {
                        step += 1
                        stepActionDone = false
                    } else {
                        onFinish()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("wizard_next_button"),
                shape = RoundedCornerShape(18.dp)
            ) {
                Text(
                    text = if (step == totalSteps) "Launch Nexus Connect" else "Continue",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private data class WizardStepMeta(
    val icon: ImageVector,
    val title: String,
    val description: String,
    val actionLabel: String
)

private fun wizardStepMeta(step: Int): WizardStepMeta = when (step) {
    1 -> WizardStepMeta(
        Icons.Filled.PhoneAndroid,
        "Welcome to Nexus Connect",
        "Your unified Default Android Phone, Carrier SMS, Encrypted Messaging, and WebRTC HD Audio/Video calling suite.",
        ""
    )
    2 -> WizardStepMeta(
        Icons.Filled.Contacts,
        "Device Contacts Access",
        "Display your device contacts, match incoming caller IDs, and detect duplicates. Contacts stay on your device unless you opt in to sync.",
        "Grant Contacts Permission"
    )
    3 -> WizardStepMeta(
        Icons.Filled.Call,
        "Phone & Call History",
        "Required to place and answer real SIM-based calls, manage dual-SIM lines, and display your call history.",
        "Grant Phone Permissions"
    )
    4 -> WizardStepMeta(
        Icons.Filled.Mic,
        "Microphone Access",
        "Enables real-time WebRTC Internet audio calls and encrypted voice messages.",
        "Grant Microphone Permission"
    )
    5 -> WizardStepMeta(
        Icons.Filled.CameraAlt,
        "Camera Access",
        "Enables real-time WebRTC HD video calling with front and rear camera switching.",
        "Grant Camera Permission"
    )
    6 -> WizardStepMeta(
        Icons.Filled.Notifications,
        "Call & Message Alerts",
        "Receive full-screen incoming call alerts, quick-reply notifications, and missed call notices.",
        "Allow Notifications"
    )
    7 -> WizardStepMeta(
        Icons.Filled.VerifiedUser,
        "Set as Default Phone App",
        "Activate Android's official Default Dialer role so Nexus Connect handles incoming/outgoing carrier calls and call screening.",
        "Set Default Dialer"
    )
    8 -> WizardStepMeta(
        Icons.Filled.Sms,
        "Carrier SMS Integration",
        "Read and send standard carrier SMS messages clearly separated from internet chats. Setting Default SMS role is optional.",
        "Enable SMS & Role"
    )
    9 -> WizardStepMeta(
        Icons.Filled.AdminPanelSettings,
        "Optional Device Lock Admin",
        "Optional security administration allowing you to lock your screen immediately from Privacy Settings. You can skip or revoke anytime.",
        "Configure Device Admin (Optional)"
    )
    10 -> WizardStepMeta(
        Icons.Filled.Person,
        "Firebase & E2EE Profile",
        "Your Google Tink Android Keystore keys are active. Confirm your display name and directory visibility.",
        ""
    )
    else -> WizardStepMeta(
        Icons.Filled.CheckCircle,
        "You're All Set!",
        "Nexus Connect is configured with real Telecom calling, WebRTC audio/video, carrier SMS, and end-to-end encrypted chat.",
        ""
    )
}
