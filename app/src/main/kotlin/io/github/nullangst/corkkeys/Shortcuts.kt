/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.content.Context
import java.util.Locale

/**
 * Text shortcuts you set up yourself: type "brb" and "be right back" shows up in the middle of
 * the strip, ready to tap. Nothing expands on its own, and autocorrect leaves a shortcut alone.
 *
 * Kept like learned words, in an encrypted file (one shortcut per line, then a tab, then the text
 * with newlines and tabs escaped) that can't be read before the phone's first unlock after a reboot.
 */
class Shortcuts(private val store: WordStore) {
    private var map: MutableMap<String, String>? = null

    /** Bumped on every change, so the keyboard knows to look again. */
    var version = 0
        private set

    /** Every shortcut, keyed by what you type, in alphabetical order. */
    fun all(): Map<String, String> = loaded().orEmpty()

    /** The map that gets changed and saved, or null while the storage can't be read. */
    @Synchronized
    private fun loaded(): MutableMap<String, String>? = map ?: load()?.also { map = it }

    private fun load(): MutableMap<String, String>? {
        val m = sortedMapOf<String, String>(String.CASE_INSENSITIVE_ORDER)
        for (line in store.read() ?: return null) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val key = line.substring(0, tab)
            val text = unescape(line.substring(tab + 1))
            if (valid(key) && text.isNotBlank()) m[key] = text
        }
        return m
    }

    /** The text for a typed word, matched ignoring case, or null. */
    fun find(typed: String): String? {
        if (typed.isEmpty() || typed.length > MAX_KEY) return null
        return all()[typed]
    }

    /** Adds or changes one. [old] is the shortcut being edited, when it was renamed. False when it isn't valid or can't be saved. */
    fun put(key: String, text: String, old: String? = null): Boolean {
        if (!valid(key) || text.isBlank() || text.length > MAX_TEXT) return false
        val m = loaded() ?: return false
        if (old != null) m.remove(old)
        m[key] = text
        return save(m)
    }

    fun remove(key: String) {
        val m = loaded() ?: return
        if (m.remove(key) != null) save(m)
    }

    private fun save(m: Map<String, String>): Boolean {
        version++
        return store.write(m.map { (k, v) -> k + "\t" + escape(v) })
    }

    companion object {
        const val NAME = "shortcuts"
        const val MAX_KEY = 32
        const val MAX_TEXT = 2000

        /**
         * A shortcut is one word as the keyboard sees one: letters, with apostrophes after the
         * first. Digits and other symbols end a word, so a shortcut with them could never match.
         */
        fun valid(key: String): Boolean =
            key.length in 1..MAX_KEY && key[0].isLetter() && key.all { it.isLetter() || it == '\'' || it == '’' }

        fun normalize(key: String): String = key.trim().lowercase(Locale.ROOT)

        fun escape(s: String): String = buildString {
            for (c in s) {
                when (c) {
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\t' -> append("\\t")
                    '\r' -> {}
                    else -> append(c)
                }
            }
        }

        fun unescape(s: String): String = buildString {
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    when (s[i + 1]) {
                        'n' -> append('\n')
                        't' -> append('\t')
                        else -> append(s[i + 1])
                    }
                    i += 2
                } else {
                    append(c)
                    i++
                }
            }
        }

        @Volatile
        private var shared: Shortcuts? = null

        /** One copy for the keyboard and the settings screen, which run in the same process. */
        fun get(ctx: Context): Shortcuts = shared ?: synchronized(this) {
            shared ?: Shortcuts(EncryptedWordStore(ctx, NAME)).also { shared = it }
        }
    }
}
