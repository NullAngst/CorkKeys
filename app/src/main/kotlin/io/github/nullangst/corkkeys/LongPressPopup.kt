/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.floor

/**
 * The long-press chooser: the key's symbol first, then its accents or variants, in a row above
 * the key. The first entry is picked to start with, so long-press and release types the symbol;
 * slide sideways to pick another. Coordinates are the keyboard view's.
 *
 * The first entry always sits in the row right above the key, at the end nearest the finger:
 * entries run to the right from it, or to the left on keys near the right edge. Long lists go on
 * in a second row above the first. The pick follows how far the finger has moved since the popup
 * opened, one cell per cell width, so a finger that doesn't slide always gets the first entry,
 * even where the popup had to shift sideways to fit on screen.
 */
class LongPressPopup {
    var options: List<String> = emptyList()
        private set
    var selected = 0
        private set
    private var left = 0f
    private var top = 0f
    private var cell = 0f
    private var cellH = 0f
    private var cols = 0
    private var rows = 0

    /** Entries run right to left, so the first one is on the right. */
    var reversed = false
        private set

    /** The top of the key the popup opened over: the bottom of its first row. */
    private var keyTop = 0f

    /** Where the finger was when the popup opened. */
    private var originX = 0f

    /** Icons drawn in place of text, for entries that are actions (the comma's settings and emoji). */
    var icons: Map<String, Drawable> = emptyMap()

    val showing: Boolean get() = options.isNotEmpty()
    val text: String? get() = options.getOrNull(selected)

    /**
     * Opens over [anchor], with the finger at [fingerX]. [width] is the view's width: the popup
     * stays inside it.
     */
    fun show(list: List<String>, anchor: Box, width: Float, fingerX: Float = anchor.cx) {
        options = list
        selected = 0
        if (list.isEmpty()) return
        cell = anchor.width.coerceAtMost(anchor.height * 1.1f).coerceAtLeast(anchor.height * 0.7f)
        cellH = anchor.height * 1.05f
        cols = list.size.coerceAtMost(MAX_PER_ROW)
        rows = (list.size + MAX_PER_ROW - 1) / MAX_PER_ROW
        val total = cols * cell
        val rightward = anchor.cx - cell / 2f
        val leftward = anchor.cx + cell / 2f - total
        // Run right from the key unless that falls off the right edge and running left fits better.
        val overRight = rightward + total - width
        val overLeft = -leftward
        reversed = overRight > 0f && overLeft < overRight
        val ideal = if (reversed) leftward else rightward
        left = ideal.coerceAtMost(width - total).coerceAtLeast(0f)
        keyTop = anchor.top
        top = keyTop - cellH * rows
        originX = fingerX
    }

    fun hide() {
        options = emptyList()
    }

    /** The column on screen, left to right, of entry [i]. */
    private fun columnOf(i: Int): Int {
        val slot = i % MAX_PER_ROW
        return if (reversed) cols - 1 - slot else slot
    }

    /** Row 0 sits right above the key; later rows stack above it. */
    private fun rowOf(i: Int): Int = i / MAX_PER_ROW

    /** Follows the finger. Returns true when the pick changed. */
    fun select(x: Float, y: Float): Boolean {
        if (!showing) return false
        // Sideways: whole cells moved since the popup opened, counted from the first entry's column.
        val moved = floor((x - originX) / cell + 0.5f).toInt()
        val col = (columnOf(0) + moved).coerceIn(0, cols - 1)
        // Up: the finger still on the key, or in the first row, picks from the first row.
        val row = floor((keyTop - y) / cellH).toInt().coerceIn(0, rows - 1)
        val slot = if (reversed) cols - 1 - col else col
        val i = (row * MAX_PER_ROW + slot).coerceIn(0, options.size - 1)
        if (i == selected) return false
        selected = i
        return true
    }

    fun draw(c: Canvas, dx: Float, dy: Float, pal: Palette, density: Float, bg: Paint, label: Paint) {
        if (!showing) return
        val frame = RectF(dx + left, dy + top, dx + left + cols * cell, dy + top + rows * cellH)
        val radius = 10f * density
        bg.color = pal.surface
        c.drawRoundRect(frame, radius, radius, bg)
        bg.color = pal.line
        bg.style = Paint.Style.STROKE
        bg.strokeWidth = density
        c.drawRoundRect(frame, radius, radius, bg)
        bg.style = Paint.Style.FILL
        label.textAlign = Paint.Align.CENTER
        label.textSize = cellH * 0.42f
        val r = RectF()
        options.forEachIndexed { i, s ->
            val l = frame.left + columnOf(i) * cell
            val t = dy + keyTop - (rowOf(i) + 1) * cellH
            r.set(l, t, l + cell, t + cellH)
            if (i == selected) {
                bg.color = pal.accent
                c.drawRoundRect(r, radius * 0.8f, radius * 0.8f, bg)
            }
            label.color = if (i == selected) pal.onAccent else pal.text
            val ic = icons[s]
            if (ic != null) {
                val half = (cellH * 0.24f).toInt()
                val cx = r.centerX().toInt()
                val cy = r.centerY().toInt()
                ic.setBounds(cx - half, cy - half, cx + half, cy + half)
                ic.setTint(label.color)
                ic.draw(c)
            } else {
                c.drawText(s, r.centerX(), r.centerY() - (label.descent() + label.ascent()) / 2f, label)
            }
        }
    }

    companion object {
        const val MAX_PER_ROW = 8
    }
}
