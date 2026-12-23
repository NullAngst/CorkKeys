/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.content.Context
import android.os.UserManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * An encrypted file: the saved clipboard history, and the common-words counts. Encrypted
 * twice over: the file sits in Android's
 * credential-encrypted storage (unreadable until the phone's first unlock after a reboot), and
 * its contents are AES-256-GCM encrypted with a key that lives in Android's Keystore. The key
 * can't be copied off the phone, and it only works while the phone is unlocked. When it can't
 * be used, nothing is read or written and the history stays in memory.
 */
class ClipStore(ctx: Context, name: String, private val alias: String = CLIP_ALIAS) {
    private val app = ctx.applicationContext ?: ctx
    private val file = File(app.filesDir, name)

    /** Written first, then renamed over [file], so a write cut short never damages what was saved. */
    private val tmp = File(file.path + ".tmp")

    /** Whether the storage can be used right now: after the first unlock since boot. */
    fun ready(): Boolean = try {
        app.getSystemService(UserManager::class.java)?.isUserUnlocked != false
    } catch (_: Exception) {
        false
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUnlockedDeviceRequired(true)
                .build(),
        )
        return gen.generateKey()
    }

    /** The saved text, an empty string when nothing is saved, or null when it can't be read now. */
    @Synchronized
    fun read(): String? {
        if (!ready()) return null
        if (!file.exists()) return ""
        return try {
            val bytes = file.readBytes()
            val ivLen = if (bytes.isEmpty()) 0 else bytes[0].toInt()
            // Too short to hold an IV and a GCM tag: a write that never finished. Start over.
            if (ivLen <= 0 || bytes.size < 1 + ivLen + GCM_TAG_BYTES) return broken()
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BYTES * 8, bytes, 1, ivLen))
            String(c.doFinal(bytes, 1 + ivLen, bytes.size - 1 - ivLen), Charsets.UTF_8)
        } catch (_: AEADBadTagException) {
            // The key worked but the file doesn't match it: damaged, or made with a key that is gone.
            broken()
        } catch (_: KeyPermanentlyInvalidatedException) {
            // The key is gone for good, so nothing could be written with it either: make a new one.
            try {
                KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(alias)
            } catch (_: Exception) {
            }
            broken()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * A file that can never be read. Returning null would mean "try again later" forever, and
     * nothing new would ever be saved over it, so it goes and the caller starts empty.
     */
    private fun broken(): String {
        file.delete()
        return ""
    }

    /** Saves [text]. False when it couldn't, a locked phone mostly: what was saved before is still there. */
    @Synchronized
    fun write(text: String): Boolean {
        if (!ready()) return false
        return try {
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.ENCRYPT_MODE, key())
            val iv = c.iv
            val body = c.doFinal(text.toByteArray(Charsets.UTF_8))
            tmp.writeBytes(byteArrayOf(iv.size.toByte()) + iv + body)
            tmp.renameTo(file) || file.delete() && tmp.renameTo(file)
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun delete() {
        file.delete()
        tmp.delete()
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        const val CLIP_ALIAS = "corkkeys_clips"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val GCM_TAG_BYTES = 16
    }
}
