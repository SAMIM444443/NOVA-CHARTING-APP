package com.example.telecom

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.call.InCallActivity
import com.example.notifications.CallActionReceiver

class NexusInCallService : InCallService() {

    private val callbacks = mutableMapOf<Call, Call.Callback>()
    private var activeRingtone: Ringtone? = null

    override fun onCreate() {
        super.onCreate()
        TelecomBridge.attachService(this)
    }

    override fun onDestroy() {
        stopRingtone()
        callbacks.forEach { (call, cb) -> call.unregisterCallback(cb) }
        callbacks.clear()
        TelecomBridge.detachService()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val phoneNumber = call.details.handle?.schemeSpecificPart ?: ""
        val (contactName, photoUri) = lookupContact(phoneNumber)

        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                TelecomBridge.onCallStateChanged(call, state)
                if (state != Call.STATE_RINGING) {
                    stopRingtone()
                    cancelIncomingCallNotification()
                }
            }
        }
        callbacks[call] = callback
        call.registerCallback(callback)

        TelecomBridge.onCallAdded(call, contactName, photoUri, null)

        val isIncoming = call.details.state == Call.STATE_RINGING
        if (isIncoming) {
            startRingtone()
            postIncomingCallNotification(contactName ?: phoneNumber.ifBlank { "Incoming Call" }, phoneNumber)
        }
        launchInCallUi()
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        callbacks.remove(call)?.let { call.unregisterCallback(it) }
        stopRingtone()
        cancelIncomingCallNotification()
        TelecomBridge.onCallRemoved(call)
    }

    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        if (audioState != null) {
            TelecomBridge.onAudioStateChanged(audioState)
        }
    }

    private fun launchInCallUi() {
        val intent = Intent(this, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(InCallActivity.EXTRA_CALL_MODE, InCallActivity.MODE_CARRIER)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // Full-screen notification fallback already handles lock-screen/background launch
        }
    }

    private fun postIncomingCallNotification(title: String, number: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val fullScreenIntent = Intent(this, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(InCallActivity.EXTRA_CALL_MODE, InCallActivity.MODE_CARRIER)
        }
        val fullScreenPending = PendingIntent.getActivity(
            this,
            1001,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(this, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_ANSWER_CARRIER
        }
        val answerPending = PendingIntent.getBroadcast(
            this,
            1002,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rejectIntent = Intent(this, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_REJECT_CARRIER
        }
        val rejectPending = PendingIntent.getBroadcast(
            this,
            1003,
            rejectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = getString(R.string.notification_channel_calls_id)
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_nexus)
            .setContentTitle(title)
            .setContentText(if (number.isNotBlank()) "Incoming carrier call • $number" else "Incoming carrier call")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .addAction(R.drawable.ic_stat_nexus, "Decline", rejectPending)
            .addAction(R.drawable.ic_stat_nexus, "Answer", answerPending)
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(CARRIER_CALL_NOTIF_ID, notification)
    }

    private fun cancelIncomingCallNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.cancel(CARRIER_CALL_NOTIF_ID)
    }

    private fun startRingtone() {
        try {
            if (activeRingtone?.isPlaying == true) return
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            activeRingtone = RingtoneManager.getRingtone(applicationContext, uri)?.apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    isLooping = true
                }
                play()
            }
        } catch (_: Exception) {
        }
    }

    private fun stopRingtone() {
        try {
            activeRingtone?.stop()
        } catch (_: Exception) {
        } finally {
            activeRingtone = null
        }
    }

    private fun lookupContact(phoneNumber: String): Pair<String?, String?> {
        if (phoneNumber.isBlank()) return null to null
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null to null
        }
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phoneNumber))
            contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.PHOTO_URI),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    val photo = cursor.getString(1)
                    name to photo
                } else {
                    null to null
                }
            } ?: (null to null)
        } catch (_: Exception) {
            null to null
        }
    }

    companion object {
        private const val CARRIER_CALL_NOTIF_ID = 4401
    }
}
