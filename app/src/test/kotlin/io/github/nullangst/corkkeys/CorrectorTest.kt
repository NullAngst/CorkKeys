/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrectorTest {
    private fun fix(c: Corrector, typed: String): String? = c.autocorrection(typed, c.suggest(typed, false))

    /** Typos and the fix autocorrect must make, per language. */
    private val typos = mapOf(
        "en" to mapOf(
            "teh" to "the", "thsi" to "this", "becuase" to "because", "recieve" to "receive",
            "definately" to "definitely", "helo" to "hello", "dont" to "don't", "im" to "I'm",
            "i" to "I", "wierd" to "weird", "iphone" to "iPhone", "adn" to "and",
        ),
        "de" to mapOf(
            "haus" to "Haus", "strasse" to "Straße", "muede" to "müde", "schoen" to "schön",
            "Fussball" to "Fußball", "nciht" to "nicht", "dsa" to "das", "ueber" to "über",
        ),
        "es" to mapOf(
            "espanol" to "español", "manana" to "mañana", "qeu" to "que", "nino" to "niño",
            "corazon" to "corazón", "tambien" to "también",
        ),
    )

    @Test
    fun typoTables() {
        for ((lang, table) in typos) {
            val c = TestWords.corrector(lang)
            for ((typed, want) in table) assertEquals("$lang: $typed", want, fix(c, typed))
        }
    }

    @Test
    fun aLetterHitInsteadOfSpaceSplitsTheWord() {
        val en = TestWords.corrector("en")
        assertEquals("week day", fix(en, "weekbday"))
        assertEquals("the cat", fix(en, "thebcat"))
        assertEquals("of the", fix(en, "ofnthe"))
        assertEquals("Next Monday", fix(en, "Nextbmonday"))
        assertEquals("good night", fix(en, "goodvnight"))
        // Only the letters above the space bar, and only common words on both sides.
        assertTrue(fix(en, "weekxday") != "week day")
        assertNull("both halves must be words", en.spaceSplit("hambrger"))
        assertNull("a two-letter half must be common", en.spaceSplit("ugnlater"))
        assertEquals("German nouns keep their capital", "das Haus", fix(TestWords.corrector("de"), "dasbhaus"))
        assertEquals("la casa", fix(TestWords.corrector("es"), "lavcasa"))
    }

    @Test
    fun capitalIIsASwitch() {
        val en = TestWords.corrector("en")
        fun lower(t: String) = en.autocorrection(t, en.suggest(t, false), capitalI = false)
        assertNull("i stays i", lower("i"))
        assertEquals("i'm", lower("im"))
        assertEquals("don't", lower("dont"))
        assertEquals("the", lower("teh"))
        assertEquals("I", fix(en, "i"))
    }

    @Test
    fun commonWordsTipCloseCalls() {
        val plain = TestWords.corrector("en")
        assertEquals("known", plain.suggest("kbowin", false).first().word)
        // A word you use a lot wins between two close matches...
        val mine = Corrector(listOf(TestWords.get("en")), TestWords.keys("en"), boost = { if (it == "knowing") WordCounts.MAX_BOOST else 0f })
        assertEquals("knowing", mine.suggest("kbowin", false).first().word)
        // ...but never over a much closer one: "bowing" can't beat "knowing" for "kbowing".
        val bowing = Corrector(listOf(TestWords.get("en")), TestWords.keys("en"), boost = { if (it == "bowing") WordCounts.MAX_BOOST else 0f })
        assertEquals("knowing", fix(bowing, "kbowing"))
    }

    /** Real words are never replaced: correct words, German nouns, and swear words and slurs. */
    private val keep = mapOf(
        "en" to listOf("the", "hello", "their", "there", "cafe", "fuck", "fucking", "shit", "bitch", "cunt", "asshole", "bollocks", "crap", "nigger", "faggot", "retard"),
        "de" to listOf("Haus", "Straße", "danke", "schon", "Scheiße", "Arschloch", "Fotze", "Wichser", "Hurensohn", "Schwuchtel", "Kanake", "Spast"),
        "es" to listOf("gracias", "porque", "el", "mierda", "puta", "joder", "coño", "cabrón", "gilipollas", "pendejo", "maricón", "hostia"),
    )

    @Test
    fun realWordsAreNeverReplaced() {
        for ((lang, words) in keep) {
            val c = TestWords.corrector(lang)
            for (w in words) {
                assertTrue("$lang: $w is a real word", c.inList(w))
                assertNull("$lang: $w stays as typed", fix(c, w))
                assertNull("$lang: ${Chars.capitalize(w)} stays as typed", fix(c, Chars.capitalize(w)))
            }
        }
    }

    @Test
    fun swearWordSwitchOnlyDecidesTheStrip() {
        val swears = mapOf("en" to listOf("fuck", "shit", "cunt"), "de" to listOf("Arschloch", "Fotze"), "es" to listOf("mierda", "joder"))
        for ((lang, words) in swears) {
            val c = TestWords.corrector(lang)
            for (w in words) {
                val prefix = w.dropLast(1)
                assertFalse("$lang: $w hidden with the switch off", c.suggest(prefix, false, 12).any { it.word == w })
                assertFalse("$lang: $w hidden when typed in full too", c.suggest(w, false, 12).any { it.word == w })
                assertTrue("$lang: $w suggested with the switch on", c.suggest(w, true, 12).any { it.word == w })
                assertTrue("$lang: $w still a real word with the switch off", c.inList(w))
            }
        }
    }

    @Test
    fun germanNounsKeepTheirCapitals() {
        val c = TestWords.corrector("de")
        assertTrue(c.suggest("hau", false, 8).any { it.word == "Haus" })
        assertEquals("Haus", Chars.applyCase("hau", "Haus"))
        assertEquals("HAUS", Chars.applyCase("HAU", "Haus"))
        assertEquals("Haus", Chars.applyCase("Hau", "Haus"))
        assertEquals("caps lock", "HAUS", Chars.applyCase("hau", "Haus", capsLock = true))
    }

    @Test
    fun cheapMatches() {
        val en = TestWords.corrector("en")
        assertTrue(en.suggest("cafe", false).any { it.word == "café" })
        assertEquals("I'm", en.suggest("im", false).first().word)
        val es = TestWords.corrector("es")
        assertEquals("español", es.suggest("espanol", false).first().word)
    }

    @Test
    fun completionsStartWithWhatWasTyped() {
        val c = TestWords.corrector("en")
        val s = c.suggest("hel", false, 6)
        assertTrue(s.any { it.word == "help" })
        assertTrue(s.any { it.word == "hello" || it.word == "held" })
        assertNull("a prefix of a real word is never autocorrected", fix(c, "hel"))
    }

    @Test
    fun twoLanguagesAtOnce() {
        val mixed = TestWords.corrector("en", "de")
        assertTrue("German words while English is picked", mixed.suggest("schoen", false).any { it.word == "schön" })
        assertTrue("English still there", mixed.suggest("teh", false).first().word == "the")
        assertTrue(mixed.inList("Straße") && mixed.inList("house"))
        assertNull("a German word is real in a mixed sentence", fix(mixed, "danke"))
        // The same word, equally common in both lists: the picked language wins the tie.
        val a = Dictionary.build("en", sequenceOf("hand\t150\t-"))
        val b = Dictionary.build("de", sequenceOf("hand\t150\t-"))
        assertEquals("en", Corrector(listOf(a, b), null).suggest("hand", false).first().language)
        assertEquals("de", Corrector(listOf(b, a), null).suggest("hand", false).first().language)
    }

    @Test
    fun removedWordsAreNeverSuggested() {
        val c = Corrector(listOf(TestWords.get("en")), TestWords.keys("en"), removed = setOf("help"))
        assertFalse(c.suggest("hel", false, 8).any { it.word == "help" })
        assertTrue("still a real word", c.inList("help"))
        val split = Corrector(listOf(TestWords.get("en")), TestWords.keys("en"), removed = setOf("week day"))
        assertTrue("a two-word fix can be removed too", fix(split, "weekbday") != "week day")
    }

    @Test
    fun learnedWordsCountAsRealWords() {
        val mine = Dictionary.ofWords("user", listOf("corkkeys"), 120)
        val c = Corrector(listOf(TestWords.get("en")), TestWords.keys("en"), learned = mine)
        assertTrue(c.inList("corkkeys"))
        assertNull(fix(c, "corkkeys"))
        assertTrue(c.suggest("corkk", false).any { it.word == "corkkeys" })
    }

    @Test
    fun aMadeUpWordStays() {
        val c = TestWords.corrector("en")
        for (w in listOf("zqxv", "Kristensson", "bfgq", "xyzzy")) assertNull(w, fix(c, w))
    }

    @Test
    fun longerWordsNeedLessProof() {
        for (n in 3 until 12) assertTrue("$n letters", Corrector.margin(n) >= Corrector.margin(n + 1))
        // A letter short of a less common word, with nothing else near it.
        val c = TestWords.corrector("en")
        for ((typed, want) in mapOf("challege" to "challenge", "somewere" to "somewhere", "temperatur" to "temperature", "peopl" to "people"))
            assertEquals(typed, want, fix(c, typed))
    }

    @Test
    fun aWordThatBothEndsAndFixesWhatWasTypedIsAFix() {
        val c = TestWords.corrector("en")
        assertEquals("will", fix(c, "wil"))
        assertTrue("the best correction is always in the list", c.suggest("th", false, 3).any { it.correction })
    }

    @Test
    fun aNameIsLeftAlone() {
        val c = TestWords.corrector("en")
        fun name(w: String) = c.autocorrection(w, c.suggest(w, false), name = true)
        for (w in listOf("Siobhanne", "Publixx", "Kowalczyk", "Zhai")) assertNull(w, name(w))
        assertEquals("only swapped letters are fixed in one", "April", name("Aprli"))
        // German gives every noun a capital, so there it says nothing.
        val de = TestWords.corrector("de")
        assertEquals("Haustür", de.autocorrection("Haustüe", de.suggest("Haustüe", false), name = true))
    }

    @Test
    fun capitalsOnPurposeStay() {
        val c = TestWords.corrector("en")
        for (w in listOf("TBH", "XKCD", "OPNx", "LaTeX", "sooo", "noooo", "awwww", "I'd've")) assertNull(w, fix(c, w))
        assertEquals("the apostrophe is still missing", "DON'T", Chars.applyCase("DONT", fix(c, "DONT") ?: ""))
        assertEquals("The", Chars.applyCase("THe", fix(c, "THe") ?: ""))
    }

    @Test
    fun iPhoneKeepsItsSmallLetter() {
        assertEquals("iPhone", Chars.applyCase("Iphone", "iPhone"))
        assertEquals("IPHONE", Chars.applyCase("IPHONE", "iPhone"))
    }

    @Test
    fun ownersAndApostrophes() {
        val c = TestWords.corrector("en")
        for (w in listOf("Jellyfin's", "dogs'", "James'", "goin'", "don’t")) assertTrue(w, c.inList(w))
        assertEquals("the", fix(c, "teh"))
        assertEquals("a closing quote is kept", "the'", fix(c, "teh'"))
        assertNull("more than one of them, not an owner", fix(c, "dinos"))
    }

    @Test
    fun knownMisspellingsComeFromTheirList() {
        val d = Dictionary.build("t", sequenceOf("which\t180\t-", "with\t190\t-"), fixes = listOf("# note", "wich\twhich", "", "broken line"))
        assertEquals("which", d.knownFix("wich"))
        assertEquals("which", d.knownFix("Wich"))
        assertNull(d.knownFix("with"))
        val c = Corrector(listOf(d), null)
        assertEquals("which", fix(c, "wich"))
        val removed = Corrector(listOf(d), null, removed = setOf("which"))
        assertTrue("a word you removed is never offered", removed.suggest("wich", false).none { it.word == "which" })
    }

    @Test
    fun twoWordsRunTogether() {
        val en = TestWords.corrector("en")
        for ((typed, want) in mapOf("ofcourse" to "of course", "alot" to "a lot", "thisis" to "this is", "iam" to "i am", "Iwill" to "I will"))
            assertEquals(typed, want, fix(en, typed))
        assertNull("a brand is not two words", en.missedSpace("facebook"))
        assertNull("German makes words this way", TestWords.corrector("de").missedSpace("dasist"))
        assertEquals("a ver", fix(TestWords.corrector("es"), "aver"))
    }

    @Test
    fun whatTheSpellCheckerUnderlines() {
        val c = TestWords.corrector("en")
        for (w in listOf("teh", "definately", "wich", "recieve")) assertTrue(w, c.looksWrong(w))
        for (w in listOf("the", "The", "don’t", "Jellyfin's", "well-known", "TBH", "OPNsense", "systemd", "lol", "fuck")) assertFalse(w, c.looksWrong(w))
        assertTrue("one bad half is enough", c.looksWrong("well-knwon"))
    }
}
