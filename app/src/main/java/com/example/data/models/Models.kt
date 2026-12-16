package com.example.data.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class DirectoryUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val handle: String = "",
    val photoUrl: String = "",
    val publicKeyB64: String = "",
    val statusMessage: String = "Available on Nexus Connect",
    val onlineVisible: Boolean = true,
    val discoverable: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val photoUrl: String = "",
    val fcmToken: String = "",
    val lastSeenVisible: Boolean = true,
    val onlineVisible: Boolean = true,
    val photoVisible: Boolean = true,
    val readReceiptsEnabled: Boolean = true,
    val syncContactsOptIn: Boolean = false,
    val discoverable: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BlockedEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val targetId: String = "",
    val phoneNumber: String = "",
    val displayName: String = "",
    val reason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatBackup(
    @DocumentId val id: String = "",
    val userId: String = "",
    val summary: String = "",
    val messageCount: Long = 0L,
    val storagePath: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudCallLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val peerUid: String = "",
    val peerName: String = "",
    val callType: String = "AUDIO", // AUDIO | VIDEO
    val direction: String = "OUTGOING", // INCOMING | OUTGOING | MISSED
    val durationSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val conversationType: String = "DIRECT", // DIRECT | GROUP
    val title: String = "",
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    val pinnedByUids: List<String> = emptyList(),
    val archivedByUids: List<String> = emptyList(),
    val typingUids: List<String> = emptyList(),
    val unreadCounts: Map<String, Long> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val messageType: String = "TEXT", // TEXT | IMAGE | VIDEO | DOCUMENT | VOICE | CONTACT
    val text: String = "",
    val encrypted: Boolean = false,
    val mediaUrl: String = "",
    val mediaName: String = "",
    val mediaDurationMs: Long = 0L,
    val replyToMessageId: String = "",
    val replyToPreview: String = "",
    val forwarded: Boolean = false,
    val edited: Boolean = false,
    val deletedForAll: Boolean = false,
    val reactions: Map<String, String> = emptyMap(),
    val readByUids: List<String> = emptyList(),
    val deliveredToUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SpamReport(
    @DocumentId val id: String = "",
    val reporterUid: String = "",
    val phoneNumber: String = "",
    val category: String = "SPAM", // SPAM | SCAM | TELEMARKETER | ROBOCALL
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

// Device / Telecom / SMS / Contacts Models
data class DeviceContact(
    val id: Long,
    val lookupKey: String,
    val displayName: String,
    val phoneNumbers: List<String>,
    val primaryPhone: String,
    val photoUri: String?,
    val starred: Boolean,
    val timesContacted: Int,
    val lastTimeContacted: Long
)

data class DuplicateContactGroup(
    val normalizedKey: String,
    val reason: String,
    val contacts: List<DeviceContact>
)

data class DeviceCallLog(
    val id: Long,
    val number: String,
    val cachedName: String?,
    val photoUri: String?,
    val callType: Int, // CallLog.Calls.INCOMING_TYPE, OUTGOING_TYPE, MISSED_TYPE, REJECTED_TYPE, BLOCKED_TYPE
    val dateMillis: Long,
    val durationSeconds: Long,
    val simAccountLabel: String?
)

data class SimAccountInfo(
    val id: String,
    val label: String,
    val carrierName: String,
    val subscriptionId: Int,
    val slotIndex: Int
)

data class SmsThread(
    val threadId: Long,
    val address: String,
    val contactName: String?,
    val snippet: String,
    val dateMillis: Long,
    val unreadCount: Int
)

data class SmsMessageItem(
    val id: Long,
    val threadId: Long,
    val address: String,
    val body: String,
    val dateMillis: Long,
    val incoming: Boolean,
    val read: Boolean
)

data class PresenceState(
    val online: Boolean = false,
    val lastSeenMillis: Long = 0L
)

enum class CarrierCallState {
    IDLE,
    DIALING,
    RINGING,
    ACTIVE,
    HOLDING,
    DISCONNECTING,
    DISCONNECTED
}

enum class AudioRouteOption {
    EARPIECE,
    SPEAKER,
    BLUETOOTH
}

data class ActiveCarrierCall(
    val callId: String,
    val phoneNumber: String,
    val callerName: String?,
    val photoUri: String?,
    val state: CarrierCallState,
    val incoming: Boolean,
    val startTimeMillis: Long,
    val muted: Boolean,
    val audioRoute: AudioRouteOption,
    val canHold: Boolean,
    val bluetoothAvailable: Boolean,
    val spamWarning: String? = null
)
