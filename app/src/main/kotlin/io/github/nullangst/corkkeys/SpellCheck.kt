/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.service.textservice.SpellCheckerService
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import java.util.concurrent.ConcurrentHashMap

/**
 * Android's spell checker service: red underlines and fixes in other apps, from the same word
 * lists and the same corrector as the keyboard. Android only sends it words after you pick
 * CorkKeys as the spell checker in Android's own settings. It checks and answers; it keeps
 * nothing and never adds to learned words.
 *
 * Any app can ask a spell checker about any word, so it never looks at your learned words, your
 * common words or your shortcuts either. An app could otherwise find out what you type by trying
 * words and seeing which ones pass.
 */
class SpellCheck : SpellCheckerService() {
    override fun createSession(): Session = Checker()

    private inner class Checker : Session() {
        private var langs = listOf("en")
        private var keyMap: KeyMap? = null
        private var corrector: Corrector? = null

        override fun onCreate() {
            val loc = locale.orEmpty().lowercase()
            val lang = Languages.ALL.firstOrNull { loc.startsWith(it) } ?: "en"
            // Typing in two languages at once, a word from the other one is no mistake.
            langs = prefs()?.let { Languages.mixed(lang, it.languages, it.twoAtOnce && lang in it.languages) } ?: listOf(lang)
            keyMap = KeyMap.of(Letters.build(Letters.data(lang), false))
            langs.forEach { sessions.opened(it) }
            Dictionaries.load(this@SpellCheck, langs) {}
        }

        override fun onClose() {
            langs.forEach { sessions.closed(it) }
        }

        /** Null until every list is loaded: with one missing, its words would all be underlined. */
        private fun corrector(): Corrector? {
            corrector?.let { return it }
            val dicts = langs.mapNotNull { Dictionaries.get(it) }
            if (dicts.size < langs.size) return null
            return Corrector(dicts, keyMap).also { corrector = it }
        }

        override fun onGetSuggestions(textInfo: TextInfo?, suggestionsLimit: Int): SuggestionsInfo {
            val word = textInfo?.text?.trim().orEmpty()
            // Nothing to judge, or the list isn't loaded yet: say it's fine rather than guess.
            if (!WordContext.checkable(word)) return known()
            val c = corrector() ?: return known()
            if (!c.looksWrong(word)) return known()
            val swear = prefs()?.swearWords == true
            val found = c.suggest(word, swear, MOST_FIXES)
            // What autocorrect would do comes first, so the strip and the red line's menu agree.
            val sure = c.autocorrection(word, found)
            val fixes = (listOfNotNull(sure) + found.map { it.word })
                .map { Chars.applyCase(word, it) }
                .filter { it != word }
                .distinct()
                .take(suggestionsLimit.coerceIn(1, MOST_FIXES))
                .toTypedArray()
            val attrs = SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO or
                (if (sure != null) SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS else 0)
            return SuggestionsInfo(attrs, fixes)
        }

        private fun known() = SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, arrayOf())
    }

    private fun prefs(): Prefs? = try {
        Prefs.open(this)
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val MOST_FIXES = 5

        /** Open spell checker sessions, so the keyboard doesn't unload a list one of them needs. */
        val sessions = OpenSessions()
    }
}

/**
 * How many spell checker sessions are open per language. Android opens one for each text field, so
 * the first one to close must not take the word list away from the others.
 */
class OpenSessions {
    private val counts = ConcurrentHashMap<String, Int>()

    val languages: Set<String> get() = counts.keys.toSet()

    fun opened(lang: String) {
        counts.merge(lang, 1) { a, b -> a + b }
    }

    fun closed(lang: String) {
        counts.computeIfPresent(lang) { _, n -> if (n > 1) n - 1 else null }
    }
}
