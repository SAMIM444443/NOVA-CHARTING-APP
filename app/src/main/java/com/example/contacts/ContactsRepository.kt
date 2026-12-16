package com.example.contacts

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.data.models.DeviceContact
import com.example.data.models.DuplicateContactGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ContactsRepository(private val context: Context) {

    private val appContext = context.applicationContext

    fun hasReadPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun loadContacts(): List<DeviceContact> = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) return@withContext emptyList()
        val contactMap = linkedMapOf<Long, MutableContactBuilder>()
        try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
                ContactsContract.CommonDataKinds.Phone.STARRED,
                ContactsContract.CommonDataKinds.Phone.TIMES_CONTACTED,
                ContactsContract.CommonDataKinds.Phone.LAST_TIME_CONTACTED
            )
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val keyIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val photoIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                val starIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.STARRED)
                val timesIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TIMES_CONTACTED)
                val lastIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LAST_TIME_CONTACTED)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val number = cursor.getString(numIdx)?.trim() ?: continue
                    val builder = contactMap.getOrPut(id) {
                        MutableContactBuilder(
                            id = id,
                            lookupKey = cursor.getString(keyIdx) ?: "",
                            displayName = cursor.getString(nameIdx)?.ifBlank { number } ?: number,
                            photoUri = cursor.getString(photoIdx),
                            starred = cursor.getInt(starIdx) == 1,
                            timesContacted = cursor.getInt(timesIdx),
                            lastTimeContacted = cursor.getLong(lastIdx)
                        )
                    }
                    if (!builder.numbers.contains(number)) {
                        builder.numbers.add(number)
                    }
                }
            }
        } catch (_: Exception) {
        }
        contactMap.values.map { it.build() }
    }

    suspend fun createContact(name: String, phone: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext Result.failure(SecurityException("Write contacts permission required"))
        if (name.isBlank() || phone.isBlank()) return@withContext Result.failure(IllegalArgumentException("Name and phone are required"))
        try {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name.trim())
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone.trim())
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                    .build()
            )
            appContext.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateContact(contactId: Long, newName: String, newPhone: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext Result.failure(SecurityException("Write contacts permission required"))
        try {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                        arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, newName.trim())
                    .build()
            )
            ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                        arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, newPhone.trim())
                    .build()
            )
            appContext.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteContact(contactId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext Result.failure(SecurityException("Write contacts permission required"))
        try {
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            val rows = appContext.contentResolver.delete(uri, null, null)
            if (rows > 0) Result.success(Unit) else Result.failure(IllegalStateException("Contact could not be deleted"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setFavorite(contactId: Long, starred: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext Result.failure(SecurityException("Write contacts permission required"))
        try {
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
            }
            appContext.contentResolver.update(uri, values, null, null)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun findDuplicates(contacts: List<DeviceContact>): List<DuplicateContactGroup> {
        val groups = mutableListOf<DuplicateContactGroup>()
        val byPhone = mutableMapOf<String, MutableList<DeviceContact>>()
        contacts.forEach { contact ->
            contact.phoneNumbers.forEach { num ->
                val normalized = num.filter { it.isDigit() }.takeLast(10)
                if (normalized.length >= 7) {
                    byPhone.getOrPut(normalized) { mutableListOf() }.add(contact)
                }
            }
        }
        byPhone.forEach { (key, list) ->
            val distinct = list.distinctBy { it.id }
            if (distinct.size > 1) {
                groups.add(DuplicateContactGroup(key, "Same phone number", distinct))
            }
        }
        return groups
    }

    private data class MutableContactBuilder(
        val id: Long,
        val lookupKey: String,
        val displayName: String,
        val photoUri: String?,
        val starred: Boolean,
        val timesContacted: Int,
        val lastTimeContacted: Long,
        val numbers: MutableList<String> = mutableListOf()
    ) {
        fun build() = DeviceContact(
            id = id,
            lookupKey = lookupKey,
            displayName = displayName,
            phoneNumbers = numbers.toList(),
            primaryPhone = numbers.firstOrNull() ?: "",
            photoUri = photoUri,
            starred = starred,
            timesContacted = timesContacted,
            lastTimeContacted = lastTimeContacted
        )
    }
}
