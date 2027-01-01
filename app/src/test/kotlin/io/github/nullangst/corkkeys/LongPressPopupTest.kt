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

class LongPressPopupTest {
    private val frames = listOf(
        Frame(1080, 2400, 2.75f),
        Frame(2400, 1080, 2.75f, insetLeft = 110, insetRight = 132, insetBottom = 66),
    )

    private val layouts = listOf("en", "de", "es").flatMap {
        listOf(Letters.build(Letters.data(it), false), Letters.build(Letters.data(it), true), LayoutSymbols.page1(it), LayoutSymbols.page2(it))
    }

    /** Every key with a popup, on every layout and screen shape, with and without shift. */
    private fun forEveryPopup(check: (what: String, list: List<String>, k: PlacedKey, width: Float) -> Unit) {
        for (f in frames) for (l in layouts) {
            val plan = Geometry.plan(l, f, KeyHeight.NORMAL, Mode.DOCKED)
            for (k in plan.keys) {
                if (k.key.popup.isEmpty() || k.key.longPressSettings) continue
                val lists = listOf(k.key.popup, Key.shiftPopup(k.key.popup)).distinct()
                for (list in lists) check("${l.id} ${f.windowWidth}x${f.windowHeight} '${k.key.label}' $list", list, k, plan.width)
            }
        }
    }

    @Test
    fun releasingWithoutSlidingTypesTheFirstEntry() {
        forEveryPopup { what, list, k, width ->
            // Anywhere on the key, with the jitter a held finger has.
            for (fx in listOf(0.2f, 0.5f, 0.8f)) {
                val x = k.box.left + k.box.width * fx
                val y = k.box.cy
                val p = LongPressPopup()
                p.show(list, k.box, width, x)
                p.select(x + k.box.width * 0.1f, y + k.box.height * 0.2f)
                p.select(x - k.box.width * 0.1f, y - k.box.height * 0.3f)
                p.select(x, y)
                assertEquals(what, list[0], p.text)
            }
        }
    }

    @Test
    fun theLetterKeysLongPressStartsWithItsSymbol() {
        for (lang in listOf("en", "de", "es")) {
            val l = Letters.build(Letters.data(lang), false)
            for (r in 0..2) for (k in l.rows[r]) {
                val symbol = k.corner ?: continue
                assertEquals("$lang '${k.label}'", symbol, k.popup[0])
            }
        }
        val a = Letters.build(Letters.data("en"), false).rows[1][0]
        assertEquals("@", a.popup[0])
    }

    @Test
    fun theFirstEntrySitsAboveTheKeyWhenItFits() {
        val f = frames[0]
        val plan = Geometry.plan(Letters.build(Letters.data("en"), false), f, KeyHeight.NORMAL, Mode.DOCKED)
        for (label in listOf("a", "e", "o", "u", "i")) {
            val k = plan.keys.first { it.key.label == label }
            val p = LongPressPopup()
            p.show(k.key.popup, k.box, plan.width, k.box.cx)
            // Keys on the right run leftwards from the key instead of being pushed off it.
            assertEquals(label, k.box.cx > plan.width / 2f && k.key.popup.size > 3, p.reversed)
        }
    }

    @Test
    fun slidingOneCellPicksTheNextEntry() {
        forEveryPopup { what, list, k, width ->
            if (list.size < 2) return@forEveryPopup
            val p = LongPressPopup()
            val x = k.box.cx
            p.show(list, k.box, width, x)
            val cell = k.box.width.coerceAtMost(k.box.height * 1.1f).coerceAtLeast(k.box.height * 0.7f)
            val dir = if (p.reversed) -1f else 1f
            assertTrue(what, p.select(x + dir * cell, k.box.cy))
            assertEquals(what, list[1], p.text)
            // Back again, and past the first entry, stays on the first.
            p.select(x - dir * cell * 3f, k.box.cy)
            assertEquals(what, list[0], p.text)
        }
    }

    @Test
    fun aSecondRowIsReachedBySlidingUp() {
        forEveryPopup { what, list, k, width ->
            if (list.size <= LongPressPopup.MAX_PER_ROW) return@forEveryPopup
            val p = LongPressPopup()
            val x = k.box.cx
            p.show(list, k.box, width, x)
            val rowH = k.box.height * 1.05f
            // The first row sits right above the key: sliding into it still picks from it.
            p.select(x, k.box.top - rowH * 0.5f)
            assertEquals(what, list[0], p.text)
            p.select(x, k.box.top - rowH * 1.5f)
            assertEquals(what, list[LongPressPopup.MAX_PER_ROW], p.text)
        }
    }

    @Test
    fun hiddenPopupIgnoresTheFinger() {
        val p = LongPressPopup()
        assertFalse(p.select(10f, 10f))
        p.show(listOf("@", "à"), Box(0f, 100f, 100f, 200f), 1000f, 50f)
        p.hide()
        assertFalse(p.showing)
        assertFalse(p.select(150f, 150f))
    }
}
