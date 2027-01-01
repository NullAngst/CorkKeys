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
import java.io.File
import java.util.zip.GZIPInputStream

class DictionaryTest {
    private val languages = listOf("en", "de", "es")
    private val cap = 250_000

    private fun lines(lang: String) =
        GZIPInputStream(File(TestWords.dir, "$lang.txt.gz").inputStream()).bufferedReader(Charsets.UTF_8).readLines()

    @Test
    fun shippedListsAreWellFormed() {
        for (lang in languages) {
            val lines = lines(lang)
            assertTrue("$lang under its cap", lines.size <= cap)
            var last = Int.MAX_VALUE
            for ((i, line) in lines.withIndex()) {
                assertTrue("$lang line ${i + 1} is blank", line.isNotBlank())
                val parts = line.split('\t')
                assertEquals("$lang line ${i + 1}: three columns", 3, parts.size)
                val f = parts[1].toInt()
                assertTrue("$lang line ${i + 1}: frequency 0 to 255", f in 0..255)
                assertTrue("$lang line ${i + 1}: most common first", f <= last)
                assertTrue("$lang line ${i + 1}: flag", parts[2] == "o" || parts[2] == "-")
                last = f
            }
        }
    }

    @Test
    fun everyListLoads() {
        for (lang in languages) {
            val d = TestWords.get(lang)
            assertTrue(d.size > 100_000)
            assertTrue(d.find(d.word(0)) == 0)
            assertEquals(-1, d.find("zzqqxxnotaword"))
        }
    }

    @Test
    fun wordCountsMatchTheReadme() {
        val readme = File("../README.md").readText()
        for (lang in languages) {
            val count = lines(lang).size
            val shown = "%,d".format(java.util.Locale.US, count)
            assertTrue("README lists $lang with $shown words", readme.contains("| $lang | $shown |"))
        }
    }

    private fun small(name: String) = File(TestWords.dir, name).readLines().filter { it.isNotBlank() && !it.startsWith("#") }

    @Test
    fun extraListsDoWhatTheirFlagSays() {
        for (lang in languages) {
            val d = TestWords.get(lang)
            val extra = small("${lang}_extra.txt")
            val seen = HashSet<String>()
            for (line in extra) {
                val (w, _, flag) = line.split('\t')
                assertTrue("$lang: $w is there once", seen.add(w))
                val id = d.find(w)
                when (flag) {
                    "x" -> assertEquals("$lang: $w is taken out", -1, id)
                    "o" -> assertTrue("$lang: $w is known and marked possibly offensive", id >= 0 && d.offensive(id))
                    "-" -> assertTrue("$lang: $w is known", id >= 0)
                    else -> throw AssertionError("$lang: $w has the unknown flag $flag")
                }
            }
            assertTrue("$lang has swear words, everyday words", extra.any { it.endsWith("o") } && extra.any { it.endsWith("-") })
        }
    }

    @Test
    fun knownFixesAreMisspellingsOfRealWords() {
        for (lang in languages) {
            val c = Corrector(listOf(TestWords.get(lang)), null)
            for (line in small("${lang}_fixes.txt")) {
                val (typed, want) = line.split('\t')
                assertEquals("$lang: $typed is lower case", typed.lowercase(), typed)
                assertFalse("$lang: $typed is a real word, so its fix would never be used", c.inList(typed))
                for (w in want.split(' ')) assertTrue("$lang: $w, the fix for $typed, is a real word", c.inList(w))
            }
        }
    }

    @Test
    fun readsGzippedAndPlainLists() {
        // The APK may hold a list gzipped, or already unpacked by the packager; both must load.
        val plain = "the\t200\t-\nhaus\t120\t-\n".toByteArray()
        val zipped = java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write(plain) } }.toByteArray()
        for (bytes in listOf(plain, zipped)) {
            val d = Dictionary.read("t", bytes.inputStream(), null)
            assertEquals(2, d.size)
            assertTrue(d.find("haus") >= 0)
        }
    }

    @Test
    fun trieAnswersExactly() {
        val d = Dictionary.build("t", sequenceOf("the\t200\t-", "they\t150\t-", "Haus\t120\t-", "damn\t80\to", "", "bad line", "x\tnotanumber\t-"))
        assertEquals(4, d.size)
        assertTrue(d.find("the") >= 0)
        assertTrue(d.find("they") >= 0)
        assertEquals(-1, d.find("th"))
        assertEquals(-1, d.find("haus"))
        assertTrue(d.offensive(d.find("damn")))
        assertFalse(d.offensive(d.find("the")))
        assertEquals(200, d.maxFrequency(0))
    }
}
