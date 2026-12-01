package com.example.kursovoi_project

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

class Credentials(context: Context, storageName: String = "calendar") {
    companion object { val sessionLock = Any() }
    private val prefs = context.getSharedPreferences(storageName, Context.MODE_PRIVATE)
    init { synchronized(sessionLock) { if(!prefs.contains("revision")) prefs.edit().putString("revision",java.util.UUID.randomUUID().toString()).commit() } }
    val revision get() = prefs.getString("revision", "").orEmpty()
    val host: String get() = prefs.getString("host", PUBLIC_API) ?: PUBLIC_API
    fun changeHost(value: String) {
        synchronized(sessionLock) { if (value != host) prefs.edit().remove("session").putString("host", value).putString("revision",java.util.UUID.randomUUID().toString()).commit() }
    }
    fun clear() { synchronized(sessionLock) { prefs.edit().remove("session").putString("revision",java.util.UUID.randomUUID().toString()).commit() } }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey("calendar.session", null) as? SecretKey ?: KeyGenerator
            .getInstance("AES", "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder("calendar.session", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            }.generateKey()
    }
    fun read(): JSONObject? {
        val blob = prefs.getString("session", null) ?: return null
        return runCatching {
            val parts = blob.split(".")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.DEFAULT)))
            cipher.updateAAD(host.toByteArray())
            JSONObject(String(cipher.doFinal(Base64.decode(parts[1], Base64.DEFAULT)), Charsets.UTF_8))
        }.getOrElse { clear(); null }
    }
    fun save(tokens: JSONObject, newIdentity: Boolean = true) = synchronized(sessionLock) {
        require(tokens.getString("access_token").isNotBlank() && tokens.getString("refresh_token").isNotBlank())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()); updateAAD(host.toByteArray()) }
        fun encode(data: ByteArray) = Base64.encodeToString(data, Base64.NO_WRAP)
        val edit=prefs.edit().putString("session", encode(cipher.iv) + "." + encode(cipher.doFinal(tokens.toString().toByteArray())))
        if(newIdentity) edit.putString("revision",java.util.UUID.randomUUID().toString())
        edit.commit()
    }
}
