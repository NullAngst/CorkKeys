/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.view.inputmethod.InputConnection
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Types whole phrases the way the keyboard does: key by key through the real [Composer], with the
 * real [Corrector] and the shipped word lists, into a pretend text field. The phrases are in
 * src/test/resources/typing. When autocorrect does something silly on the phone, add the phrase there.
 */
class TypingTest {
    private class Typist(lang: String, private val capitalI: Boolean = false, inputType: Int = 0x1) : Composer.Host {
        val app = FakeEditor()
        private var time = 10_000L
        private val corrector = TestWords.corrector(lang)
        override val field = Field.read(inputType, 0)
        override val doubleSpace = true
        override fun connection(): InputConnection = app.connection
        override fun composing() = field.allowsSuggestions(true)
        override fun autocorrectOn() = field.allowsAutocorrect
        override fun autocorrection(typed: String, name: Boolean) =
            corrector.autocorrection(typed, corrector.suggest(typed, false), capitalI, name)
        override fun wordChanged() {}
        override fun learn(word: String) {}
        override fun used(word: String) {}

        val composer = Composer(this) { time }.also { it.start(0, 0) }

        private fun report() {
            time += 20
            composer.onSelection(app.selStart, app.selEnd, app.compStart, app.compEnd)
        }

        fun type(s: String): String {
            for (c in s) {
                if (c == ' ') composer.space(time) else composer.text(c.toString())
                report()
                // Slower than a double-space period.
                time += 700
            }
            return app.text.toString()
        }
    }

    private fun table(name: String): List<Pair<String, String>> =
        File("src/test/resources/typing/$name.txt").readLines()
            .filter { it.isNotBlank() && !it.startsWith("# ") && !it.startsWith("## ") }
            .map { it.substringBefore('\t') to it.substringAfter('\t', it) }

    private fun phrases(lang: String) {
        val rows = table(lang)
        assertTrue("$lang has phrases", rows.size > 50)
        val wrong = rows.mapNotNull { (typed, want) ->
            val got = Typist(lang).type("$typed ").dropLast(1)
            if (got == want) null else "[$typed] became [$got], not [$want]"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test
    fun english() = phrases("en")

    @Test
    fun german() = phrases("de")

    @Test
    fun spanish() = phrases("es")

    @Test
    fun everydayMisspellings() {
        val wrong = table("misspellings_en").mapNotNull { (typed, want) ->
            val got = Typist("en").type("$typed ").dropLast(1)
            if (got == want) null else "[$typed] became [$got], not [$want]"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test
    fun anOrdinalStaysWhateverYouUseALot() {
        // "15th" turned into "15to" for someone who types "to" a lot: with common words on, "to" got past the margin.
        val c = Corrector(listOf(TestWords.get("en")), TestWords.keys("en"), boost = { if (it == "to") WordCounts.MAX_BOOST else 0f })
        assertEquals("on its own, th is no to either", null, c.autocorrection("th", c.suggest("th", false)))
        for (s in listOf("1st", "2nd", "3rd", "4th", "15th", "22nd", "101st")) assertEquals("$s ", Typist("en").type("$s "))
    }

    @Test
    fun aWebAddressTakesItsCorrectionBack() {
        val t = Typist("en")
        assertEquals("the dot looks like the end of a sentence", "GitHub.", t.type("github."))
        assertEquals("github.c", t.type("c"))
        assertEquals("github.com ", t.type("om "))
        assertEquals("a real end of a sentence keeps its fix", "the. And ", Typist("en").type("teh. And "))
    }

    @Test
    fun addressesAreNeverCorrectedInTheirOwnFields() {
        // Email and web address fields.
        for (type in listOf(0x1 or 0x20, 0x1 or 0x10)) {
            val t = Typist("en", inputType = type)
            assertEquals("teh ", t.type("teh "))
        }
    }

    @Test
    fun capitalIFollowsItsSwitch() {
        assertEquals("i think i'm ", Typist("en").type("i think im "))
        assertEquals("I think I'm ", Typist("en", capitalI = true).type("i think im "))
    }
}
