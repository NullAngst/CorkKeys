/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.content.Context
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln
import kotlin.math.pow

/**
 * The counts behind "common words": how often each word was used, fading by half every
 * [HALF_LIFE_DAYS] days so it follows how you type now. Pure, so it is tested off the phone.
 *
 * A word counts when it was typed out in full, swiped and kept, or picked from the strip. A word
 * autocorrect put in never counts, or a wrong fix nobody noticed would teach itself.
 */
class WordCounts {
    private class Entry(var count: Double, var day: Long)

    private val map = ConcurrentHashMap<String, Entry>()

    val size: Int get() = map.size

    private fun key(w: String) = w.lowercase(Locale.ROOT)

    /** A word was used on [today] (days since 1970). */
    fun used(word: String, today: Long) {
        if (!countable(word)) return
        val e = map.getOrPut(key(word)) { Entry(0.0, today) }
        synchronized(e) {
            e.count = faded(e, today) + 1.0
            e.day = today
        }
        if (map.size > MAX_WORDS) prune(today)
    }

    fun forget(word: String) {
        map.remove(key(word))
    }

    fun clear() = map.clear()

    /** How often [word] has been used, faded to [today]. */
    fun count(word: String, today: Long): Double = map[key(word)]?.let { faded(it, today) } ?: 0.0

    /**
     * Points added to a word's score when ranking suggestions and corrections. Grows slowly and
     * stops at [MAX_BOOST], about half of one typo, so a word you use often beats an equally
     * close word you don't, but never a much closer match.
     */
    fun boost(word: String, today: Long): Float {
        val c = count(word, today)
        if (c < MIN_COUNT) return 0f
        return (BOOST_PER_LOG * ln(1.0 + c)).toFloat().coerceAtMost(MAX_BOOST)
    }

    /** The most used words, most used first. */
    fun top(today: Long, n: Int): List<Pair<String, Double>> =
        map.entries.map { it.key to faded(it.value, today) }.sortedByDescending { it.second }.take(n)

    /** Drops words faded to almost nothing, then the least used past [MAX_WORDS]. */
    fun prune(today: Long) {
        map.entries.removeAll { faded(it.value, today) < DROP_BELOW }
        if (map.size > MAX_WORDS) {
            val keep = top(today, MAX_WORDS).map { it.first }.toHashSet()
            map.keys.retainAll(keep)
        }
    }

    private fun faded(e: Entry, today: Long): Double {
        val days = (today - e.day).coerceAtLeast(0)
        return e.count * 0.5.pow(days / HALF_LIFE_DAYS)
    }

    /** One word per line: the word, its count, the day it was last used. */
    fun encode(): String = map.entries.joinToString("\n") { (k, e) -> k + "\t" + "%.3f".format(Locale.ROOT, e.count) + "\t" + e.day }

    fun decode(s: String) {
        for (line in s.lineSequence()) {
            val p = line.split('\t')
            if (p.size != 3 || !countable(p[0])) continue
            val c = p[1].toDoubleOrNull() ?: continue
            val d = p[2].toLongOrNull() ?: continue
            map[key(p[0])] = Entry(c, d)
        }
    }

    companion object {
        const val HALF_LIFE_DAYS = 21.0
        const val MAX_WORDS = 2000
        const val MIN_COUNT = 2.0
        const val DROP_BELOW = 0.25
        const val BOOST_PER_LOG = 13.0
        const val MAX_BOOST = 40f
        const val MAX_LENGTH = 40

        /** Only things that look like words: no numbers, no codes, nothing long. */
        fun countable(w: String): Boolean =
            w.length in 2..MAX_LENGTH && w[0].isLetter() && w.all { it.isLetter() || it == '\'' || it == '’' || it == '-' }
    }
}

/**
 * Common words, on the phone: the counts above, kept in memory while the keyboard runs and saved
 * encrypted (like clipboard history) when the keyboard closes. Only while the Privacy page switch
 * is on, never in incognito or password fields, never on the lock screen. Switching it off or
 * pressing Clear deletes the file.
 */
class CommonWords private constructor(ctx: Context) {
    private val store = ClipStore(ctx, FILE, ALIAS)
    val counts = WordCounts()
    @Volatile
    private var loaded = false

    @Volatile
    private var dirty = false

    /** Reads the saved counts once the phone has been unlocked. Until then nothing is counted. */
    fun load(): Boolean = loaded || readSaved()

    @Synchronized
    private fun readSaved(): Boolean {
        if (loaded) return true
        val saved = store.read() ?: return false
        counts.decode(saved)
        counts.prune(today())
        loaded = true
        return true
    }

    fun used(word: String) {
        if (!load()) return
        counts.used(word, today())
        dirty = true
    }

    fun forget(word: String) {
        if (!load()) return
        counts.forget(word)
        dirty = true
    }

    fun boost(word: String): Float = if (loaded) counts.boost(word, today()) else 0f

    /**
     * Saves what changed. The keyboard often closes because the phone just got locked, and then
     * the key can't be used: the counts stay marked as unsaved and go in the next time.
     */
    @Synchronized
    fun save() {
        if (!dirty || !loaded) return
        // Cleared before writing, so a word counted meanwhile isn't taken for saved.
        dirty = false
        if (counts.size == 0) store.delete() else if (!store.write(counts.encode())) dirty = true
    }

    /** Everything gone: memory and the file. Never in the middle of a save, which would bring the file back. */
    @Synchronized
    fun wipe() {
        counts.clear()
        store.delete()
        dirty = false
        loaded = true
    }

    companion object {
        const val FILE = "common_words.bin"
        private const val ALIAS = "corkkeys_common_words"

        fun today(): Long = System.currentTimeMillis() / 86_400_000L

        @Volatile
        private var shared: CommonWords? = null

        fun get(ctx: Context): CommonWords = shared ?: synchronized(this) {
            shared ?: CommonWords(ctx.applicationContext ?: ctx).also { shared = it }
        }
    }
}
