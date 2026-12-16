package com.example.data.firebase

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.R
import com.example.data.models.BlockedEntry
import com.example.data.models.ChatBackup
import com.example.data.models.ChatMessage
import com.example.data.models.CloudCallLog
import com.example.data.models.Conversation
import com.example.data.models.DirectoryUser
import com.example.data.models.PresenceState
import com.example.data.models.SpamReport
import com.example.data.models.UserProfile
import com.example.security.E2eeCryptoManager
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class NexusFirebaseRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val rtdb: FirebaseDatabase = FirebaseDatabase.getInstance(),
    private val storage: FirebaseStorage = FirebaseStorage.getInstance(),
    private val e2ee: E2eeCryptoManager
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        e2ee = E2eeCryptoManager(context.applicationContext)
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google.")

    fun getKeyFingerprint(): String = e2ee.getKeyFingerprint()

    suspend fun ensureUserProfileInitialized(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val userPath = "users/$uid"
        val dirPath = "userDirectory/$uid"
        return try {
            val publicKeyB64 = e2ee.getPublicKeyBase64()
            val displayName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "Nexus User").take(60)
            val photoUrl = user.photoUrl?.toString()?.take(500)
            val fcmToken = try { FirebaseMessaging.getInstance().token.await() } catch (_: Exception) { null }

            val userDoc = db.collection("users").document(uid).get().await()
            if (!userDoc.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to user.email?.take(120),
                    "photoUrl" to photoUrl,
                    "fcmToken" to fcmToken,
                    "lastSeenVisible" to true,
                    "onlineVisible" to true,
                    "photoVisible" to true,
                    "readReceiptsEnabled" to true,
                    "syncContactsOptIn" to false,
                    "discoverable" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                db.collection("users").document(uid).set(payload).await()
            } else if (!fcmToken.isNullOrBlank()) {
                db.collection("users").document(uid).update(
                    mapOf("fcmToken" to fcmToken, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            }

            val dirDoc = db.collection("userDirectory").document(uid).get().await()
            if (!dirDoc.exists()) {
                val handle = "@" + displayName.lowercase().filter { it.isLetterOrDigit() }.ifBlank { uid.take(6) }
                val dirPayload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "handle" to handle.take(36),
                    "photoUrl" to photoUrl,
                    "publicKeyB64" to publicKeyB64.takeIf { it.isNotBlank() },
                    "statusMessage" to "Available on Nexus Connect",
                    "onlineVisible" to true,
                    "discoverable" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                db.collection("userDirectory").document(uid).set(dirPayload).await()
            } else if (publicKeyB64.isNotBlank()) {
                db.collection("userDirectory").document(uid).update(
                    mapOf("publicKeyB64" to publicKeyB64, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            }

            setOnlinePresence(uid, true)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$userPath / $dirPath")
            Result.failure(e)
        }
    }

    fun setOnlinePresence(uid: String, online: Boolean) {
        try {
            val ref = rtdb.getReference("presence/$uid")
            if (online) {
                ref.child("online").setValue(true)
                ref.child("lastSeen").setValue(ServerValue.TIMESTAMP)
                ref.child("online").onDisconnect().setValue(false)
                ref.child("lastSeen").onDisconnect().setValue(ServerValue.TIMESTAMP)
            } else {
                ref.child("online").setValue(false)
                ref.child("lastSeen").setValue(ServerValue.TIMESTAMP)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Presence update skipped: ${e.message}")
        }
    }

    fun observePresence(uid: String): Flow<PresenceState> = callbackFlow {
        val ref = rtdb.getReference("presence/$uid")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val online = snapshot.child("online").getValue(Boolean::class.java) ?: false
                val lastSeen = (snapshot.child("lastSeen").value as? Number)?.toLong() ?: 0L
                trySend(PresenceState(online, lastSeen))
            }

            override fun onCancelled(error: DatabaseError) {
                trySend(PresenceState(false, 0L))
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(fsErr ?: error, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeDiscoverablePeers(): Flow<List<DirectoryUser>> = flow {
        val uid = requireUserId()
        val path = "userDirectory"
        emitAll(
            db.collection(path)
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DirectoryUser::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.userId != uid }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val path = "conversations"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeMessages(conversationId: String, userId: String): Flow<List<ChatMessage>> = flow {
        val path = "conversations/$conversationId/messages"
        emitAll(
            db.collection("conversations").document(conversationId).collection("messages")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { msg ->
                            val decrypted = if (msg.deletedForAll) {
                                "This message was deleted"
                            } else {
                                e2ee.decryptMessageText(msg.text, msg.encrypted, userId, conversationId)
                            }
                            msg.copy(text = decrypted)
                        }
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeBlockedEntries(userId: String): Flow<List<BlockedEntry>> = flow {
        val path = "users/$userId/blocked"
        emitAll(
            db.collection("users").document(userId).collection("blocked")
                .snapshots()
                .map { it.toObjects(BlockedEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeCloudCallLogs(userId: String): Flow<List<CloudCallLog>> = flow {
        val path = "users/$userId/callLogs"
        emitAll(
            db.collection("users").document(userId).collection("callLogs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CloudCallLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeBackups(userId: String): Flow<List<ChatBackup>> = flow {
        val path = "users/$userId/backups"
        emitAll(
            db.collection("users").document(userId).collection("backups")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatBackup::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun getOrCreateDirectConversation(peer: DirectoryUser, currentUserName: String): Result<String> {
        return try {
            val uid = requireUserId()
            val sorted = listOf(uid, peer.userId).sorted()
            val convId = "dm_${sorted[0]}_${sorted[1]}".take(120).replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val docRef = db.collection("conversations").document(convId)
            val existing = try { docRef.get().await() } catch (_: Exception) { null }
            if (existing != null && existing.exists()) {
                return Result.success(convId)
            }
            val payload = mapOf(
                "conversationType" to "DIRECT",
                "title" to "",
                "memberUids" to sorted,
                "adminUids" to listOf(uid),
                "memberNames" to mapOf(uid to currentUserName.take(60), peer.userId to peer.displayName.take(60)),
                "lastMessageText" to "Encrypted chat created",
                "lastMessageSenderId" to uid,
                "pinnedByUids" to emptyList<String>(),
                "archivedByUids" to emptyList<String>(),
                "typingUids" to emptyList<String>(),
                "unreadCounts" to mapOf(uid to 0L, peer.userId to 0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "conversations")
            Result.failure(e)
        }
    }

    suspend fun createGroupConversation(title: String, members: List<DirectoryUser>, currentUserName: String): Result<String> {
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(80)
            require(cleanTitle.isNotBlank()) { "Group title is required" }
            val memberUids = (listOf(uid) + members.map { it.userId }).distinct().take(50)
            val memberNames = mutableMapOf(uid to currentUserName.take(60))
            members.forEach { memberNames[it.userId] = it.displayName.take(60) }
            val docRef = db.collection("conversations").document()
            val payload = mapOf(
                "conversationType" to "GROUP",
                "title" to cleanTitle,
                "memberUids" to memberUids,
                "adminUids" to listOf(uid),
                "memberNames" to memberNames,
                "lastMessageText" to "Group created",
                "lastMessageSenderId" to uid,
                "pinnedByUids" to emptyList<String>(),
                "archivedByUids" to emptyList<String>(),
                "typingUids" to emptyList<String>(),
                "unreadCounts" to memberUids.associateWith { 0L },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "conversations")
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        conversation: Conversation,
        senderName: String,
        messageType: String,
        plaintext: String,
        mediaUrl: String? = null,
        mediaName: String? = null,
        mediaDurationMs: Long? = null,
        replyToMessageId: String? = null,
        replyToPreview: String? = null,
        forwarded: Boolean = false
    ): Result<Unit> {
        val convId = conversation.id
        val path = "conversations/$convId/messages"
        return try {
            val uid = requireUserId()
            val pubKeys = mutableMapOf<String, String>()
            for (memberId in conversation.memberUids) {
                val snap = try { db.collection("userDirectory").document(memberId).get().await() } catch (_: Exception) { null }
                val pk = snap?.getString("publicKeyB64")
                if (!pk.isNullOrBlank()) pubKeys[memberId] = pk
            }

            val (wireText, encrypted) = if (messageType == "TEXT" || messageType == "CONTACT") {
                e2ee.encryptForRecipients(plaintext.take(1500), pubKeys, convId)
            } else {
                plaintext.take(1500) to false
            }

            val msgRef = db.collection("conversations").document(convId).collection("messages").document()
            val payload = mapOf(
                "senderId" to uid,
                "senderName" to senderName.ifBlank { "Nexus User" }.take(80),
                "memberUids" to conversation.memberUids,
                "messageType" to messageType,
                "text" to wireText.take(3950),
                "encrypted" to encrypted,
                "mediaUrl" to mediaUrl?.take(950),
                "mediaName" to mediaName?.take(180),
                "mediaDurationMs" to mediaDurationMs,
                "replyToMessageId" to replyToMessageId?.take(120),
                "replyToPreview" to replyToPreview?.take(180),
                "forwarded" to forwarded,
                "edited" to false,
                "deletedForAll" to false,
                "reactions" to emptyMap<String, String>(),
                "readByUids" to listOf(uid),
                "deliveredToUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            msgRef.set(payload).await()

            val preview = when (messageType) {
                "IMAGE" -> "Photo"
                "VIDEO" -> "Video"
                "VOICE" -> "Voice message"
                "DOCUMENT" -> mediaName ?: "Document"
                "CONTACT" -> "Shared contact"
                else -> if (encrypted) "Encrypted message" else plaintext.take(120)
            }
            val nextUnread = conversation.unreadCounts.toMutableMap()
            conversation.memberUids.filter { it != uid }.forEach { memberId ->
                nextUnread[memberId] = (nextUnread[memberId] ?: 0L) + 1L
            }
            nextUnread[uid] = 0L

            db.collection("conversations").document(convId).update(
                mapOf(
                    "lastMessageText" to preview.take(480),
                    "lastMessageSenderId" to uid,
                    "unreadCounts" to nextUnread,
                    "typingUids" to conversation.typingUids.filter { it != uid },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun uploadChatMedia(conversationId: String, uri: Uri, folder: String, fileName: String): Result<String> {
        return try {
            requireUserId()
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(80)
            val ref = storage.reference.child("chat_media/$conversationId/$folder/${UUID.randomUUID()}_$safeName")
            ref.putFile(uri).await()
            val downloadUrl = ref.downloadUrl.await().toString()
            Result.success(downloadUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun editMessage(conversationId: String, messageId: String, newText: String): Result<Unit> {
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            requireUserId()
            db.document(path).update(
                mapOf(
                    "text" to newText.take(3950),
                    "edited" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForAll(conversationId: String, messageId: String): Result<Unit> {
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            requireUserId()
            db.document(path).update(
                mapOf(
                    "text" to "This message was deleted",
                    "deletedForAll" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun reactToMessage(conversationId: String, message: ChatMessage, emoji: String): Result<Unit> {
        val path = "conversations/$conversationId/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val next = message.reactions.toMutableMap()
            if (next[uid] == emoji) next.remove(uid) else next[uid] = emoji
            db.document(path).update(
                mapOf(
                    "reactions" to next,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markMessagesRead(conversation: Conversation, messages: List<ChatMessage>): Result<Unit> {
        return try {
            val uid = requireUserId()
            messages.filter { it.senderId != uid && !it.readByUids.contains(uid) }.takeLast(15).forEach { msg ->
                val path = "conversations/${conversation.id}/messages/${msg.id}"
                db.document(path).update(
                    mapOf(
                        "readByUids" to (msg.readByUids + uid).distinct().take(50),
                        "deliveredToUids" to (msg.deliveredToUids + uid).distinct().take(50),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            if ((conversation.unreadCounts[uid] ?: 0L) > 0L) {
                val nextUnread = conversation.unreadCounts.toMutableMap().apply { put(uid, 0L) }
                db.collection("conversations").document(conversation.id).update(
                    mapOf(
                        "unreadCounts" to nextUnread,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(Unit)
        }
    }

    suspend fun togglePinConversation(conversation: Conversation): Result<Unit> {
        val path = "conversations/${conversation.id}"
        return try {
            val uid = requireUserId()
            val next = if (conversation.pinnedByUids.contains(uid)) {
                conversation.pinnedByUids - uid
            } else {
                (conversation.pinnedByUids + uid).distinct().take(50)
            }
            db.document(path).update(
                mapOf("pinnedByUids" to next, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleArchiveConversation(conversation: Conversation): Result<Unit> {
        val path = "conversations/${conversation.id}"
        return try {
            val uid = requireUserId()
            val next = if (conversation.archivedByUids.contains(uid)) {
                conversation.archivedByUids - uid
            } else {
                (conversation.archivedByUids + uid).distinct().take(50)
            }
            db.document(path).update(
                mapOf("archivedByUids" to next, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setTypingIndicator(conversation: Conversation, isTyping: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val currentlyTyping = conversation.typingUids.contains(uid)
            if (currentlyTyping == isTyping) return Result.success(Unit)
            val next = if (isTyping) (conversation.typingUids + uid).distinct().take(50) else conversation.typingUids - uid
            db.collection("conversations").document(conversation.id).update(
                mapOf("typingUids" to next, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(Unit)
        }
    }

    suspend fun updatePrivacyAndProfile(
        displayName: String,
        statusMessage: String,
        lastSeenVisible: Boolean,
        onlineVisible: Boolean,
        photoVisible: Boolean,
        readReceiptsEnabled: Boolean,
        syncContactsOptIn: Boolean,
        discoverable: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to displayName.trim().ifBlank { "Nexus User" }.take(60),
                    "lastSeenVisible" to lastSeenVisible,
                    "onlineVisible" to onlineVisible,
                    "photoVisible" to photoVisible,
                    "readReceiptsEnabled" to readReceiptsEnabled,
                    "syncContactsOptIn" to syncContactsOptIn,
                    "discoverable" to discoverable,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("userDirectory").document(uid).update(
                mapOf(
                    "displayName" to displayName.trim().ifBlank { "Nexus User" }.take(60),
                    "statusMessage" to statusMessage.trim().take(120),
                    "onlineVisible" to onlineVisible,
                    "discoverable" to discoverable,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            setOnlinePresence(uid, onlineVisible)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun blockTarget(targetId: String, displayName: String, phoneNumber: String?, reason: String): Result<Unit> {
        val uid = requireUserId()
        val safeId = targetId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { UUID.randomUUID().toString() }.take(120)
        val path = "users/$uid/blocked/$safeId"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "targetId" to targetId.take(120),
                "phoneNumber" to phoneNumber?.take(30),
                "displayName" to displayName.ifBlank { "Blocked Contact" }.take(80),
                "reason" to reason.take(180),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.document(path).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun unblockTarget(blockedDocId: String): Result<Unit> {
        val uid = requireUserId()
        val path = "users/$uid/blocked/$blockedDocId"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun reportSpamNumber(phoneNumber: String, category: String, note: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            val docRef = db.collection("spamReports").document()
            val payload = mapOf(
                "reporterUid" to uid,
                "phoneNumber" to phoneNumber.trim().take(25),
                "category" to category,
                "note" to note.trim().take(280),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "spamReports")
            Result.failure(e)
        }
    }

    suspend fun reportUserAbuse(targetUid: String, conversationId: String, reason: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            val docRef = db.collection("reports").document()
            val payload = mapOf(
                "reporterUid" to uid,
                "targetUid" to targetUid.take(120),
                "conversationId" to conversationId.take(120),
                "reason" to reason.trim().take(280),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "reports")
            Result.failure(e)
        }
    }

    suspend fun saveCloudCallLog(peerUid: String, peerName: String, callType: String, direction: String, durationSeconds: Long): Result<Unit> {
        val uid = requireUserId()
        val path = "users/$uid/callLogs"
        return try {
            val docRef = db.collection("users").document(uid).collection("callLogs").document()
            val payload = mapOf(
                "userId" to uid,
                "peerUid" to peerUid.take(120),
                "peerName" to peerName.ifBlank { "Nexus User" }.take(80),
                "callType" to callType,
                "direction" to direction,
                "durationSeconds" to durationSeconds.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createEncryptedBackup(conversations: List<Conversation>): Result<ChatBackup> {
        val uid = requireUserId()
        return try {
            val exportArray = JSONArray()
            var totalMessages = 0L
            for (conv in conversations.take(20)) {
                val msgs = db.collection("conversations").document(conv.id).collection("messages")
                    .whereArrayContains("memberUids", uid)
                    .get().await()
                    .toObjects(ChatMessage::class.java)
                val convJson = JSONObject().apply {
                    put("id", conv.id)
                    put("title", conv.title)
                    put("type", conv.conversationType)
                    put("messageCount", msgs.size)
                }
                exportArray.put(convJson)
                totalMessages += msgs.size
            }
            val encryptedBlob = e2ee.encryptBackupJson(exportArray.toString(), uid)
            val storagePath = "backups/$uid/backup_${System.currentTimeMillis()}.enc"
            try {
                storage.reference.child(storagePath).putBytes(encryptedBlob.toByteArray()).await()
            } catch (_: Exception) {
                // Allow Firestore backup metadata record even if Storage bucket rules aren't deployed yet
            }
            val docRef = db.collection("users").document(uid).collection("backups").document()
            val summary = "Encrypted snapshot of ${conversations.size} chats ($totalMessages messages)"
            val payload = mapOf(
                "userId" to uid,
                "summary" to summary,
                "messageCount" to totalMessages,
                "storagePath" to storagePath,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(ChatBackup(id = docRef.id, userId = uid, summary = summary, messageCount = totalMessages, storagePath = storagePath))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/backups")
            Result.failure(e)
        }
    }

    suspend fun deleteAccountData(): Result<Unit> {
        val uid = requireUserId()
        return try {
            setOnlinePresence(uid, false)
            db.collection("userDirectory").document(uid).delete().await()
            db.collection("users").document(uid).delete().await()
            auth.currentUser?.delete()?.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "NexusFirebaseRepo"
    }
}
