/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenSessionsTest {
    @Test
    fun aListIsNeededUntilTheLastSessionCloses() {
        val s = OpenSessions()
        s.opened("en")
        s.opened("en")
        s.opened("de")
        s.closed("en")
        assertEquals("another text field still uses English", setOf("en", "de"), s.languages)
        s.closed("en")
        assertEquals(setOf("de"), s.languages)
        s.closed("de")
        s.closed("de")
        assertTrue(s.languages.isEmpty())
    }
}
