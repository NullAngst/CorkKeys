/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.content.Context
import java.text.Normalizer
import java.util.Locale

/**
 * What each emoji is called and the words people search it by, in one language, from CLDR
 * (assets/emoji_words/<lang>.txt, made by tools/convert_emoji_words.py). Emoji search and emoji
 * suggestions both read it. Matching ignores case and accents, so "gluck" finds Glück.
 */
class EmojiWords(private val entries: List<Entry>) {
    class Entry(val emoji: String, val name: String, val keywords: List<String>) {
        /** Folded name and keywords, and every single word in them, for matching. */
        internal val phrases: List<String> = (listOf(name) + keywords).filter { it.isNotEmpty() }.map { fold(it) }.distinct()
        internal val words: List<String> = phrases.flatMap { split(it) }.distinct()
        internal val foldedName = fold(name)
        internal val nameWords: List<String> = split(foldedName)
    }

    private val byEmoji = entries.associateBy { it.emoji }

    /** The spoken name in this language, or null when CLDR has none. */
    fun name(emoji: String): String? = byEmoji[emoji]?.name?.takeIf { it.isNotEmpty() }

    /**
     * Emoji for a search, best first. Every word of the query has to start a word of the emoji's
     * name or keywords. Whole-word matches beat starts of words, and the name beats keywords.
     */
    fun search(query: String, limit: Int = SEARCH_LIMIT): List<String> {
        val q = split(fold(query))
        if (q.isEmpty()) return emptyList()
        val whole = fold(query).trim()
        val scored = ArrayList<Pair<Entry, Int>>()
        for (e in entries) {
            var score = 0
            for (t in q) {
                val s = when {
                    t in e.words -> 3
                    e.words.any { it.startsWith(t) } -> 1
                    else -> 0
                }
                if (s == 0) {
                    score = 0
                    break
                }
                // Found in the name, not only a keyword: "piz" is pizza before a mushroom tagged pizza.
                score += s + if (e.nameWords.any { it.startsWith(t) }) 2 else 0
            }
            if (score == 0) continue
            if (e.foldedName == whole) score += 6 else if (whole in e.phrases) score += 4
            scored += e to score
        }
        // Stable: equal scores keep board order, so smileys come before symbols.
        return scored.sortedByDescending { it.second }.take(limit).map { it.first.emoji }
    }

    /**
     * The one emoji to suggest for a typed word, or null: the first emoji, in board order, whose
     * whole name is the word ("pizza", "Hund", "fuego"), for words of three letters or more.
     * Keywords and longer names are left out on purpose. Tried against the most common words
     * in each language, they offered an emoji for "you", "not" and "this" in English and for
     * "más" and "sobre" in Spanish, and a suggestion on every other word is noise.
     */
    fun suggest(word: String, allowed: (String) -> Boolean = { true }): String? {
        val w = fold(word).trim()
        if (w.length < MIN_SUGGEST || w.any { !it.isLetter() }) return null
        return entries.firstOrNull { it.foldedName == w && allowed(it.emoji) }?.emoji
    }

    companion object {
        const val SEARCH_LIMIT = 60
        const val MIN_SUGGEST = 3

        /** Lower case, accents dropped, ß as ss. */
        fun fold(s: String): String {
            val d = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            val b = StringBuilder(d.length)
            for (c in d) {
                if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
                if (c == 'ß') b.append("ss") else b.append(c)
            }
            return b.toString()
        }

        fun split(s: String): List<String> = s.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

        fun parse(lines: Sequence<String>): EmojiWords = EmojiWords(
            lines.mapNotNull { line ->
                val p = line.split('\t')
                if (p.size < 3 || p[0].isEmpty()) return@mapNotNull null
                Entry(p[0], p[1], p[2].split('|').filter { it.isNotEmpty() })
            }.toList(),
        )

        private val cache = HashMap<String, EmojiWords>()

        /** One language's words, loaded once. A few milliseconds: fine off the main thread. */
        fun get(ctx: Context, lang: String): EmojiWords? = synchronized(cache) {
            cache[lang] ?: try {
                (ctx.applicationContext ?: ctx).assets.open("emoji_words/$lang.txt").bufferedReader(Charsets.UTF_8).use { parse(it.lineSequence()) }
                    .also { cache[lang] = it }
            } catch (_: Exception) {
                null
            }
        }

        /** Already loaded, without touching the disk. For the main thread. */
        fun loaded(lang: String): EmojiWords? = synchronized(cache) { cache[lang] }
    }
}
