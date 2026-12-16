package com.example.sms

import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony
import android.telephony.SmsManager
import com.example.notifications.NotificationHelper

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION &&
            intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION
        ) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val sender = messages.firstOrNull()?.displayOriginatingAddress ?: "Unknown"
        val body = messages.joinToString("") { it.messageBody ?: "" }
        val timestamp = messages.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()

        // Persist to Telephony.Sms.Inbox if this app is the Default SMS app
        if (intent.action == Telephony.Sms.Intents.SMS_DELIVER_ACTION &&
            Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
        ) {
            try {
                val values = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, sender)
                    put(Telephony.Sms.BODY, body)
                    put(Telephony.Sms.DATE, timestamp)
                    put(Telephony.Sms.READ, 0)
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
                }
                context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
            } catch (_: Exception) {
            }
        }

        NotificationHelper.showMessageNotification(
            context = context,
            title = "SMS • $sender",
            preview = body,
            notificationId = (sender.hashCode() and 0x7FFF) + 6000,
            isPrivate = false
        )
    }
}

class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Required receiver declaration for RoleManager.ROLE_SMS eligibility
    }
}

class RespondViaMessageService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uri = intent?.data
        val recipient = uri?.schemeSpecificPart
        val message = intent?.getStringExtra(Intent.EXTRA_TEXT)
        if (!recipient.isNullOrBlank() && !message.isNullOrBlank()) {
            try {
                @Suppress("DEPRECATION")
                val smsManager = SmsManager.getDefault()
                smsManager.sendTextMessage(recipient, null, message, null, null)
            } catch (_: Exception) {
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
