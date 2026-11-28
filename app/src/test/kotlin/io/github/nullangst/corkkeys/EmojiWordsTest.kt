/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EmojiWordsTest {
    private fun lang(l: String) = File("src/main/assets/emoji_words/$l.txt").bufferedReader(Charsets.UTF_8).use { EmojiWords.parse(it.lineSequence()) }

    private val sample = EmojiWords.parse(
        sequenceOf(
            "😀\tgrinning face\tface|grin|grinning face",
            "🐕\tdog\tdog|pet",
            "🍕\tpizza\tcheese|pizza|slice",
            "❤️\tred heart\theart",
            "🇩🇪\tflag: Germany\tflag",
            "➕\tplus\t+|math|plus|sign",
        ),
    )

    @Test
    fun searchMatchesStartsOfWords() {
        assertEquals("🍕", sample.search("piz").first())
        assertEquals("🇩🇪", sample.search("ger").first())
        assertEquals("🇩🇪", sample.search("flag germ").first())
        assertTrue(sample.search("xyz").isEmpty())
        assertTrue(sample.search("  ").isEmpty())
    }

    @Test
    fun wholeNamesRankFirst() {
        assertEquals(listOf("❤️"), sample.search("heart"))
        assertEquals("🐕", sample.search("dog").first())
    }

    @Test
    fun suggestsOnlyWholeNames() {
        assertEquals("🍕", sample.suggest("pizza"))
        assertEquals("🍕", sample.suggest("Pizza"))
        assertNull("a keyword is not enough", sample.suggest("cheese"))
        assertNull("part of a longer name is not enough", sample.suggest("heart"))
        assertNull("too short", sample.suggest("ok"))
        assertNull("filtered out", sample.suggest("plus") { it != "➕" })
    }

    @Test
    fun foldingIgnoresCaseAndAccents() {
        assertEquals("gluck", EmojiWords.fold("Glück"))
        assertEquals("strasse", EmojiWords.fold("Straße"))
        assertEquals("cafe", EmojiWords.fold("CAFÉ"))
    }

    @Test
    fun shippedFilesSearchInTheirOwnLanguage() {
        assertTrue(lang("en").search("pizza").contains("🍕"))
        assertEquals("the name beats a keyword", "🍕", lang("en").search("piz").first())
        assertTrue(lang("de").search("hund").contains("🐕"))
        assertTrue(lang("de").search("gluck").isNotEmpty())
        assertTrue(lang("es").search("fuego").contains("🔥"))
        assertEquals("🔥", lang("es").suggest("fuego"))
        assertEquals("🐕", lang("de").suggest("Hund"))
        // Common words that must never offer an emoji.
        for (w in listOf("you", "this", "not", "the", "what")) assertNull(w, lang("en").suggest(w))
    }

    @Test
    fun everyLanguageCoversTheBoard() {
        val board = File("src/main/assets/emoji.txt").readLines(Charsets.UTF_8).filter { it.isNotEmpty() && !it.startsWith("%") }.map { it.substringBefore('\t') }
        for (l in listOf("en", "de", "es")) {
            val w = lang(l)
            val named = board.count { w.name(it) != null }
            assertTrue("$l names most emoji", named > board.size * 0.95)
        }
    }
}
