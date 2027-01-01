/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.content.Context
import java.io.File
import java.io.IOException

/** Where a list of words lives. An encrypted file on the phone, a list in the tests. */
interface WordStore {
    /**
     * Every saved line, or null when the storage can't be read right now: before the first unlock
     * after a reboot. Null is "ask again later", never "there is nothing".
     */
    fun read(): List<String>?

    /** Saves [words] in place of what was there. False when it couldn't. */
    fun write(words: Collection<String>): Boolean
}

/**
 * One word per line, encrypted the way clipboard history is (see [ClipStore]): learned words,
 * removed words and text shortcuts. Up to v1.6.0 these were plain text files in the same folder,
 * so the first read moves what it finds there over and deletes the old file, in that order.
 *
 * Unlike clipboard history's, the key also works while the phone is locked again: losing a list you
 * typed in yourself to a lock screen quirk would be worse than what that guards against.
 */
class EncryptedWordStore(ctx: Context, name: String) : WordStore {
    private val app = ctx.applicationContext ?: ctx
    private val store = ClipStore(app, "$name.bin", "corkkeys_$name", onlyUnlocked = false)
    private val plain = File(app.filesDir, "$name.txt")

    @Synchronized
    override fun read(): List<String>? {
        if (!store.ready()) return null
        val saved = store.read()?.lines()?.filter { it.isNotBlank() }
        if (!plain.exists()) return saved
        val old = try {
            plain.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        } catch (_: IOException) {
            return saved
        }
        val all = (saved.orEmpty() + old).distinct()
        // The plain file goes only once its words are safe in the encrypted one.
        if (saved != null && write(all)) plain.delete()
        return all
    }

    @Synchronized
    override fun write(words: Collection<String>): Boolean {
        if (!store.ready()) return false
        if (words.isEmpty()) {
            store.delete()
            plain.delete()
            return true
        }
        return store.write(words.sorted().joinToString("\n"))
    }
}
