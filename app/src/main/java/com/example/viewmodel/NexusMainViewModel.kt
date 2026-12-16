package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.contacts.ContactsRepository
import com.example.data.firebase.NexusFirebaseRepository
import com.example.data.models.BlockedEntry
import com.example.data.models.ChatBackup
import com.example.data.models.ChatMessage
import com.example.data.models.CloudCallLog
import com.example.data.models.Conversation
import com.example.data.models.DeviceCallLog
import com.example.data.models.DeviceContact
import com.example.data.models.DirectoryUser
import com.example.data.models.DuplicateContactGroup
import com.example.data.models.PresenceState
import com.example.data.models.SimAccountInfo
import com.example.data.models.SmsMessageItem
import com.example.data.models.SmsThread
import com.example.data.models.UiState
import com.example.data.models.UserProfile
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.preferences.NexusPreferences
import com.example.media.NexusSoundEffects
import com.example.notifications.NotificationHelper
import com.example.sms.SmsRepository
import com.example.telecom.PhoneController
import com.example.ui.theme.NexusThemeMode
import com.example.webrtc.WebRtcCallManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NexusMainViewModel(
    private val appContext: Context,
    private val firebaseRepo: NexusFirebaseRepository,
    private val prefsRepo: AppPreferencesRepository,
    private val phoneController: PhoneController,
    private val contactsRepo: ContactsRepository,
    private val smsRepo: SmsRepository,
    private val webRtcManager: WebRtcCallManager,
    val currentUserId: String
) : ViewModel() {

    val preferences: StateFlow<NexusPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), NexusPreferences())

    val userProfile: StateFlow<UiState<UserProfile?>> = firebaseRepo.observeUserProfile(currentUserId)
        .toUiStateFlow("Failed to load profile")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val discoverablePeers: StateFlow<UiState<List<DirectoryUser>>> = firebaseRepo.observeDiscoverablePeers()
        .toUiStateFlow("Failed to load Nexus directory")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val conversations: StateFlow<UiState<List<Conversation>>> = firebaseRepo.observeConversations(currentUserId)
        .toUiStateFlow("Failed to load conversations")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val blockedEntries: StateFlow<UiState<List<BlockedEntry>>> = firebaseRepo.observeBlockedEntries(currentUserId)
        .toUiStateFlow("Failed to load blocked list")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val cloudCallLogs: StateFlow<UiState<List<CloudCallLog>>> = firebaseRepo.observeCloudCallLogs(currentUserId)
        .toUiStateFlow("Failed to load cloud call logs")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val backups: StateFlow<UiState<List<ChatBackup>>> = firebaseRepo.observeBackups(currentUserId)
        .toUiStateFlow("Failed to load backups")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _deviceContacts = MutableStateFlow<List<DeviceContact>>(emptyList())
    val deviceContacts: StateFlow<List<DeviceContact>> = _deviceContacts.asStateFlow()

    private val _duplicateContacts = MutableStateFlow<List<DuplicateContactGroup>>(emptyList())
    val duplicateContacts: StateFlow<List<DuplicateContactGroup>> = _duplicateContacts.asStateFlow()

    private val _deviceCallLogs = MutableStateFlow<List<DeviceCallLog>>(emptyList())
    val deviceCallLogs: StateFlow<List<DeviceCallLog>> = _deviceCallLogs.asStateFlow()

    private val _simAccounts = MutableStateFlow<List<SimAccountInfo>>(emptyList())
    val simAccounts: StateFlow<List<SimAccountInfo>> = _simAccounts.asStateFlow()

    private val _smsThreads = MutableStateFlow<List<SmsThread>>(emptyList())
    val smsThreads: StateFlow<List<SmsThread>> = _smsThreads.asStateFlow()

    private val _activeSmsMessages = MutableStateFlow<List<SmsMessageItem>>(emptyList())
    val activeSmsMessages: StateFlow<List<SmsMessageItem>> = _activeSmsMessages.asStateFlow()

    private val _isDefaultDialer = MutableStateFlow(phoneController.isDefaultDialer())
    val isDefaultDialer: StateFlow<Boolean> = _isDefaultDialer.asStateFlow()

    private val _isDefaultSms = MutableStateFlow(phoneController.isDefaultSmsApp())
    val isDefaultSms: StateFlow<Boolean> = _isDefaultSms.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    private var seededConversationNotifs = false
    private val knownConvState = mutableMapOf<String, Pair<Long, String>>()

    init {
        Firebase.auth.currentUser?.let { user ->
            viewModelScope.launch {
                firebaseRepo.ensureUserProfileInitialized(user)
            }
            webRtcManager.startListeningForIncomingCalls(user.uid)
        }
        viewModelScope.launch {
            conversations.collect { state ->
                val list = (state as? UiState.Success)?.data ?: return@collect
                if (!seededConversationNotifs) {
                    list.forEach { c ->
                        knownConvState[c.id] = (c.updatedAt?.toDate()?.time ?: 0L) to c.lastMessageText
                    }
                    seededConversationNotifs = true
                    return@collect
                }
                val prefs = preferences.value
                list.forEach { conv ->
                    val updatedMs = conv.updatedAt?.toDate()?.time ?: 0L
                    val prev = knownConvState[conv.id]
                    knownConvState[conv.id] = updatedMs to conv.lastMessageText
                    val isNewer = prev == null || updatedMs > prev.first || conv.lastMessageText != prev.second
                    val fromOther = conv.lastMessageSenderId.isNotBlank() && conv.lastMessageSenderId != currentUserId
                    val hasUnread = (conv.unreadCounts[currentUserId] ?: 0L) > 0L
                    val isCurrentlyOpen = conv.id == _activeConversationId.value
                    if (isNewer && fromOther && hasUnread && !isCurrentlyOpen && prefs.notificationsEnabled) {
                        val senderDisplay = if (conv.conversationType == "GROUP") {
                            val who = conv.memberNames[conv.lastMessageSenderId] ?: "Someone"
                            "${conv.title.ifBlank { "Group" }} • $who"
                        } else {
                            conv.memberNames[conv.lastMessageSenderId] ?: "Nexus Message"
                        }
                        val preview = conv.lastMessageText.ifBlank { "New encrypted message" }
                        NotificationHelper.showMessageNotification(
                            context = appContext,
                            title = senderDisplay,
                            preview = preview,
                            notificationId = (conv.id.hashCode() and 0x7FFF) + 5000,
                            conversationId = conv.id,
                            isPrivate = prefs.hideLockScreenContent,
                            dedupeKey = "${conv.id}_${updatedMs}_${preview.hashCode()}"
                        )
                        NexusSoundEffects.playReceiveSound(prefs.soundEffectsEnabled)
                    }
                }
            }
        }
        refreshDeviceData()
    }

    fun setActiveConversationId(id: String?) {
        _activeConversationId.value = id
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun postBanner(msg: String) {
        _statusBanner.value = msg
    }

    fun refreshRolesAndDeviceData() {
        _isDefaultDialer.value = phoneController.isDefaultDialer()
        _isDefaultSms.value = phoneController.isDefaultSmsApp()
        refreshDeviceData()
    }

    fun refreshDeviceData() {
        viewModelScope.launch {
            val contacts = contactsRepo.loadContacts()
            _deviceContacts.value = contacts
            _duplicateContacts.value = contactsRepo.findDuplicates(contacts)
            _deviceCallLogs.value = phoneController.loadCallHistory()
            _simAccounts.value = phoneController.getSimAccounts()
            _smsThreads.value = smsRepo.loadSmsThreads(contacts)
        }
    }

    fun getKeyFingerprint(): String = firebaseRepo.getKeyFingerprint()

    fun placeCarrierCall(number: String, simId: String = "") {
        val result = phoneController.placeCarrierCall(number, simId)
        if (result.isFailure) {
            _statusBanner.value = result.exceptionOrNull()?.message ?: "Could not place call"
        }
    }

    fun deleteDeviceCallLog(id: Long) {
        viewModelScope.launch {
            if (phoneController.deleteCallLogEntry(id)) {
                _deviceCallLogs.value = phoneController.loadCallHistory()
                _statusBanner.value = "Call log deleted"
            } else {
                _statusBanner.value = "Call log permission required"
            }
        }
    }

    fun createContact(name: String, phone: String) {
        viewModelScope.launch {
            val res = contactsRepo.createContact(name, phone)
            if (res.isSuccess) {
                refreshDeviceData()
                _statusBanner.value = "Contact saved"
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Failed to save contact"
            }
        }
    }

    fun updateContact(contactId: Long, name: String, phone: String) {
        viewModelScope.launch {
            val res = contactsRepo.updateContact(contactId, name, phone)
            if (res.isSuccess) {
                refreshDeviceData()
                _statusBanner.value = "Contact updated"
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Failed to update contact"
            }
        }
    }

    fun deleteContact(contactId: Long) {
        viewModelScope.launch {
            val res = contactsRepo.deleteContact(contactId)
            if (res.isSuccess) {
                refreshDeviceData()
                _statusBanner.value = "Contact deleted"
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Failed to delete contact"
            }
        }
    }

    fun toggleFavoriteContact(contact: DeviceContact) {
        viewModelScope.launch {
            val res = contactsRepo.setFavorite(contact.id, !contact.starred)
            if (res.isSuccess) {
                refreshDeviceData()
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Write contacts permission required"
            }
        }
    }

    fun loadSmsMessages(threadId: Long) {
        viewModelScope.launch {
            _activeSmsMessages.value = smsRepo.loadMessagesForThread(threadId)
        }
    }

    fun sendSms(address: String, body: String, threadId: Long? = null) {
        viewModelScope.launch {
            val res = smsRepo.sendSms(address, body)
            if (res.isSuccess) {
                refreshDeviceData()
                if (threadId != null) {
                    _activeSmsMessages.value = smsRepo.loadMessagesForThread(threadId)
                }
                _statusBanner.value = "SMS sent via carrier"
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Failed to send SMS"
            }
        }
    }

    fun deleteSmsThread(threadId: Long) {
        viewModelScope.launch {
            val res = smsRepo.deleteSmsThread(threadId)
            if (res.isSuccess) {
                refreshDeviceData()
                _statusBanner.value = "SMS conversation deleted"
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Default SMS role required to delete carrier threads"
            }
        }
    }

    fun observeMessages(conversationId: String): Flow<UiState<List<ChatMessage>>> =
        firebaseRepo.observeMessages(conversationId, currentUserId)
            .toUiStateFlow("Failed to load messages")

    fun observePeerPresence(uid: String): Flow<PresenceState> =
        firebaseRepo.observePresence(uid)

    fun startDirectChat(peer: DirectoryUser, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val name = Firebase.auth.currentUser?.displayName ?: "Nexus User"
            val res = firebaseRepo.getOrCreateDirectConversation(peer, name)
            if (res.isSuccess) {
                onReady(res.getOrThrow())
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Could not open chat"
            }
        }
    }

    fun createGroupChat(title: String, members: List<DirectoryUser>, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val name = Firebase.auth.currentUser?.displayName ?: "Nexus User"
            val res = firebaseRepo.createGroupConversation(title, members, name)
            if (res.isSuccess) {
                onReady(res.getOrThrow())
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Could not create group"
            }
        }
    }

    fun sendChatMessage(
        conversation: Conversation,
        messageType: String,
        text: String,
        mediaUrl: String? = null,
        mediaName: String? = null,
        mediaDurationMs: Long? = null,
        replyToMessageId: String? = null,
        replyToPreview: String? = null,
        forwarded: Boolean = false
    ) {
        viewModelScope.launch {
            val senderName = Firebase.auth.currentUser?.displayName ?: "Nexus User"
            val res = firebaseRepo.sendMessage(
                conversation = conversation,
                senderName = senderName,
                messageType = messageType,
                plaintext = text,
                mediaUrl = mediaUrl,
                mediaName = mediaName,
                mediaDurationMs = mediaDurationMs,
                replyToMessageId = replyToMessageId,
                replyToPreview = replyToPreview,
                forwarded = forwarded
            )
            if (res.isFailure) {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Failed to send message"
            }
        }
    }

    fun uploadAndSendMedia(
        conversation: Conversation,
        uri: Uri,
        messageType: String,
        folder: String,
        fileName: String,
        durationMs: Long? = null
    ) {
        viewModelScope.launch {
            _statusBanner.value = "Uploading media..."
            val uploadRes = firebaseRepo.uploadChatMedia(conversation.id, uri, folder, fileName)
            if (uploadRes.isSuccess) {
                val url = uploadRes.getOrThrow()
                sendChatMessage(
                    conversation = conversation,
                    messageType = messageType,
                    text = fileName,
                    mediaUrl = url,
                    mediaName = fileName,
                    mediaDurationMs = durationMs
                )
                _statusBanner.value = null
            } else {
                _statusBanner.value = uploadRes.exceptionOrNull()?.message ?: "Media upload failed"
            }
        }
    }

    fun editMessage(conversationId: String, messageId: String, newText: String) {
        viewModelScope.launch {
            val res = firebaseRepo.editMessage(conversationId, messageId, newText)
            if (res.isFailure) _statusBanner.value = "Edit failed"
        }
    }

    fun deleteMessageForAll(conversationId: String, messageId: String) {
        viewModelScope.launch {
            val res = firebaseRepo.deleteMessageForAll(conversationId, messageId)
            if (res.isFailure) _statusBanner.value = "Delete failed"
        }
    }

    fun reactToMessage(conversationId: String, message: ChatMessage, emoji: String) {
        viewModelScope.launch {
            firebaseRepo.reactToMessage(conversationId, message, emoji)
        }
    }

    fun markConversationRead(conversation: Conversation, messages: List<ChatMessage>) {
        viewModelScope.launch {
            firebaseRepo.markMessagesRead(conversation, messages)
        }
    }

    fun togglePin(conversation: Conversation) {
        viewModelScope.launch { firebaseRepo.togglePinConversation(conversation) }
    }

    fun toggleArchive(conversation: Conversation) {
        viewModelScope.launch { firebaseRepo.toggleArchiveConversation(conversation) }
    }

    fun setTyping(conversation: Conversation, typing: Boolean) {
        viewModelScope.launch { firebaseRepo.setTypingIndicator(conversation, typing) }
    }

    fun blockUserOrNumber(targetId: String, displayName: String, phoneNumber: String?, reason: String) {
        viewModelScope.launch {
            if (!phoneNumber.isNullOrBlank()) {
                phoneController.blockNumberViaSystem(phoneNumber)
            }
            val res = firebaseRepo.blockTarget(targetId, displayName, phoneNumber, reason)
            _statusBanner.value = if (res.isSuccess) "$displayName blocked" else "Failed to block"
        }
    }

    fun unblockEntry(entryId: String) {
        viewModelScope.launch {
            val res = firebaseRepo.unblockTarget(entryId)
            if (res.isSuccess) _statusBanner.value = "Unblocked"
        }
    }

    fun reportSpam(phoneNumber: String, category: String, note: String) {
        viewModelScope.launch {
            val res = firebaseRepo.reportSpamNumber(phoneNumber, category, note)
            _statusBanner.value = if (res.isSuccess) "Spam report submitted" else "Failed to submit report"
        }
    }

    fun reportAbuse(targetUid: String, conversationId: String, reason: String) {
        viewModelScope.launch {
            val res = firebaseRepo.reportUserAbuse(targetUid, conversationId, reason)
            _statusBanner.value = if (res.isSuccess) "User reported for review" else "Report failed"
        }
    }

    fun updatePrivacySettings(
        displayName: String,
        statusMessage: String,
        lastSeenVisible: Boolean,
        onlineVisible: Boolean,
        photoVisible: Boolean,
        readReceiptsEnabled: Boolean,
        syncContactsOptIn: Boolean,
        discoverable: Boolean
    ) {
        viewModelScope.launch {
            val res = firebaseRepo.updatePrivacyAndProfile(
                displayName = displayName,
                statusMessage = statusMessage,
                lastSeenVisible = lastSeenVisible,
                onlineVisible = onlineVisible,
                photoVisible = photoVisible,
                readReceiptsEnabled = readReceiptsEnabled,
                syncContactsOptIn = syncContactsOptIn,
                discoverable = discoverable
            )
            _statusBanner.value = if (res.isSuccess) "Privacy & profile updated" else "Update failed"
        }
    }

    fun createBackup(currentConversations: List<Conversation>) {
        viewModelScope.launch {
            _statusBanner.value = "Encrypting chat backup..."
            val res = firebaseRepo.createEncryptedBackup(currentConversations)
            _statusBanner.value = if (res.isSuccess) "Encrypted backup saved" else "Backup failed"
        }
    }

    fun deleteAccount(onDeleted: () -> Unit) {
        viewModelScope.launch {
            val res = firebaseRepo.deleteAccountData()
            if (res.isSuccess) onDeleted() else _statusBanner.value = res.exceptionOrNull()?.message ?: "Account deletion failed"
        }
    }

    // Preferences Actions
    fun completeOnboarding() { viewModelScope.launch { prefsRepo.setOnboardingCompleted(true) } }
    fun setThemeMode(mode: NexusThemeMode) { viewModelScope.launch { prefsRepo.setThemeMode(mode) } }
    fun setAppLock(enabled: Boolean) { viewModelScope.launch { prefsRepo.setAppLockEnabled(enabled) } }
    fun setHideLockContent(hide: Boolean) { viewModelScope.launch { prefsRepo.setHideLockScreenContent(hide) } }
    fun setDefaultSim(simId: String) { viewModelScope.launch { prefsRepo.setDefaultSimId(simId) } }
    fun setRingtoneUri(uri: String) { viewModelScope.launch { prefsRepo.setRingtoneUri(uri) } }
    fun setLanguageTag(tag: String) { viewModelScope.launch { prefsRepo.setLanguageTag(tag) } }
    fun setCallerIdSpamWarn(enabled: Boolean) { viewModelScope.launch { prefsRepo.setCallerIdSpamWarn(enabled) } }
    fun setNotificationsEnabled(enabled: Boolean) { viewModelScope.launch { prefsRepo.setNotificationsEnabled(enabled) } }
    fun setTypingSoundsEnabled(enabled: Boolean) { viewModelScope.launch { prefsRepo.setTypingSoundsEnabled(enabled) } }
    fun setSoundEffectsEnabled(enabled: Boolean) { viewModelScope.launch { prefsRepo.setSoundEffectsEnabled(enabled) } }
    fun setSpeedDial(digit: String, phone: String) { viewModelScope.launch { prefsRepo.setSpeedDial(digit, phone) } }

    fun startWebRtcCall(peerUid: String, peerName: String, peerPhoto: String, isVideo: Boolean, isGroup: Boolean = false): String? {
        return webRtcManager.startOutgoingCall(peerUid, peerName, peerPhoto, isVideo, isGroup)
    }

    override fun onCleared() {
        super.onCleared()
        firebaseRepo.setOnlinePresence(currentUserId, false)
    }

    private fun <T> Flow<T>.toUiStateFlow(fallbackMsg: String): Flow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, fallbackMsg, root)
                emit(UiState.Error(root.message ?: fallbackMsg))
            }

    companion object {
        private const val TAG = "NexusMainVM"

        fun create(context: Context, userId: String): NexusMainViewModel {
            val appCtx = context.applicationContext
            return NexusMainViewModel(
                appContext = appCtx,
                firebaseRepo = NexusFirebaseRepository(appCtx),
                prefsRepo = AppPreferencesRepository(appCtx),
                phoneController = PhoneController(appCtx),
                contactsRepo = ContactsRepository(appCtx),
                smsRepo = SmsRepository(appCtx),
                webRtcManager = WebRtcCallManager.getInstance(appCtx),
                currentUserId = userId
            )
        }
    }
}
