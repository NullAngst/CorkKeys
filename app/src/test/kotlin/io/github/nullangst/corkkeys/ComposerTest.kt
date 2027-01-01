/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.view.inputmethod.InputConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The composer against a pretend app: where letters go, and what autocorrect and backspace may touch. */
class ComposerTest {
    private class Typing(text: String = "") : Composer.Host {
        val app = FakeEditor(text)
        var time = 10_000L
        val learned = ArrayList<String>()
        val names = ArrayList<String>()
        val used = ArrayList<String>()
        val fixes = mapOf("teh" to "the", "Smyth" to "Smith", "ctl" to "cat")
        override val field = Field.read(0x1, 0)
        override val doubleSpace = true
        override fun connection(): InputConnection = app.connection
        override fun composing() = true
        override fun autocorrectOn() = true
        override fun autocorrection(typed: String, name: Boolean): String? {
            names += if (name) listOf(typed) else emptyList()
            return fixes[typed]
        }
        override fun wordChanged() {}
        override fun learn(word: String) {
            learned += word
        }
        override fun used(word: String) {
            used += word
        }

        val composer = Composer(this) { time }

        init {
            composer.start(app.selStart, app.selEnd)
        }

        /** The app says where its cursor is, [after] this many milliseconds. */
        fun report(after: Long = 20) {
            time += after
            composer.onSelection(app.selStart, app.selEnd, app.compStart, app.compEnd)
        }

        fun type(s: String) {
            for (c in s) {
                if (c == ' ') composer.space(time) else composer.text(c.toString())
                // Slower than a double-space.
                report()
                time += 700
            }
        }

        val text: String get() = app.text.toString()
    }

    @Test
    fun autocorrectAndItsUndo() {
        val t = Typing()
        t.type("teh ")
        assertEquals("the ", t.text)
        t.composer.backspace()
        assertEquals("teh", t.text)
        t.report()
        t.composer.space(t.time)
        assertEquals("an undone correction stays undone", "teh ", t.text)
    }

    @Test
    fun lettersAfterAnUndoCarryTheWordOn() {
        val t = Typing()
        t.type("teh ")
        t.composer.backspace()
        t.report()
        t.type("ctl")
        assertEquals("tehctl", t.app.composing)
        t.type(" ")
        assertEquals("the added letters aren't a word of their own", "tehctl ", t.text)
    }

    @Test
    fun aWordThatWasAlreadyThereIsLeftAlone() {
        val t = Typing("Dear Smyth")
        assertEquals("picked up for its suggestions", "Smyth", t.composer.word.toString())
        assertFalse(t.composer.mayCorrect("Smyth"))
        t.type(" ")
        assertEquals("Dear Smyth ", t.text)
        // Coming back to one by moving the cursor is the same.
        t.app.select(10)
        t.report(after = 5000)
        assertEquals("Smyth", t.composer.word.toString())
        t.composer.space(t.time)
        assertEquals("Dear Smyth  ", t.text)
    }

    @Test
    fun aWordYouEditIsCorrectedLikeAnyOther() {
        val t = Typing("te")
        t.type("h ")
        assertEquals("the ", t.text)
    }

    @Test
    fun lettersAfterADigitAreNoWord() {
        val t = Typing()
        t.type("15t")
        assertEquals("nothing composed, so nothing suggested", "", t.app.composing)
        // "teh" is the one thing this pretend corrector always changes.
        t.type("eh ")
        assertEquals("15teh ", t.text)
        assertTrue("and nothing learned", t.learned.isEmpty())
    }

    @Test
    fun theCursorLandingInAnOrdinalStartsNoWord() {
        val t = Typing("the 15th")
        assertEquals("", t.composer.word.toString())
        val b = Typing("the 15thx")
        b.composer.backspace()
        b.report()
        assertEquals("", b.composer.word.toString())
    }

    @Test
    fun piecesOfAddressesAreLeftAloneAndNotLearned() {
        for (s in listOf("@teh ", "#teh ", "www.teh ", "foo/teh ", "--teh ")) {
            val t = Typing()
            t.type(s)
            assertEquals(s, t.text)
            assertFalse("$s is not learned", "teh" in t.learned)
        }
        val t = Typing()
        t.type("#te")
        t.composer.pick("teh", 0)
        t.type("see ")
        assertEquals("picked from the strip or not", listOf("see"), t.used)
    }

    @Test
    fun aDotWithALetterAfterItWasNoSentenceEnd() {
        val t = Typing()
        t.type("teh.")
        assertEquals("the.", t.text)
        t.type("x")
        assertEquals("teh.x", t.text)
        val s = Typing()
        s.type("teh. x")
        assertEquals("the. x", s.text)
    }

    @Test
    fun aCapitalInTheMiddleOfASentenceIsAName() {
        val t = Typing()
        t.type("Smyth met Smyth ")
        assertEquals("only the second one was given its capital by hand", listOf("Smyth"), t.names)
    }

    @Test
    fun anUndoneCorrectionStaysUndoneInThisField() {
        val t = Typing()
        t.type("teh ")
        t.composer.backspace()
        t.report()
        t.type(" and teh ")
        assertEquals("teh and teh ", t.text)
        t.composer.start(t.app.selStart, t.app.selEnd)
        t.type("teh ")
        assertEquals("the next field starts over", "teh and teh the ", t.text)
    }

    @Test
    fun aNewLineCorrectsLikeASpace() {
        val t = Typing()
        t.type("teh")
        t.composer.enter()
        assertEquals("the", t.text)
        assertEquals("the key went out too", 2, t.app.keys)
    }

    @Test
    fun anAppThatRestartsTheFieldOnEveryLetterStillGetsAutocorrect() {
        val t = Typing()
        for (c in "teh") {
            t.type(c.toString())
            t.composer.start(t.app.selStart, t.app.selEnd, restarting = true)
        }
        t.type(" ")
        assertEquals("the ", t.text)
    }

    @Test
    fun aWordTypedAcrossRestartsCountsAsTypedInFull() {
        val t = Typing()
        for (c in "zhai") {
            t.type(c.toString())
            t.composer.start(t.app.selStart, t.app.selEnd, restarting = true)
        }
        t.type(" ")
        assertEquals(listOf("zhai"), t.learned)
    }

    @Test
    fun undoneAndFoundWordsAreNotLearned() {
        val t = Typing("Smyth")
        t.type(" teh ")
        t.composer.backspace()
        t.report()
        t.type(" ")
        assertEquals("Smyth teh ", t.text)
        assertTrue(t.learned.toString(), t.learned.isEmpty())
    }

    @Test
    fun anArrowEndsTheWord() {
        val t = Typing()
        t.type("helo")
        t.composer.move(21, false)
        assertEquals(2, t.app.keys)
        assertEquals("", t.app.composing)
        t.app.select(3)
        t.report()
        t.type("l")
        assertEquals("the letter goes in at the cursor", "hello", t.text)
    }

    @Test
    fun aPasteGoesInAfterTheWordNotOverIt() {
        val t = Typing()
        t.type("see")
        t.composer.settle()
        t.app.put(" this")
        t.report()
        t.type("x")
        assertEquals("see thisx", t.text)
    }

    @Test
    fun tappingElsewhereRightAfterALetterEndsTheWord() {
        val t = Typing()
        for (c in "elo") t.composer.text(c.toString())
        t.report()
        // Well inside the half second that our own edits get.
        t.app.select(0)
        t.report()
        t.composer.text("h")
        assertEquals("helo", t.text)
    }

    @Test
    fun aChatThatClearsItsBoxRightAfterALetterDoesntGetTheWordBack() {
        val t = Typing()
        t.type("see yo")
        t.composer.text("u")
        // Send, pressed in the app well inside the half second our own edits get.
        t.app.clear()
        t.report()
        assertEquals("", t.composer.word.toString())
        t.type("ok")
        assertEquals("ok", t.text)
    }

    @Test
    fun keysFromElsewhereDontLeaveAStaleWord() {
        // A hardware backspace, or an app that edits its own text, while the word is being typed.
        val t = Typing("hello")
        assertEquals("hello", t.composer.word.toString())
        repeat(5) {
            t.app.hardwareBackspace()
            t.report()
        }
        t.type("x")
        assertEquals("x", t.text)
    }

    @Test
    fun ourOwnLateUpdatesDontEndTheWord() {
        val t = Typing()
        t.composer.text("h")
        t.composer.text("e")
        t.composer.text("l")
        // The app catches up one letter at a time.
        t.composer.onSelection(1, 1, 0, 1)
        t.composer.onSelection(2, 2, 0, 2)
        assertEquals("hel", t.composer.word.toString())
        assertFalse("cursor first, composing text second", Composer.leftWord(3, 3, 0, 2))
        assertFalse(Composer.leftWord(3, 3, -1, -1))
        assertTrue(Composer.leftWord(0, 0, 0, 3))
        assertTrue(Composer.leftWord(1, 3, 0, 3))
        // And a very slow one.
        t.report(after = 3000)
        assertEquals("hel", t.composer.word.toString())
    }

    @Test
    fun theSpaceAfterAPickIsOnlyTakenForYoursWhileTheCursorStays() {
        val t = Typing()
        t.type("hel")
        t.composer.pick("hello", 1)
        t.report()
        t.composer.space(t.time)
        assertEquals("the keyboard's space counts as yours", "hello ", t.text)

        val moved = Typing()
        moved.type("hel")
        moved.composer.pick("hello", 1)
        moved.report()
        moved.composer.cursor(-3)
        moved.app.select(3)
        moved.report()
        moved.composer.space(moved.time)
        assertEquals("hel lo ", moved.text)
    }

    @Test
    fun aBackspaceSlideDeletesWords() {
        val t = Typing("one two three")
        t.composer.selectWords(1)
        t.composer.selectWords(2)
        assertEquals("two three", t.text.substring(t.app.selStart, t.app.selEnd))
        t.composer.deleteSelectedWords()
        assertEquals("one ", t.text)
    }

    @Test
    fun aCancelledSlideDeletesNothingAndIsForgotten() {
        val t = Typing("one two three")
        t.composer.selectWords(2)
        t.report()
        t.composer.cancelSlide()
        assertEquals(13, t.app.selStart)
        assertEquals(13, t.app.selEnd)
        t.composer.deleteSelectedWords()
        assertEquals("one two three", t.text)
        t.report(after = 5000)
        // Somewhere else: the next slide starts from there.
        t.app.select(7)
        t.report(after = 5000)
        t.composer.selectWords(1)
        t.composer.deleteSelectedWords()
        assertEquals("one  three", t.text)
    }

    @Test
    fun aSlideWithTextSelectedShowsWhatWillGo() {
        val t = Typing("one two three")
        t.app.select(8, 13)
        t.report(after = 5000)
        t.composer.selectWords(1)
        assertEquals("two three", t.text.substring(t.app.selStart, t.app.selEnd))
        t.composer.selectWords(0)
        assertEquals("three", t.text.substring(t.app.selStart, t.app.selEnd))
        t.composer.selectWords(1)
        t.composer.deleteSelectedWords()
        assertEquals("one ", t.text)
    }

    @Test
    fun nothingHappensWithoutAField() {
        val none = object : Composer.Host {
            override fun connection(): InputConnection? = null
            override val field = FieldInfo.PLAIN
            override val doubleSpace = true
            override fun composing() = false
            override fun autocorrectOn() = false
            override fun autocorrection(typed: String, name: Boolean): String? = null
            override fun wordChanged() {}
            override fun learn(word: String) {}
            override fun used(word: String) {}
        }
        val c = Composer(none) { 0L }
        c.start(-1, -1)
        c.text("a")
        c.backspace()
        c.cancelSlide()
        c.settle()
        assertEquals("", c.word.toString())
        assertNull(none.connection())
    }
}
