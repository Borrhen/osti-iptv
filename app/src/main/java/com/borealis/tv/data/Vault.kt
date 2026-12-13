package com.borealis.tv.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Passwords, AES-GCM encrypted with a key that never leaves the Android Keystore. One line per account in `vault.bin`. Blocking I/O. */
class Vault(private val dir: File) {
    private val file = File(dir, "vault.bin")

    @Synchronized fun put(accountId: Long, password: String) {
        val m = read().toMutableMap()
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val enc = c.doFinal(password.toByteArray(Charsets.UTF_8))
        m[accountId] = b64(c.iv) + ":" + b64(enc)
        write(m)
    }

    @Synchronized fun get(accountId: Long): String? {
        val line = read()[accountId] ?: return null
        return try {
            val (iv, enc) = line.split(":")
            val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))) }
            String(c.doFinal(Base64.decode(enc, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            null // key lost (e.g. restored device): the user has to enter the password again
        }
    }

    @Synchronized fun remove(accountId: Long) {
        val m = read().toMutableMap()
        if (m.remove(accountId) != null) write(m)
    }

    private fun read(): Map<Long, String> {
        if (!file.exists()) return emptyMap()
        return file.readLines().mapNotNull { l ->
            val i = l.indexOf('=')
            if (i < 0) null else l.substring(0, i).toLongOrNull()?.let { it to l.substring(i + 1) }
        }.toMap()
    }

    private fun write(m: Map<Long, String>) {
        dir.mkdirs()
        val tmp = File(dir, "vault.bin.tmp")
        tmp.writeText(m.entries.joinToString("\n") { "${it.key}=${it.value}" })
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private companion object {
        const val ALIAS = "borealis_vault"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
