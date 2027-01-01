/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.inputmethod.InputConnection

/**
 * The Paste button, and the only file allowed to touch the clipboard (CI checks that).
 *
 * A press first asks the app to paste, the same as the app's own Paste menu item, so the
 * keyboard never sees the text. Only when the app says it can't (terminals, mostly) does this
 * read the clipboard, once, on that press, and type what is there. Nothing is kept, nothing
 * listens for changes, and nothing checks whether anything is on the clipboard before a press.
 */
object Paste {
    fun paste(ctx: Context, ic: InputConnection?) {
        if (ic == null) return
        if (ic.performContextMenuAction(android.R.id.paste)) return
        try {
            val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
            val clip = cm.primaryClip ?: return
            val text = textOf(clip)
            if (!text.isNullOrEmpty()) ic.commitText(text, 1)
        } catch (_: Exception) {
        }
    }

    /**
     * The text of a copy, or the address of a copied link. Never what a content: or file: address
     * points at: Android's own coerceToText would open it, and the app on the other end could hand
     * over something huge or never answer, with the keyboard waiting on it.
     */
    fun textOf(clip: ClipData): CharSequence? {
        if (clip.itemCount == 0) return null
        val item = clip.getItemAt(0)
        return item.text ?: item.uri?.takeIf { it.scheme == "http" || it.scheme == "https" }?.toString()
    }
}
