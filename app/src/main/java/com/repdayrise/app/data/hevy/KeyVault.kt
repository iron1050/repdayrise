package com.repdayrise.app.data.hevy

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts a secret so it can sit in a file. */
interface KeyVault {
    fun seal(secret: String): String
    /** The secret, or null if this phone can't decrypt it (the Keystore was reset, or the file came from another phone). */
    fun open(sealed: String): String?
    fun destroy()
}

/** AES-GCM with a key that lives in the Android Keystore and can't be read out of it, not even by this app. */
class KeystoreVault : KeyVault {
    private val store: KeyStore by lazy { KeyStore.getInstance(PROVIDER).apply { load(null) } }

    private fun key(): SecretKey = (store.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    /** "iv:ciphertext", both in base64. */
    override fun seal(secret: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.doFinal(secret.toByteArray())
        return Base64.getEncoder().run { encodeToString(cipher.iv) + ":" + encodeToString(sealed) }
    }

    override fun open(sealed: String): String? = runCatching {
        val (iv, data) = sealed.split(":").map { Base64.getDecoder().decode(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        String(cipher.doFinal(data))
    }.getOrNull()

    override fun destroy() {
        runCatching { store.deleteEntry(ALIAS) }
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "hevy_api_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
