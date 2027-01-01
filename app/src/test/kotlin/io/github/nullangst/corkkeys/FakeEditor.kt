/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy

/**
 * An app's text field for the tests: text, cursor and composing region, changed the way Android's
 * own text fields do it. A proxy, so a new Android version adding a method doesn't break it.
 */
class FakeEditor(start: String = "") {
    val text = StringBuilder(start)
    var selStart = start.length
    var selEnd = start.length
    var compStart = -1
    var compEnd = -1

    /** Key events that arrived (arrows and such). What a key does to the text is up to the test. */
    var keys = 0

    val composing: String get() = if (compStart < 0) "" else text.substring(compStart, compEnd)

    fun select(from: Int, to: Int = from) {
        selStart = from
        selEnd = to
    }

    /** The app empties its text by itself. */
    fun clear() {
        text.setLength(0)
        select(0)
        compStart = -1
        compEnd = -1
    }

    /** A character goes without the keyboard having a say. The composing region shrinks with it. */
    fun hardwareBackspace() {
        if (selStart == 0) return
        text.deleteCharAt(selStart - 1)
        select(selStart - 1)
        if (compEnd > selStart) compEnd = selStart
        if (compStart >= compEnd) {
            compStart = -1
            compEnd = -1
        }
    }

    /** Text goes in place of the composing text, or of the selection when there is none. */
    fun put(s: String, compose: Boolean = false) {
        val from = if (compStart >= 0) compStart else selStart
        val to = if (compStart >= 0) compEnd else selEnd
        text.replace(from, to, s)
        select(from + s.length)
        val on = compose && s.isNotEmpty()
        compStart = if (on) from else -1
        compEnd = if (on) from + s.length else -1
    }

    val connection = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(InputConnection::class.java)) { _, m, args ->
        when (m.name) {
            "getTextBeforeCursor" -> text.substring(maxOf(0, selStart - args[0] as Int), selStart)
            "getTextAfterCursor" -> text.substring(selEnd, minOf(text.length, selEnd + args[0] as Int))
            "getSelectedText" -> text.substring(selStart, selEnd).ifEmpty { null }
            "commitText" -> {
                put(args[0].toString())
                true
            }
            "setComposingText" -> {
                put(args[0].toString(), compose = true)
                true
            }
            "setComposingRegion" -> {
                compStart = args[0] as Int
                compEnd = args[1] as Int
                true
            }
            "finishComposingText" -> {
                compStart = -1
                compEnd = -1
                true
            }
            "deleteSurroundingText" -> {
                val n = minOf(args[0] as Int, selStart)
                text.delete(selStart - n, selStart)
                select(selStart - n, selEnd - n)
                true
            }
            "setSelection" -> {
                select(args[0] as Int, args[1] as Int)
                true
            }
            "sendKeyEvent" -> {
                keys++
                true
            }
            "beginBatchEdit", "endBatchEdit" -> true
            else -> error("the composer called ${m.name}, which the fake doesn't know")
        }
    } as InputConnection
}
