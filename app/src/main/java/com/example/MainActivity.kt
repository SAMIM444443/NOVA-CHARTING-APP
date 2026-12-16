package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.call.InCallActivity
import com.example.data.models.Conversation
import com.example.data.models.UiState
import com.example.security.BiometricLockManager
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.CallsHistoryScreen
import com.example.ui.screens.ChatThreadScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.OnboardingWizardScreen
import com.example.ui.screens.PhoneDialerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SmsScreen
import com.example.ui.theme.NexusConnectTheme
import com.example.ui.theme.NexusThemeMode
import com.example.viewmodel.NexusMainViewModel
import com.example.webrtc.WebRtcCallManager
import com.example.webrtc.WebRtcPhase
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class NexusDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    PHONE("Phone", Icons.Filled.Dialpad, Icons.Outlined.Dialpad, "nav_phone"),
    CHATS("Chats", Icons.Filled.Chat, Icons.Outlined.Chat, "nav_chats"),
    CALLS("Calls", Icons.Filled.History, Icons.Outlined.History, "nav_calls"),
    CONTACTS("Contacts", Icons.Filled.Contacts, Icons.Outlined.Contacts, "nav_contacts"),
    SMS("SMS", Icons.Filled.Sms, Icons.Outlined.Sms, "nav_sms"),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

private data class LaunchDirective(
    val tab: NexusDestination? = null,
    val dialNumber: String? = null,
    val smsNumber: String? = null,
    val conversationId: String? = null
)

class MainActivity : FragmentActivity() {

    private var launchDirective by mutableStateOf(LaunchDirective())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        parseIntent(intent)

        setContent {
            val currentUser by rememberAuthUserFlow().collectAsStateWithLifecycle(
                initialValue = Firebase.auth.currentUser
            )
            var showSplash by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(700)
                showSplash = false
            }

            val user = currentUser
            if (user == null) {
                NexusConnectTheme(themeMode = NexusThemeMode.DARK) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AuthScreen(onAuthSuccess = {})
                        SplashRevealOverlay(visible = showSplash)
                    }
                }
            } else {
                key(user.uid) {
                    AuthenticatedNexusRoot(
                        activity = this@MainActivity,
                        userId = user.uid,
                        launchDirective = launchDirective,
                        onConsumeDirective = { launchDirective = LaunchDirective() },
                        showSplash = showSplash
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIntent(intent)
    }

    private fun parseIntent(intent: Intent?) {
        if (intent == null) return
        val convId = intent.getStringExtra("conversationId")
        if (!convId.isNullOrBlank()) {
            launchDirective = LaunchDirective(tab = NexusDestination.CHATS, conversationId = convId)
            return
        }
        val data: Uri? = intent.data
        val scheme = data?.scheme?.lowercase()
        val action = intent.action
        when {
            scheme == "tel" || action == Intent.ACTION_DIAL -> {
                val number = data?.schemeSpecificPart?.trim().orEmpty()
                launchDirective = LaunchDirective(tab = NexusDestination.PHONE, dialNumber = number)
            }
            scheme in listOf("sms", "smsto", "mms", "mmsto") ||
                action == Intent.ACTION_SENDTO ||
                action == Intent.ACTION_SEND -> {
                val number = data?.schemeSpecificPart?.substringBefore("?")?.trim().orEmpty()
                launchDirective = LaunchDirective(tab = NexusDestination.SMS, smsNumber = number)
            }
        }
    }
}

@Composable
private fun rememberAuthUserFlow(): Flow<FirebaseUser?> = remember {
    callbackFlow {
        val auth = Firebase.auth
        trySend(auth.currentUser)
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedNexusRoot(
    activity: FragmentActivity,
    userId: String,
    launchDirective: LaunchDirective,
    onConsumeDirective: () -> Unit,
    showSplash: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: NexusMainViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer { NexusMainViewModel.create(context.applicationContext, userId) }
        }
    )

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val peersState by viewModel.discoverablePeers.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversations.collectAsStateWithLifecycle()
    val blockedState by viewModel.blockedEntries.collectAsStateWithLifecycle()
    val cloudLogsState by viewModel.cloudCallLogs.collectAsStateWithLifecycle()
    val backupsState by viewModel.backups.collectAsStateWithLifecycle()

    val deviceContacts by viewModel.deviceContacts.collectAsStateWithLifecycle()
    val duplicateContacts by viewModel.duplicateContacts.collectAsStateWithLifecycle()
    val deviceCallLogs by viewModel.deviceCallLogs.collectAsStateWithLifecycle()
    val simAccounts by viewModel.simAccounts.collectAsStateWithLifecycle()
    val smsThreads by viewModel.smsThreads.collectAsStateWithLifecycle()
    val activeSmsMessages by viewModel.activeSmsMessages.collectAsStateWithLifecycle()
    val isDefaultDialer by viewModel.isDefaultDialer.collectAsStateWithLifecycle()
    val isDefaultSms by viewModel.isDefaultSms.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val webRtcManager = remember(context) { WebRtcCallManager.getInstance(context) }
    val webRtcState by webRtcManager.callState.collectAsStateWithLifecycle()
    var lastLaunchedWebRtcId by remember { mutableStateOf("") }

    LaunchedEffect(webRtcState.phase, webRtcState.callId) {
        if (webRtcState.phase == WebRtcPhase.INCOMING_RINGING &&
            webRtcState.callId.isNotBlank() &&
            webRtcState.callId != lastLaunchedWebRtcId
        ) {
            lastLaunchedWebRtcId = webRtcState.callId
            context.startActivity(
                Intent(context, InCallActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(InCallActivity.EXTRA_CALL_MODE, InCallActivity.MODE_WEBRTC)
                    putExtra(InCallActivity.EXTRA_WEBRTC_CALL_ID, webRtcState.callId)
                }
            )
        }
    }

    var currentTab by remember { mutableStateOf(NexusDestination.PHONE) }
    var activeConversationId by remember { mutableStateOf<String?>(null) }
    var prefilledDialNumber by remember { mutableStateOf<String?>(null) }
    var smsComposeTarget by remember { mutableStateOf<String?>(null) }
    var forceShowWizard by remember { mutableStateOf(false) }
    var addContactPrefillNumber by remember { mutableStateOf<String?>(null) }
    var sessionUnlocked by remember { mutableStateOf(false) }
    var promptTriggered by remember { mutableStateOf(false) }

    LaunchedEffect(activeConversationId) {
        viewModel.setActiveConversationId(activeConversationId)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, preferences.appLockEnabled, activeConversationId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.setActiveConversationId(activeConversationId)
                viewModel.refreshRolesAndDeviceData()
            } else if (event == Lifecycle.Event.ON_STOP) {
                viewModel.setActiveConversationId(null)
                if (preferences.appLockEnabled) {
                    sessionUnlocked = false
                    promptTriggered = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val allConversations = (conversationsState as? UiState.Success)?.data.orEmpty()
    val allPeers = (peersState as? UiState.Success)?.data.orEmpty()
    val userProfile = (profileState as? UiState.Success)?.data
    val blockedEntries = (blockedState as? UiState.Success)?.data.orEmpty()
    val backups = (backupsState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(launchDirective, allConversations) {
        if (launchDirective.tab != null || launchDirective.dialNumber != null || launchDirective.smsNumber != null || launchDirective.conversationId != null) {
            launchDirective.tab?.let { currentTab = it }
            if (!launchDirective.dialNumber.isNullOrBlank()) {
                prefilledDialNumber = launchDirective.dialNumber
            }
            if (!launchDirective.smsNumber.isNullOrBlank()) {
                smsComposeTarget = launchDirective.smsNumber
            }
            if (!launchDirective.conversationId.isNullOrBlank()) {
                val found = allConversations.firstOrNull { it.id == launchDirective.conversationId }
                if (found != null) {
                    activeConversationId = found.id
                }
            }
            onConsumeDirective()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val unreadChatsCount = remember(allConversations, userId) {
        allConversations.sumOf { (it.unreadCounts[userId] ?: 0L).toInt() }
    }
    val unreadSmsCount = remember(smsThreads) {
        smsThreads.sumOf { it.unreadCount }
    }

    val activeConversation: Conversation? = remember(activeConversationId, allConversations) {
        activeConversationId?.let { id -> allConversations.firstOrNull { it.id == id } }
    }

    NexusConnectTheme(themeMode = preferences.themeMode) {
        val needsUnlock = preferences.appLockEnabled && !sessionUnlocked && BiometricLockManager.canAuthenticate(context)

        LaunchedEffect(needsUnlock, promptTriggered) {
            if (needsUnlock && !promptTriggered) {
                promptTriggered = true
                BiometricLockManager.authenticate(
                    activity = activity,
                    onSuccess = { sessionUnlocked = true },
                    onError = { /* User can retry via button */ }
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                needsUnlock -> {
                    BiometricLockGate(
                        onRetryUnlock = {
                            BiometricLockManager.authenticate(
                                activity = activity,
                                onSuccess = { sessionUnlocked = true },
                                onError = { viewModel.postBanner(it) }
                            )
                        }
                    )
                }

                !preferences.onboardingCompleted || forceShowWizard -> {
                    OnboardingWizardScreen(
                        initialDisplayName = userProfile?.displayName ?: Firebase.auth.currentUser?.displayName ?: "Nexus User",
                        keyFingerprint = viewModel.getKeyFingerprint(),
                        onSaveProfileStep = { name, discoverable ->
                            viewModel.updatePrivacySettings(
                                displayName = name,
                                statusMessage = "Available on Nexus Connect",
                                lastSeenVisible = userProfile?.lastSeenVisible ?: true,
                                onlineVisible = userProfile?.onlineVisible ?: true,
                                photoVisible = userProfile?.photoVisible ?: true,
                                readReceiptsEnabled = userProfile?.readReceiptsEnabled ?: true,
                                syncContactsOptIn = userProfile?.syncContactsOptIn ?: false,
                                discoverable = discoverable
                            )
                        },
                        onFinish = {
                            forceShowWizard = false
                            viewModel.completeOnboarding()
                            viewModel.refreshRolesAndDeviceData()
                        }
                    )
                }

                activeConversation != null -> {
                    val conv = activeConversation
                    val peerUid = if (conv.conversationType == "DIRECT") {
                        conv.memberUids.firstOrNull { it != userId }
                    } else null
                    val peerDirectory = peerUid?.let { uid -> allPeers.firstOrNull { it.userId == uid } }
                    val peerDisplayName = if (conv.conversationType == "GROUP") {
                        conv.title.ifBlank { "Group Chat" }
                    } else {
                        conv.memberNames[peerUid] ?: peerDirectory?.displayName ?: "Encrypted Chat"
                    }

                    ChatThreadScreen(
                        conversation = conv,
                        currentUserId = userId,
                        messagesFlow = viewModel.observeMessages(conv.id),
                        peerPresenceFlow = peerUid?.let { viewModel.observePeerPresence(it) },
                        allConversations = allConversations,
                        deviceContacts = deviceContacts,
                        onBack = { activeConversationId = null },
                        onSendText = { text, replyId, replyPreview ->
                            viewModel.sendChatMessage(
                                conversation = conv,
                                messageType = "TEXT",
                                text = text,
                                replyToMessageId = replyId,
                                replyToPreview = replyPreview
                            )
                        },
                        onUploadMedia = { uri, msgType, folder, fileName, durationMs ->
                            viewModel.uploadAndSendMedia(conv, uri, msgType, folder, fileName, durationMs)
                        },
                        onShareContact = { contact ->
                            val cardText = "${contact.displayName}\n${contact.phoneNumbers.firstOrNull().orEmpty()}"
                            viewModel.sendChatMessage(conv, "CONTACT", cardText.trim())
                        },
                        onEditMessage = { msgId, newText ->
                            viewModel.editMessage(conv.id, msgId, newText)
                        },
                        onDeleteMessage = { msgId ->
                            viewModel.deleteMessageForAll(conv.id, msgId)
                        },
                        onReactMessage = { msg, emoji ->
                            viewModel.reactToMessage(conv.id, msg, emoji)
                        },
                        onForwardMessage = { targetConv, msg ->
                            viewModel.sendChatMessage(
                                conversation = targetConv,
                                messageType = msg.messageType,
                                text = msg.text,
                                mediaUrl = msg.mediaUrl.takeIf { it.isNotBlank() },
                                mediaName = msg.mediaName.takeIf { it.isNotBlank() },
                                mediaDurationMs = msg.mediaDurationMs.takeIf { it > 0L },
                                forwarded = true
                            )
                        },
                        onMarkRead = { msgs -> viewModel.markConversationRead(conv, msgs) },
                        onTypingChanged = { typing -> viewModel.setTyping(conv, typing) },
                        onStartAudioCall = {
                            val targetUid = peerUid ?: conv.memberUids.firstOrNull { it != userId }
                            if (!targetUid.isNullOrBlank()) {
                                val callId = viewModel.startWebRtcCall(
                                    peerUid = targetUid,
                                    peerName = peerDisplayName,
                                    peerPhoto = peerDirectory?.photoUrl.orEmpty(),
                                    isVideo = false,
                                    isGroup = conv.conversationType == "GROUP"
                                )
                                if (!callId.isNullOrBlank()) {
                                    context.startActivity(
                                        Intent(context, InCallActivity::class.java).apply {
                                            putExtra(InCallActivity.EXTRA_CALL_MODE, InCallActivity.MODE_WEBRTC)
                                            putExtra(InCallActivity.EXTRA_WEBRTC_CALL_ID, callId)
                                        }
                                    )
                                }
                            }
                        },
                        onStartVideoCall = {
                            val targetUid = peerUid ?: conv.memberUids.firstOrNull { it != userId }
                            if (!targetUid.isNullOrBlank()) {
                                val callId = viewModel.startWebRtcCall(
                                    peerUid = targetUid,
                                    peerName = peerDisplayName,
                                    peerPhoto = peerDirectory?.photoUrl.orEmpty(),
                                    isVideo = true,
                                    isGroup = conv.conversationType == "GROUP"
                                )
                                if (!callId.isNullOrBlank()) {
                                    context.startActivity(
                                        Intent(context, InCallActivity::class.java).apply {
                                            putExtra(InCallActivity.EXTRA_CALL_MODE, InCallActivity.MODE_WEBRTC)
                                            putExtra(InCallActivity.EXTRA_WEBRTC_CALL_ID, callId)
                                        }
                                    )
                                }
                            }
                        },
                        onBlockPeer = {
                            val target = peerUid ?: conv.id
                            viewModel.blockUserOrNumber(target, peerDisplayName, null, "Blocked from chat")
                            activeConversationId = null
                        },
                        onReportPeer = { reason ->
                            val target = peerUid ?: conv.id
                            viewModel.reportAbuse(target, conv.id, reason)
                        },
                        typingSoundsEnabled = preferences.typingSoundsEnabled,
                        soundEffectsEnabled = preferences.soundEffectsEnabled
                    )
                }

                else -> {
                    if (currentTab != NexusDestination.PHONE) {
                        BackHandler { currentTab = NexusDestination.PHONE }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isWide = maxWidth >= 600.dp

                        Scaffold(
                            contentWindowInsets = WindowInsets.safeDrawing,
                            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                            topBar = {
                                CenterAlignedTopAppBar(
                                    title = {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                            Text(
                                                text = if (currentTab == NexusDestination.PHONE) "Nexus Connect" else currentTab.label,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    },
                                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.background
                                    )
                                )
                            },
                            bottomBar = {
                                if (!isWide) {
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                        tonalElevation = 4.dp
                                    ) {
                                        NexusDestination.entries.forEach { dest ->
                                            val badgeCount = when (dest) {
                                                NexusDestination.CHATS -> unreadChatsCount
                                                NexusDestination.SMS -> unreadSmsCount
                                                else -> 0
                                            }
                                            val selected = currentTab == dest
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { currentTab = dest },
                                                modifier = Modifier.testTag(dest.testTag),
                                                icon = {
                                                    NavIconWithBadge(
                                                        icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                        label = dest.label,
                                                        badgeCount = badgeCount
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        text = dest.label,
                                                        maxLines = 1,
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                if (isWide) {
                                    NavigationRail(
                                        modifier = Modifier.fillMaxHeight(),
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ) {
                                        Spacer(Modifier.height(12.dp))
                                        NexusDestination.entries.forEach { dest ->
                                            val badgeCount = when (dest) {
                                                NexusDestination.CHATS -> unreadChatsCount
                                                NexusDestination.SMS -> unreadSmsCount
                                                else -> 0
                                            }
                                            val selected = currentTab == dest
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = { currentTab = dest },
                                                modifier = Modifier.testTag(dest.testTag),
                                                icon = {
                                                    NavIconWithBadge(
                                                        icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                        label = dest.label,
                                                        badgeCount = badgeCount
                                                    )
                                                },
                                                label = { Text(dest.label) }
                                            )
                                        }
                                    }
                                }

                                AnimatedContent(
                                    targetState = currentTab,
                                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    label = "mainTabContent"
                                ) { tab ->
                                    when (tab) {
                                        NexusDestination.PHONE -> PhoneDialerScreen(
                                            contacts = deviceContacts,
                                            callLogs = deviceCallLogs,
                                            simAccounts = simAccounts,
                                            selectedSimId = preferences.defaultSimId,
                                            speedDials = preferences.speedDials,
                                            isDefaultDialer = isDefaultDialer,
                                            unreadChatsCount = unreadChatsCount,
                                            unreadSmsCount = unreadSmsCount,
                                            prefilledNumber = prefilledDialNumber,
                                            onConsumePrefilledNumber = { prefilledDialNumber = null },
                                            onSelectSim = { viewModel.setDefaultSim(it) },
                                            onPlaceCall = { number, simId -> viewModel.placeCarrierCall(number, simId) },
                                            onQuickSms = { number ->
                                                smsComposeTarget = number
                                                currentTab = NexusDestination.SMS
                                            },
                                            onAddContact = { number -> addContactPrefillNumber = number },
                                            onOpenChats = { currentTab = NexusDestination.CHATS },
                                            onRoleUpdated = { viewModel.refreshRolesAndDeviceData() },
                                            soundEffectsEnabled = preferences.soundEffectsEnabled
                                        )

                                        NexusDestination.CHATS -> ChatsScreen(
                                            currentUserId = userId,
                                            conversationsState = conversationsState,
                                            peersState = peersState,
                                            onOpenConversation = { conv -> activeConversationId = conv.id },
                                            onStartDirectChat = { peer ->
                                                viewModel.startDirectChat(peer) { convId ->
                                                    activeConversationId = convId
                                                }
                                            },
                                            onCreateGroupChat = { title, members ->
                                                viewModel.createGroupChat(title, members) { convId ->
                                                    activeConversationId = convId
                                                }
                                            },
                                            onTogglePin = { viewModel.togglePin(it) },
                                            onToggleArchive = { viewModel.toggleArchive(it) }
                                        )

                                        NexusDestination.CALLS -> CallsHistoryScreen(
                                            deviceCallLogs = deviceCallLogs,
                                            cloudCallLogsState = cloudLogsState,
                                            peersState = peersState,
                                            blockedEntries = blockedEntries,
                                            onCallCarrier = { number ->
                                                viewModel.placeCarrierCall(number, preferences.defaultSimId)
                                            },
                                            onDeleteCarrierLog = { id -> viewModel.deleteDeviceCallLog(id) },
                                            onBlockNumber = { number, name ->
                                                viewModel.blockUserOrNumber(number, name, number, "Blocked from call history")
                                            },
                                            onReportSpam = { number, category, note ->
                                                viewModel.reportSpam(number, category, note)
                                            },
                                            onStartWebRtcCall = { peer, isVideo ->
                                                val callId = viewModel.startWebRtcCall(
                                                    peerUid = peer.userId,
                                                    peerName = peer.displayName,
                                                    peerPhoto = peer.photoUrl,
                                                    isVideo = isVideo
                                                )
                                                if (!callId.isNullOrBlank()) {
                                                    context.startActivity(
                                                        Intent(context, InCallActivity::class.java).apply {
                                                            putExtra(InCallActivity.EXTRA_CALL_MODE, InCallActivity.MODE_WEBRTC)
                                                            putExtra(InCallActivity.EXTRA_WEBRTC_CALL_ID, callId)
                                                        }
                                                    )
                                                }
                                            }
                                        )

                                        NexusDestination.CONTACTS -> ContactsScreen(
                                            contacts = deviceContacts,
                                            duplicates = duplicateContacts,
                                            onCall = { number ->
                                                viewModel.placeCarrierCall(number, preferences.defaultSimId)
                                            },
                                            onSms = { number ->
                                                smsComposeTarget = number
                                                currentTab = NexusDestination.SMS
                                            },
                                            onCreateContact = { name, phone -> viewModel.createContact(name, phone) },
                                            onUpdateContact = { id, name, phone -> viewModel.updateContact(id, name, phone) },
                                            onDeleteContact = { id -> viewModel.deleteContact(id) },
                                            onToggleFavorite = { contact -> viewModel.toggleFavoriteContact(contact) }
                                        )

                                        NexusDestination.SMS -> SmsScreen(
                                            threads = smsThreads,
                                            activeMessages = activeSmsMessages,
                                            isDefaultSms = isDefaultSms,
                                            initialComposeNumber = smsComposeTarget,
                                            onClearInitialCompose = { smsComposeTarget = null },
                                            onLoadMessages = { threadId -> viewModel.loadSmsMessages(threadId) },
                                            onSendSms = { address, body, threadId -> viewModel.sendSms(address, body, threadId) },
                                            onDeleteThread = { threadId -> viewModel.deleteSmsThread(threadId) },
                                            onReportSpam = { number, cat, note -> viewModel.reportSpam(number, cat, note) },
                                            onRoleUpdated = { viewModel.refreshRolesAndDeviceData() },
                                            typingSoundsEnabled = preferences.typingSoundsEnabled,
                                            soundEffectsEnabled = preferences.soundEffectsEnabled
                                        )

                                        NexusDestination.SETTINGS -> SettingsScreen(
                                            userProfile = userProfile,
                                            preferences = preferences,
                                            blockedEntries = blockedEntries,
                                            backups = backups,
                                            keyFingerprint = viewModel.getKeyFingerprint(),
                                            isDefaultDialer = isDefaultDialer,
                                            isDefaultSms = isDefaultSms,
                                            onUpdateProfilePrivacy = { name, status, lastSeen, online, photo, receipts, syncContacts, discoverable ->
                                                viewModel.updatePrivacySettings(
                                                    displayName = name,
                                                    statusMessage = status,
                                                    lastSeenVisible = lastSeen,
                                                    onlineVisible = online,
                                                    photoVisible = photo,
                                                    readReceiptsEnabled = receipts,
                                                    syncContactsOptIn = syncContacts,
                                                    discoverable = discoverable
                                                )
                                            },
                                            onSetTheme = { viewModel.setThemeMode(it) },
                                            onSetAppLock = { enabled ->
                                                if (enabled && !BiometricLockManager.canAuthenticate(context)) {
                                                    viewModel.postBanner("Configure a device PIN or biometric first in Android Settings")
                                                } else {
                                                    viewModel.setAppLock(enabled)
                                                    if (enabled) sessionUnlocked = true
                                                }
                                            },
                                            onSetHideLockContent = { viewModel.setHideLockContent(it) },
                                            onSetNotificationsEnabled = { viewModel.setNotificationsEnabled(it) },
                                            onSetTypingSounds = { viewModel.setTypingSoundsEnabled(it) },
                                            onSetSoundEffects = { viewModel.setSoundEffectsEnabled(it) },
                                            onSetCallerIdSpamWarn = { viewModel.setCallerIdSpamWarn(it) },
                                            onSetSpeedDial = { digit, phone -> viewModel.setSpeedDial(digit, phone) },
                                            onSetRingtone = { uri -> viewModel.setRingtoneUri(uri) },
                                            onSetLanguage = { tag -> viewModel.setLanguageTag(tag) },
                                            onCreateBackup = { viewModel.createBackup(allConversations) },
                                            onUnblock = { entryId -> viewModel.unblockEntry(entryId) },
                                            onRoleUpdated = { viewModel.refreshRolesAndDeviceData() },
                                            onReopenWizard = { forceShowWizard = true },
                                            onSignOut = { signOutUser(credentialManager, scope) },
                                            onDeleteAccount = { viewModel.deleteAccount { signOutUser(credentialManager, scope) } }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (addContactPrefillNumber != null) {
                QuickAddContactDialog(
                    initialPhone = addContactPrefillNumber.orEmpty(),
                    onDismiss = { addContactPrefillNumber = null },
                    onSave = { name, phone ->
                        viewModel.createContact(name, phone)
                        addContactPrefillNumber = null
                    }
                )
            }

            SplashRevealOverlay(visible = showSplash)
        }
    }
}

@Composable
private fun NavIconWithBadge(
    icon: ImageVector,
    label: String,
    badgeCount: Int
) {
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge(containerColor = MaterialTheme.colorScheme.primary) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}

@Composable
private fun BiometricLockGate(onRetryUnlock: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "App Locked",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp)
                )
            }
            Text(
                text = "Nexus Connect Locked",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Authenticate with biometrics or device credentials to access calls and encrypted messages.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onRetryUnlock,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.height(52.dp).testTag("unlock_biometric_button")
            ) {
                Text("Unlock Nexus Connect")
            }
        }
    }
}

@Composable
private fun QuickAddContactDialog(
    initialPhone: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf(initialPhone) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save to Device Contacts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank() && phone.isNotBlank()) onSave(name.trim(), phone.trim()) },
                enabled = name.isNotBlank() && phone.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SplashRevealOverlay(visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(400))
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = "Nexus Connect Splash",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(42.dp)
                        )
                    }
                    Text(
                        text = "NEXUS CONNECT",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    }
}
