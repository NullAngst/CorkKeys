/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.content.Context

/**
 * Learned words: a word missing from the lists is kept once it has been typed in full twice,
 * and only while the Privacy page switch is on. Only the word itself is stored. The count of
 * how often a word has been typed stays in memory and is gone when Android stops the keyboard.
 */
class LearnedWords(private val store: WordStore) {
    private var words: MutableSet<String>? = null
    private val pending = HashMap<String, Int>()

    /** Bumped on every change, so the corrector knows to rebuild. */
    var version = 0
        private set

    /** The set that gets changed and saved, or null while the storage can't be read. */
    @Synchronized
    private fun loaded(): MutableSet<String>? = words ?: store.read()?.toMutableSet()?.also { words = it }

    /** Read once the storage is ready; before that, an empty set that isn't kept. */
    fun all(): Set<String> = loaded().orEmpty()

    /**
     * A word went into the app as typed, letter by letter. [allowed] is the switch, incognito
     * and the field together; [known] whether the word is in a list already.
     */
    fun typedInFull(word: String, allowed: Boolean, known: Boolean): Boolean {
        if (!allowed) {
            pending.clear()
            return false
        }
        if (known || word.length < 2 || word.length > MAX_LENGTH || !word.all { it.isLetter() || it == '\'' || it == '’' || it == '-' }) return false
        val set = loaded() ?: return false
        if (word in set) return false
        val n = (pending[word] ?: 0) + 1
        if (n < TIMES) {
            pending[word] = n
            return false
        }
        pending.remove(word)
        set += word
        store.write(set)
        version++
        return true
    }

    fun remove(word: String) {
        val set = loaded() ?: return
        if (set.remove(word)) {
            store.write(set)
            version++
        }
    }

    /** Switching learning off forgets what was on its way to being learned. */
    fun forgetPending() = pending.clear()

    fun clear() {
        words = mutableSetOf()
        pending.clear()
        store.write(emptyList())
        version++
    }

    companion object {
        const val TIMES = 2
        const val MAX_LENGTH = 40
        const val NAME = "learned_words"

        @Volatile
        private var shared: LearnedWords? = null

        /** One copy for the keyboard and the settings screens, which run in the same process. */
        fun get(ctx: Context): LearnedWords = shared ?: synchronized(this) {
            shared ?: LearnedWords(EncryptedWordStore(ctx, NAME)).also { shared = it }
        }
    }
}
