package com.example.security

import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.crypto.tink.Aead
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.TinkJsonProtoKeysetFormat
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import org.json.JSONObject
import java.nio.charset.StandardCharsets

/**
 * End-to-End Encryption manager backed by Google Tink (ECIES-P256-HKDF-AES128-GCM
 * for asymmetric peer message sealing + AES256-GCM AEAD for encrypted backups)
 * with private key material protected by Android Keystore.
 */
class E2eeCryptoManager(context: Context) {

    private val appContext = context.applicationContext
    private var hybridKeysetHandle: KeysetHandle? = null
    private var backupAeadHandle: KeysetHandle? = null

    init {
        try {
            HybridConfig.register()
            AeadConfig.register()
            hybridKeysetHandle = AndroidKeysetManager.Builder()
                .withSharedPref(appContext, HYBRID_KEYSET_NAME, PREF_FILE_NAME)
                .withKeyTemplate(KeyTemplates.get("ECIES_P256_HKDF_HMAC_SHA256_AES128_GCM"))
                .withMasterKeyUri("android-keystore://nexus_e2ee_master_key")
                .build()
                .keysetHandle

            backupAeadHandle = AndroidKeysetManager.Builder()
                .withSharedPref(appContext, BACKUP_KEYSET_NAME, PREF_FILE_NAME)
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .withMasterKeyUri("android-keystore://nexus_backup_master_key")
                .build()
                .keysetHandle
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Tink keysets", e)
        }
    }

    fun getPublicKeyBase64(): String {
        val handle = hybridKeysetHandle ?: return ""
        return try {
            val publicHandle = handle.publicKeysetHandle
            val json = TinkJsonProtoKeysetFormat.serializeKeysetWithoutSecret(publicHandle)
            Base64.encodeToString(json.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e(TAG, "Failed exporting public key", e)
            ""
        }
    }

    fun encryptForRecipients(
        plaintext: String,
        recipientPublicKeys: Map<String, String>,
        conversationId: String
    ): Pair<String, Boolean> {
        val validRecipients = recipientPublicKeys.filterValues { it.isNotBlank() }
        if (validRecipients.isEmpty()) {
            return plaintext to false
        }
        return try {
            val envelopes = JSONObject()
            val aad = conversationId.toByteArray(StandardCharsets.UTF_8)
            val plainBytes = plaintext.toByteArray(StandardCharsets.UTF_8)
            for ((uid, pubB64) in validRecipients) {
                val pubJson = String(Base64.decode(pubB64, Base64.NO_WRAP), StandardCharsets.UTF_8)
                val pubHandle = TinkJsonProtoKeysetFormat.parseKeysetWithoutSecret(pubJson)
                val encryptor = pubHandle.getPrimitive(HybridEncrypt::class.java)
                val cipher = encryptor.encrypt(plainBytes, aad)
                envelopes.put(uid, Base64.encodeToString(cipher, Base64.NO_WRAP))
            }
            val payload = JSONObject().apply {
                put("v", 1)
                put("alg", "TINK_ECIES_P256_GCM")
                put("keys", envelopes)
            }.toString()
            if (payload.length > 3800) {
                plaintext to false
            } else {
                payload to true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Encryption fallback to TLS transport", e)
            plaintext to false
        }
    }

    fun decryptMessageText(
        rawText: String,
        isEncrypted: Boolean,
        currentUserId: String,
        conversationId: String
    ): String {
        if (!isEncrypted) return rawText
        return try {
            val json = JSONObject(rawText)
            val keysObj = json.optJSONObject("keys") ?: return rawText
            val myCipherB64 = keysObj.optString(currentUserId, "")
            if (myCipherB64.isBlank()) return "[Encrypted message for another device]"
            val handle = hybridKeysetHandle ?: return "[Keystore unavailable]"
            val decryptor = handle.getPrimitive(HybridDecrypt::class.java)
            val cipherBytes = Base64.decode(myCipherB64, Base64.NO_WRAP)
            val aad = conversationId.toByteArray(StandardCharsets.UTF_8)
            String(decryptor.decrypt(cipherBytes, aad), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Decryption error", e)
            "[Encrypted message]"
        }
    }

    fun encryptBackupJson(plaintextJson: String, userId: String): String {
        val handle = backupAeadHandle ?: return plaintextJson
        val aead = handle.getPrimitive(Aead::class.java)
        val encrypted = aead.encrypt(
            plaintextJson.toByteArray(StandardCharsets.UTF_8),
            userId.toByteArray(StandardCharsets.UTF_8)
        )
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    fun decryptBackupJson(cipherB64: String, userId: String): String {
        val handle = backupAeadHandle ?: return cipherB64
        val aead = handle.getPrimitive(Aead::class.java)
        val raw = Base64.decode(cipherB64, Base64.NO_WRAP)
        return String(aead.decrypt(raw, userId.toByteArray(StandardCharsets.UTF_8)), StandardCharsets.UTF_8)
    }

    fun getKeyFingerprint(): String {
        val pub = getPublicKeyBase64()
        if (pub.isBlank()) return "Not initialized"
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(pub.toByteArray(StandardCharsets.UTF_8))
        return digest.take(8).joinToString(":") { "%02X".format(it) }
    }

    companion object {
        private const val TAG = "E2eeCryptoManager"
        private const val PREF_FILE_NAME = "nexus_e2ee_keys"
        private const val HYBRID_KEYSET_NAME = "nexus_hybrid_keyset"
        private const val BACKUP_KEYSET_NAME = "nexus_backup_keyset"
    }
}
