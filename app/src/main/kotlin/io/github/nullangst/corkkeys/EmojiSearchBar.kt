/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Emoji search. It sits where the strip was, in two rows: the emoji found, and the search
 * itself with a back arrow. The letter keys stay below and type into the search, not the app.
 * With nothing typed yet, the row shows recently used emoji.
 */
@SuppressLint("ViewConstructor")
class EmojiSearchBar(ctx: Context, private val host: Host) : LinearLayout(ctx) {
    interface Host {
        fun searchPicked(emoji: String)
        fun searchClose()
        fun buttonFeedback(v: View)
    }

    private val d = resources.displayMetrics.density
    private val results = LinearLayout(ctx).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val scroll = HorizontalScrollView(ctx).apply {
        isHorizontalScrollBarEnabled = false
        addView(results, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
    private val empty = TextView(ctx).apply {
        textSize = 14f
        gravity = Gravity.CENTER_VERTICAL
        setPadding((16 * d).toInt(), 0, (16 * d).toInt(), 0)
    }
    private val bar = LinearLayout(ctx).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val back = ImageView(ctx).apply {
        setImageResource(R.drawable.ic_arrow_back)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = context.getString(R.string.emoji_search_back)
        isClickable = true
        isFocusable = true
        setOnClickListener {
            host.buttonFeedback(it)
            host.searchClose()
        }
    }
    private val icon = ImageView(ctx).apply {
        setImageResource(R.drawable.ic_search)
        scaleType = ImageView.ScaleType.CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val query = TextView(ctx).apply {
        textSize = 16f
        isSingleLine = true
        gravity = Gravity.CENTER_VERTICAL
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private var pal: Palette = Themes.light
    private var rowHeight = (SuggestionStrip.HEIGHT_DP * d).toInt()
    private var lastQuery = ""
    private var lastFound: List<String> = emptyList()
    private var names: (String) -> String = { it }

    init {
        orientation = VERTICAL
        val side = (SuggestionStrip.BUTTON_DP * d).toInt()
        bar.addView(back, LayoutParams(side, ViewGroup.LayoutParams.MATCH_PARENT))
        bar.addView(icon, LayoutParams((32 * d).toInt(), ViewGroup.LayoutParams.MATCH_PARENT))
        bar.addView(query, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(scroll, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight))
        addView(empty, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight))
        addView(bar, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight))
        empty.visibility = GONE
    }

    /** Both rows match the strip's height, which is shorter in landscape. */
    fun setRowHeight(h: Int) {
        if (h == rowHeight) return
        rowHeight = h
        for (v in listOf(scroll, empty, bar)) {
            val lp = v.layoutParams
            lp.height = h
            v.layoutParams = lp
        }
    }

    fun applyPalette(p: Palette) {
        pal = p
        setBackgroundColor(p.keyboardBg)
        back.imageTintList = ColorStateList.valueOf(p.text)
        icon.imageTintList = ColorStateList.valueOf(p.textDim)
        empty.setTextColor(p.textDim)
        show(lastQuery, lastFound, names)
    }

    /** Shows what has been typed, with a caret, and the emoji it found. */
    fun show(q: String, found: List<String>, nameOf: (String) -> String) {
        lastQuery = q
        lastFound = found
        names = nameOf
        val s = SpannableStringBuilder()
        if (q.isEmpty()) {
            s.append(context.getString(R.string.emoji_search_hint))
            s.setSpan(ForegroundColorSpan(pal.textDim), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        } else {
            s.append(q)
            s.setSpan(ForegroundColorSpan(pal.text), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val at = s.length
            s.append("|")
            s.setSpan(ForegroundColorSpan(pal.accent), at, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        query.text = s
        query.contentDescription = if (q.isEmpty()) context.getString(R.string.emoji_search_hint) else q
        results.removeAllViews()
        val cell = (CELL_DP * d).toInt()
        for (e in found) {
            results.addView(TextView(context).apply {
                text = e
                textSize = 24f
                gravity = Gravity.CENTER
                contentDescription = nameOf(e)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    host.buttonFeedback(it)
                    host.searchPicked(e)
                }
            }, LayoutParams(cell, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        scroll.scrollTo(0, 0)
        val none = found.isEmpty() && q.isNotBlank()
        empty.text = if (none) context.getString(R.string.emoji_search_none) else ""
        empty.visibility = if (none) VISIBLE else GONE
        scroll.visibility = if (none) GONE else VISIBLE
    }

    companion object {
        private const val CELL_DP = 48f
    }
}
