package com.example.telecom

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.example.data.models.DeviceCallLog
import com.example.data.models.DeviceContact
import com.example.data.models.SimAccountInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PhoneController(private val context: Context) {

    private val appContext = context.applicationContext

    fun isDefaultDialer(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = appContext.getSystemService(RoleManager::class.java)
            rm?.isRoleHeld(RoleManager.ROLE_DIALER) == true
        } else {
            val tm = appContext.getSystemService(TelecomManager::class.java)
            tm?.defaultDialerPackage == appContext.packageName
        }
    }

    fun isDefaultSmsApp(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = appContext.getSystemService(RoleManager::class.java)
            rm?.isRoleHeld(RoleManager.ROLE_SMS) == true
        } else {
            android.provider.Telephony.Sms.getDefaultSmsPackage(appContext) == appContext.packageName
        }
    }

    fun createRequestDefaultDialerIntent(): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = appContext.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                rm.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            } else null
        } else {
            @Suppress("DEPRECATION")
            Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, appContext.packageName)
            }
        }
    }

    fun createRequestDefaultSmsIntent(): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = appContext.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS)) {
                rm.createRequestRoleIntent(RoleManager.ROLE_SMS)
            } else null
        } else {
            Intent(android.provider.Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).apply {
                putExtra(android.provider.Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, appContext.packageName)
            }
        }
    }

    fun getSimAccounts(): List<SimAccountInfo> {
        val result = mutableListOf<SimAccountInfo>()
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return result
        }
        try {
            val subMgr = appContext.getSystemService(SubscriptionManager::class.java)
            @Suppress("MissingPermission")
            val activeSubs = subMgr?.activeSubscriptionInfoList.orEmpty()
            val tm = appContext.getSystemService(TelecomManager::class.java)
            @Suppress("MissingPermission")
            val handles: List<PhoneAccountHandle> = tm?.callCapablePhoneAccounts.orEmpty()

            activeSubs.forEachIndexed { idx, sub ->
                val handleId = handles.getOrNull(idx)?.id ?: sub.subscriptionId.toString()
                result.add(
                    SimAccountInfo(
                        id = handleId,
                        label = sub.displayName?.toString()?.ifBlank { "SIM ${sub.simSlotIndex + 1}" } ?: "SIM ${sub.simSlotIndex + 1}",
                        carrierName = sub.carrierName?.toString() ?: "Carrier",
                        subscriptionId = sub.subscriptionId,
                        slotIndex = sub.simSlotIndex
                    )
                )
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun placeCarrierCall(rawNumber: String, preferredSimId: String = ""): Result<Unit> {
        val cleaned = rawNumber.trim()
        if (cleaned.isBlank()) return Result.failure(IllegalArgumentException("Enter a phone number"))
        val uri = Uri.fromParts("tel", cleaned, null)
        val isEmergency = PhoneNumberUtils.isEmergencyNumber(cleaned)

        val tm = appContext.getSystemService(TelecomManager::class.java)
        val hasCallPerm = ContextCompat.checkSelfPermission(appContext, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

        if (tm != null && (hasCallPerm || isDefaultDialer())) {
            try {
                val extras = Bundle()
                if (preferredSimId.isNotBlank() &&
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
                ) {
                    @Suppress("MissingPermission")
                    val handle = tm.callCapablePhoneAccounts.firstOrNull { it.id == preferredSimId }
                    if (handle != null) {
                        extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
                    }
                }
                @Suppress("MissingPermission")
                tm.placeCall(uri, extras)
                return Result.success(Unit)
            } catch (_: SecurityException) {
                // Fall back to ACTION_DIAL below if permission missing or emergency restriction
            } catch (e: Exception) {
                if (!isEmergency) return Result.failure(e)
            }
        }

        return try {
            val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(dialIntent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loadCallHistory(limit: Int = 120): List<DeviceCallLog> = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return@withContext emptyList()
        }
        val list = mutableListOf<DeviceCallLog>()
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.CACHED_PHOTO_URI,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.PHONE_ACCOUNT_ID
        )
        try {
            appContext.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
                val numIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                val nameIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                val photoIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_PHOTO_URI)
                val typeIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                val dateIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
                val durIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                val accIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.PHONE_ACCOUNT_ID)

                while (cursor.moveToNext() && list.size < limit) {
                    list.add(
                        DeviceCallLog(
                            id = cursor.getLong(idIdx),
                            number = cursor.getString(numIdx) ?: "Unknown",
                            cachedName = cursor.getString(nameIdx),
                            photoUri = cursor.getString(photoIdx),
                            callType = cursor.getInt(typeIdx),
                            dateMillis = cursor.getLong(dateIdx),
                            durationSeconds = cursor.getLong(durIdx),
                            simAccountLabel = cursor.getString(accIdx)
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        list
    }

    suspend fun deleteCallLogEntry(id: Long): Boolean = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.WRITE_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return@withContext false
        }
        try {
            val rows = appContext.contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                "${CallLog.Calls._ID} = ?",
                arrayOf(id.toString())
            )
            rows > 0
        } catch (_: Exception) {
            false
        }
    }

    fun blockNumberViaSystem(phoneNumber: String): Boolean {
        return try {
            if (BlockedNumberContract.canCurrentUserBlockNumbers(appContext)) {
                val values = android.content.ContentValues().apply {
                    put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, phoneNumber)
                }
                appContext.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values) != null
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun filterT9Contacts(digits: String, contacts: List<DeviceContact>): List<DeviceContact> {
        val clean = digits.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (clean.isBlank()) return emptyList()
        return contacts.filter { contact ->
            val phoneMatch = contact.phoneNumbers.any { it.filter { ch -> ch.isDigit() }.contains(clean.filter { ch -> ch.isDigit() }) }
            val t9Name = toT9Digits(contact.displayName)
            val t9Match = clean.all { it.isDigit() } && t9Name.contains(clean)
            phoneMatch || t9Match
        }.take(12)
    }

    private fun toT9Digits(name: String): String = buildString {
        for (ch in name.lowercase()) {
            when (ch) {
                'a', 'b', 'c' -> append('2')
                'd', 'e', 'f' -> append('3')
                'g', 'h', 'i' -> append('4')
                'j', 'k', 'l' -> append('5')
                'm', 'n', 'o' -> append('6')
                'p', 'q', 'r', 's' -> append('7')
                't', 'u', 'v' -> append('8')
                'w', 'x', 'y', 'z' -> append('9')
                in '0'..'9' -> append(ch)
            }
        }
    }
}
