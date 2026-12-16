package com.example.notifications

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.call.InCallActivity
import com.example.telecom.TelecomBridge
import com.example.webrtc.WebRtcCallManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Collections

object NotificationHelper {

    const val KEY_QUICK_REPLY = "key_quick_reply"
    private val recentIds = Collections.synchronizedSet(linkedSetOf<String>())

    private fun canNotify(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun markUnique(dedupeKey: String): Boolean {
        if (recentIds.contains(dedupeKey)) return false
        if (recentIds.size > 100) {
            recentIds.clear()
        }
        recentIds.add(dedupeKey)
        return true
    }

    fun showMessageNotification(
        context: Context,
        title: String,
        preview: String,
        notificationId: Int,
        conversationId: String = "",
        isPrivate: Boolean = true,
        dedupeKey: String? = null
    ) {
        if (!canNotify(context)) return
        if (dedupeKey != null && !markUnique(dedupeKey)) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (conversationId.isNotBlank()) putExtra("conversationId", conversationId)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = context.getString(R.string.notification_channel_messages_id)
        val displayPreview = if (isPrivate) "New encrypted message" else preview

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_nexus)
            .setContentTitle(title)
            .setContentText(preview)
            .setVisibility(if (isPrivate) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setPublicVersion(
                NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_stat_nexus)
                    .setContentTitle("Nexus Connect")
                    .setContentText(displayPreview)
                    .build()
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            .setDefaults(NotificationCompat.DEFAULT_VIBRATE)
            .setAutoCancel(true)
            .setContentIntent(contentPending)

        if (conversationId.isNotBlank()) {
            val remoteInput = RemoteInput.Builder(KEY_QUICK_REPLY)
                .setLabel("Reply")
                .build()
            val replyIntent = Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_QUICK_REPLY
                putExtra(CallActionReceiver.EXTRA_CONVERSATION_ID, conversationId)
                putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val replyPending = PendingIntent.getBroadcast(context, notificationId + 100, replyIntent, replyFlags)
            val action = NotificationCompat.Action.Builder(R.drawable.ic_stat_nexus, "Reply", replyPending)
                .addRemoteInput(remoteInput)
                .build()
            builder.addAction(action)
        }

        context.getSystemService(NotificationManager::class.java)?.notify(notificationId, builder.build())
    }

    fun showIncomingWebRtcCallNotification(
        context: Context,
        callId: String,
        callerName: String,
        isVideo: Boolean
    ) {
        if (!canNotify(context)) return
        if (!markUnique("webrtc_$callId")) return

        val fullScreenIntent = Intent(context, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(InCallActivity.EXTRA_CALL_MODE, InCallActivity.MODE_WEBRTC)
            putExtra(InCallActivity.EXTRA_WEBRTC_CALL_ID, callId)
        }
        val fullScreenPending = PendingIntent.getActivity(
            context,
            2001,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val acceptIntent = Intent(context, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_ACCEPT_WEBRTC
            putExtra(CallActionReceiver.EXTRA_CALL_ID, callId)
        }
        val acceptPending = PendingIntent.getBroadcast(
            context,
            2002,
            acceptIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rejectIntent = Intent(context, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_REJECT_WEBRTC
            putExtra(CallActionReceiver.EXTRA_CALL_ID, callId)
        }
        val rejectPending = PendingIntent.getBroadcast(
            context,
            2003,
            rejectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = context.getString(R.string.notification_channel_calls_id)
        val label = if (isVideo) "Incoming Nexus Video Call" else "Incoming Nexus Audio Call"
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_nexus)
            .setContentTitle(callerName)
            .setContentText(label)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .addAction(R.drawable.ic_stat_nexus, "Decline", rejectPending)
            .addAction(R.drawable.ic_stat_nexus, "Accept", acceptPending)
            .build()

        context.getSystemService(NotificationManager::class.java)?.notify(WEBRTC_CALL_NOTIF_ID, notification)
    }

    fun cancelWebRtcCallNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(WEBRTC_CALL_NOTIF_ID)
    }

    fun showMissedCallNotification(context: Context, caller: String, typeLabel: String) {
        if (!canNotify(context)) return
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            3001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val channelId = context.getString(R.string.notification_channel_missed_id)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_nexus)
            .setContentTitle("Missed $typeLabel")
            .setContentText(caller)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        context.getSystemService(NotificationManager::class.java)?.notify((caller.hashCode() and 0x7FFF) + 9000, notification)
    }

    private const val WEBRTC_CALL_NOTIF_ID = 4402
}

class NexusMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val uid = Firebase.auth.currentUser?.uid ?: return
        val dbId = getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(dbId)
        db.collection("users").document(uid).update(
            mapOf(
                "fcmToken" to token,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val type = data["type"] ?: "CHAT"
        val dedupe = message.messageId ?: data["dedupeId"]

        when (type) {
            "WEBRTC_CALL" -> {
                val callId = data["callId"] ?: return
                val callerName = data["callerName"] ?: "Nexus Caller"
                val isVideo = data["callType"] == "VIDEO"
                NotificationHelper.showIncomingWebRtcCallNotification(this, callId, callerName, isVideo)
            }
            "MISSED_CALL" -> {
                val caller = data["callerName"] ?: "Unknown"
                NotificationHelper.showMissedCallNotification(this, caller, data["callType"] ?: "Call")
            }
            else -> {
                val title = data["title"] ?: message.notification?.title ?: "Nexus Connect"
                val body = data["body"] ?: message.notification?.body ?: "New message"
                val convId = data["conversationId"] ?: ""
                NotificationHelper.showMessageNotification(
                    context = this,
                    title = title,
                    preview = body,
                    notificationId = (convId.ifBlank { title }.hashCode() and 0x7FFF) + 5000,
                    conversationId = convId,
                    isPrivate = true,
                    dedupeKey = dedupe
                )
            }
        }
    }
}

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_ANSWER_CARRIER -> {
                TelecomBridge.answerCall()
                context.getSystemService(NotificationManager::class.java)?.cancel(4401)
                context.startActivity(
                    Intent(context, InCallActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(InCallActivity.EXTRA_CALL_MODE, InCallActivity.MODE_CARRIER)
                    }
                )
            }
            ACTION_REJECT_CARRIER -> {
                TelecomBridge.rejectOrEndCall()
                context.getSystemService(NotificationManager::class.java)?.cancel(4401)
            }
            ACTION_ACCEPT_WEBRTC -> {
                val callId = intent.getStringExtra(EXTRA_CALL_ID) ?: return
                NotificationHelper.cancelWebRtcCallNotification(context)
                context.startActivity(
                    Intent(context, InCallActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(InCallActivity.EXTRA_CALL_MODE, InCallActivity.MODE_WEBRTC)
                        putExtra(InCallActivity.EXTRA_WEBRTC_CALL_ID, callId)
                        putExtra(InCallActivity.EXTRA_AUTO_ACCEPT, true)
                    }
                )
            }
            ACTION_REJECT_WEBRTC -> {
                val callId = intent.getStringExtra(EXTRA_CALL_ID) ?: return
                NotificationHelper.cancelWebRtcCallNotification(context)
                WebRtcCallManager.getInstance(context).rejectIncomingCall(callId)
            }
            ACTION_QUICK_REPLY -> {
                val replyBundle = RemoteInput.getResultsFromIntent(intent) ?: return
                val replyText = replyBundle.getCharSequence(NotificationHelper.KEY_QUICK_REPLY)?.toString()?.trim()
                val convId = intent.getStringExtra(EXTRA_CONVERSATION_ID) ?: return
                val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
                if (!replyText.isNullOrBlank()) {
                    val uid = Firebase.auth.currentUser?.uid ?: return
                    val senderName = Firebase.auth.currentUser?.displayName ?: "Me"
                    val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
                    val pendingResult = goAsync()
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            val convSnap = db.collection("conversations").document(convId).get().await()
                            val members = (convSnap.get("memberUids") as? List<*>)?.filterIsInstance<String>() ?: listOf(uid)
                            val msgData = mapOf(
                                "senderId" to uid,
                                "senderName" to senderName,
                                "memberUids" to members,
                                "messageType" to "TEXT",
                                "text" to replyText,
                                "encrypted" to false,
                                "forwarded" to false,
                                "edited" to false,
                                "deletedForAll" to false,
                                "reactions" to emptyMap<String, String>(),
                                "readByUids" to listOf(uid),
                                "deliveredToUids" to listOf(uid),
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            db.collection("conversations").document(convId).collection("messages").document().set(msgData).await()
                            db.collection("conversations").document(convId).update(
                                mapOf(
                                    "lastMessageText" to replyText.take(120),
                                    "lastMessageSenderId" to uid,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                            if (notifId > 0) {
                                context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                            }
                        } catch (_: Exception) {
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_ANSWER_CARRIER = "com.nexus.connect.ACTION_ANSWER_CARRIER"
        const val ACTION_REJECT_CARRIER = "com.nexus.connect.ACTION_REJECT_CARRIER"
        const val ACTION_ACCEPT_WEBRTC = "com.nexus.connect.ACTION_ACCEPT_WEBRTC"
        const val ACTION_REJECT_WEBRTC = "com.nexus.connect.ACTION_REJECT_WEBRTC"
        const val ACTION_QUICK_REPLY = "com.nexus.connect.ACTION_QUICK_REPLY"
        const val EXTRA_CALL_ID = "extra_call_id"
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
