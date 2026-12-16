package com.example.sms

import android.Manifest
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.example.data.models.DeviceContact
import com.example.data.models.SmsMessageItem
import com.example.data.models.SmsThread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SmsRepository(private val context: Context) {

    private val appContext = context.applicationContext

    fun hasReadSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasSendSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun loadSmsThreads(contacts: List<DeviceContact>): List<SmsThread> = withContext(Dispatchers.IO) {
        if (!hasReadSmsPermission()) return@withContext emptyList()
        val contactLookup = contacts.associate { it.primaryPhone.filter { ch -> ch.isDigit() }.takeLast(10) to it.displayName }
        val threads = linkedMapOf<Long, MutableThread>()
        try {
            val projection = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.THREAD_ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.READ
            )
            appContext.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val threadIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val readIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)

                while (cursor.moveToNext()) {
                    val threadId = cursor.getLong(threadIdx)
                    val address = cursor.getString(addrIdx) ?: "Unknown"
                    val body = cursor.getString(bodyIdx) ?: ""
                    val date = cursor.getLong(dateIdx)
                    val isRead = cursor.getInt(readIdx) == 1

                    val existing = threads[threadId]
                    if (existing == null) {
                        val key = address.filter { it.isDigit() }.takeLast(10)
                        threads[threadId] = MutableThread(
                            threadId = threadId,
                            address = address,
                            contactName = if (key.length >= 7) contactLookup[key] else null,
                            snippet = body,
                            dateMillis = date,
                            unreadCount = if (isRead) 0 else 1
                        )
                    } else if (!isRead) {
                        existing.unreadCount += 1
                    }
                }
            }
        } catch (_: Exception) {
        }
        threads.values.map {
            SmsThread(
                threadId = it.threadId,
                address = it.address,
                contactName = it.contactName,
                snippet = it.snippet,
                dateMillis = it.dateMillis,
                unreadCount = it.unreadCount
            )
        }
    }

    suspend fun loadMessagesForThread(threadId: Long): List<SmsMessageItem> = withContext(Dispatchers.IO) {
        if (!hasReadSmsPermission()) return@withContext emptyList()
        val list = mutableListOf<SmsMessageItem>()
        try {
            val projection = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.THREAD_ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE,
                Telephony.Sms.READ
            )
            appContext.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString()),
                "${Telephony.Sms.DATE} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                val readIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)

                while (cursor.moveToNext()) {
                    list.add(
                        SmsMessageItem(
                            id = cursor.getLong(idIdx),
                            threadId = threadId,
                            address = cursor.getString(addrIdx) ?: "",
                            body = cursor.getString(bodyIdx) ?: "",
                            dateMillis = cursor.getLong(dateIdx),
                            incoming = cursor.getInt(typeIdx) == Telephony.Sms.MESSAGE_TYPE_INBOX,
                            read = cursor.getInt(readIdx) == 1
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        list
    }

    suspend fun sendSms(address: String, body: String, subscriptionId: Int? = null): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasSendSmsPermission()) return@withContext Result.failure(SecurityException("SEND_SMS permission required"))
        if (address.isBlank() || body.isBlank()) return@withContext Result.failure(IllegalArgumentException("Recipient and message required"))
        try {
            val smsManager = when {
                subscriptionId != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    appContext.getSystemService(SmsManager::class.java)?.createForSubscriptionId(subscriptionId)
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    appContext.getSystemService(SmsManager::class.java)
                }
                else -> @Suppress("DEPRECATION") SmsManager.getDefault()
            } ?: return@withContext Result.failure(IllegalStateException("SmsManager unavailable"))

            val sentPending = PendingIntent.getBroadcast(
                appContext,
                0,
                Intent("com.nexus.connect.SMS_SENT"),
                PendingIntent.FLAG_IMMUTABLE
            )
            val parts = smsManager.divideMessage(body.trim())
            if (parts.size > 1) {
                val sentIntents = ArrayList(parts.map { sentPending })
                smsManager.sendMultipartTextMessage(address.trim(), null, parts, sentIntents, null)
            } else {
                smsManager.sendTextMessage(address.trim(), null, body.trim(), sentPending, null)
            }

            // If we are the default SMS app, also write into Sent provider
            try {
                if (Telephony.Sms.getDefaultSmsPackage(appContext) == appContext.packageName) {
                    val values = ContentValues().apply {
                        put(Telephony.Sms.ADDRESS, address.trim())
                        put(Telephony.Sms.BODY, body.trim())
                        put(Telephony.Sms.DATE, System.currentTimeMillis())
                        put(Telephony.Sms.READ, 1)
                        put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                    }
                    appContext.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, values)
                }
            } catch (_: Exception) {
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteSmsThread(threadId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val rows = appContext.contentResolver.delete(
                Telephony.Sms.CONTENT_URI,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString())
            )
            if (rows > 0) Result.success(Unit)
            else Result.failure(IllegalStateException("Default SMS role required to delete carrier SMS threads"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private data class MutableThread(
        val threadId: Long,
        val address: String,
        val contactName: String?,
        val snippet: String,
        val dateMillis: Long,
        var unreadCount: Int
    )
}
