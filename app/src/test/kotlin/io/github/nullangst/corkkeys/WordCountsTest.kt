/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordCountsTest {
    private val day = 20_000L

    @Test
    fun countsFadeByHalfEveryHalfLife() {
        val w = WordCounts()
        repeat(8) { w.used("knowing", day) }
        assertEquals(8.0, w.count("knowing", day), 0.001)
        assertEquals(4.0, w.count("knowing", day + WordCounts.HALF_LIFE_DAYS.toLong()), 0.001)
        assertEquals("case doesn't matter", 8.0, w.count("Knowing", day), 0.001)
    }

    @Test
    fun boostGrowsSlowlyAndStops() {
        val w = WordCounts()
        w.used("bowing", day)
        assertEquals("one use is not a habit", 0f, w.boost("bowing", day))
        repeat(4) { w.used("bowing", day) }
        val five = w.boost("bowing", day)
        repeat(500) { w.used("bowing", day) }
        val lots = w.boost("bowing", day)
        assertTrue(five > 0f && lots > five)
        assertEquals(WordCounts.MAX_BOOST, lots)
    }

    @Test
    fun onlyWordsAreCounted() {
        val w = WordCounts()
        for (s in listOf("a", "1234", "abc123", "pizza 🍕", "x".repeat(41), "-dash")) w.used(s, day)
        assertEquals(0, w.size)
        assertTrue(WordCounts.countable("don't"))
        assertFalse(WordCounts.countable("two words"))
    }

    @Test
    fun capKeepsTheMostUsed() {
        val w = WordCounts()
        repeat(3) { w.used("keepme", day) }
        for (i in 0 until WordCounts.MAX_WORDS + 50) w.used("word" + ('a' + i % 26) + ('a' + i / 26 % 26) + ('a' + i / 676), day)
        assertTrue(w.size <= WordCounts.MAX_WORDS)
        assertEquals(3.0, w.count("keepme", day), 0.001)
    }

    @Test
    fun oldWordsDropOff() {
        val w = WordCounts()
        w.used("once", day)
        w.prune(day + 200)
        assertEquals(0, w.size)
    }

    @Test
    fun savesAndLoads() {
        val w = WordCounts()
        repeat(3) { w.used("hello", day) }
        w.used("Haus", day - 5)
        val back = WordCounts()
        back.decode(w.encode() + "\njunk line\nbad\tx\t1")
        assertEquals(2, back.size)
        assertEquals(3.0, back.count("hello", day), 0.01)
        assertEquals(w.count("haus", day), back.count("haus", day), 0.01)
    }
}
