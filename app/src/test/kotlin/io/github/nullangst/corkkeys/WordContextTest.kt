/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import io.github.nullangst.corkkeys.WordContext.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordContextTest {
    private fun check(want: Place, vararg before: String) {
        for (b in before) assertEquals("after [$b]", want, WordContext.of(b))
    }

    @Test
    fun ordinaryWords() {
        check(Place.WORD, "", "see ", "see\n", "\"", "(", "see (", "'", "‘", "¿", "*", "see, ", "well,", "wait...", "wait… ", "was--", "a—")
        assertEquals(Place.WORD, WordContext.of(null))
    }

    @Test
    fun lettersStraightAfterADigit() {
        check(Place.AFTER_DIGIT, "15", "the 15", "15t", "b2", "covid19", "1.5", "$5", "10:30", "x86_64")
        check(Place.WORD, "15 ")
    }

    @Test
    fun piecesOfAddressesPathsAndCommands() {
        check(Place.ATTACHED, "@", "#", "/", "~/", "foo/", "https://", "foo_", "FOO=", "a@b.", "example.", "www.example.", ":", "e.", "a@b-")
        check(Place.ATTACHED, "-", "--", "see -", "5-", "covid-19-")
    }

    @Test
    fun theMiddleOfAWord() = check(Place.ATTACHED, "hel", "don'")

    @Test
    fun halvesOfACompound() = check(Place.HYPHENATED, "well-", "a mother-in-")

    @Test
    fun aCapitalMidSentence() {
        for (b in listOf("I met ", "I met (", "met, ")) assertTrue(b, WordContext.midSentence(b))
        for (b in listOf("", "  ", "Done. ", "Done! ", "Done.\n", "- ", "\n", "He said: ", "Really? \"")) assertFalse(b, WordContext.midSentence(b))
        assertFalse(WordContext.midSentence(null))
    }

    @Test
    fun whatTheSpellCheckerJudges() {
        for (t in listOf("hello", "don't", "don’t", "well-known")) assertTrue(t, WordContext.checkable(t))
        for (t in listOf("15th", "example.com", "a@b", "/etc/fstab", "#linux", "foo_bar", "...", "")) assertFalse(t, WordContext.checkable(t))
    }
}
