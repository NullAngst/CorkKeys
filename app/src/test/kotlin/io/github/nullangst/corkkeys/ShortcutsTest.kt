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

class ShortcutsTest {
    private class MemoryStore(var ready: Boolean = true) : WordStore {
        var lines = listOf<String>()
        override fun read(): List<String>? = if (ready) lines else null
        override fun write(words: Collection<String>): Boolean {
            if (ready) lines = words.sorted()
            return ready
        }
    }

    @Test
    fun findsIgnoringCase() {
        val s = Shortcuts(MemoryStore())
        assertTrue(s.put("brb", "be right back"))
        assertEquals("be right back", s.find("brb"))
        assertEquals("be right back", s.find("BRB"))
        assertNull(s.find("br"))
        assertNull(s.find(""))
    }

    @Test
    fun onlyWordsTheKeyboardCanType() {
        val s = Shortcuts(MemoryStore())
        assertTrue(Shortcuts.valid("omw"))
        assertTrue(Shortcuts.valid("y'all"))
        assertTrue(Shortcuts.valid("grüße"))
        assertFalse("digits end a word", Shortcuts.valid("addr2"))
        assertFalse(Shortcuts.valid("two words"))
        assertFalse(Shortcuts.valid("'tis"))
        assertFalse(Shortcuts.valid(""))
        assertFalse(Shortcuts.valid("a".repeat(Shortcuts.MAX_KEY + 1)))
        assertFalse(s.put("ok", "  "))
        assertFalse(s.put("ok", "x".repeat(Shortcuts.MAX_TEXT + 1)))
    }

    @Test
    fun survivesARestartWithNewlinesAndTabs() {
        val store = MemoryStore()
        val text = "line one\nline\ttwo \\ with a backslash"
        Shortcuts(store).put("sig", text)
        assertEquals(text, Shortcuts(store).find("sig"))
        assertEquals("one shortcut, one line", 1, store.lines.size)
    }

    @Test
    fun renameAndDelete() {
        val store = MemoryStore()
        val s = Shortcuts(store)
        s.put("ty", "thank you")
        s.put("tyvm", "thank you very much", old = "ty")
        assertNull(s.find("ty"))
        assertEquals("thank you very much", s.find("tyvm"))
        s.remove("tyvm")
        assertTrue(s.all().isEmpty())
        assertTrue(Shortcuts(store).all().isEmpty())
    }

    @Test
    fun lockedStorageIsNotCachedEmpty() {
        val store = MemoryStore(ready = false)
        store.lines = listOf("brb\tbe right back")
        val s = Shortcuts(store)
        assertNull("nothing before the first unlock", s.find("brb"))
        assertFalse("and nothing is saved over what is there", s.put("omw", "on my way"))
        store.ready = true
        assertEquals("be right back", s.find("brb"))
    }

    @Test
    fun escapeRoundTrips() {
        for (t in listOf("plain", "a\\nb", "tab\there", "new\nline", "\\", "ends with \\")) {
            assertEquals(t, Shortcuts.unescape(Shortcuts.escape(t)))
            assertFalse(Shortcuts.escape(t).contains('\n'))
        }
    }
}
