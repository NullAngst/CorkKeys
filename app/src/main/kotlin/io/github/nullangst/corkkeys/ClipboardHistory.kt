/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.Base64

/** One copied piece of text. [time] is wall-clock milliseconds, so expiry survives a restart. */
class Clip(val text: String, val time: Long, var pinned: Boolean = false)

/**
 * The history itself, newest first. Every copy is kept in memory for an hour, or until pinned;
 * pinned clips stay until deleted. [toSave] picks what goes to encrypted storage: every pinned
 * clip and the newest [keep] unpinned ones. Pure, so it is tested off the phone.
 */
class ClipList(var keep: Int) {
    val items = ArrayList<Clip>()

    /** Adds a copy. The same text copied again moves to the top instead of appearing twice. */
    fun add(text: String, now: Long): Boolean {
        if (text.isBlank() || text.length > MAX_LENGTH) return false
        expire(now)
        val old = items.firstOrNull { it.text == text }
        if (old != null) items.remove(old)
        items.add(0, Clip(text, now, old?.pinned == true))
        // A hard cap on memory, oldest unpinned first.
        while (items.count { !it.pinned } > MAX_IN_MEMORY) {
            items.removeAt(items.indexOfLast { !it.pinned })
        }
        return true
    }

    /** Drops unpinned clips older than [EXPIRY_MS]. Returns true when anything went. */
    fun expire(now: Long): Boolean = items.removeAll { !it.pinned && now - it.time > EXPIRY_MS }

    /** When the next unpinned clip's hour is up, or null with none left. */
    fun nextExpiry(): Long? = items.filter { !it.pinned }.minOfOrNull { it.time }?.plus(EXPIRY_MS)

    /** What the panel shows: pinned clips first, then the rest, newest first in each. */
    fun shown(now: Long): List<Clip> {
        expire(now)
        return items.filter { it.pinned } + items.filter { !it.pinned }
    }

    /** Pinning one whose hour ran out while the panel showed it brings it back. */
    fun pin(clip: Clip, on: Boolean) {
        clip.pinned = on
        if (on && clip !in items) items.add(0, clip)
    }

    fun delete(clip: Clip) {
        items.remove(clip)
    }

    /** Clear clears the unpinned clips; pinned ones go one at a time, on purpose. */
    fun clearUnpinned() {
        items.removeAll { !it.pinned }
    }

    fun toSave(): List<Clip> = items.filter { it.pinned } + items.filter { !it.pinned }.take(keep)

    companion object {
        /** Gboard's default: unpinned clips go after an hour. */
        const val EXPIRY_MS = 60L * 60L * 1000L
        const val MAX_IN_MEMORY = 200

        /** Longer copies are not kept: a few whole log files would fill the keyboard's memory. */
        const val MAX_LENGTH = 100_000

        /** One clip per line: pinned flag, time, then the text in base64 so newlines survive. */
        fun encode(clips: List<Clip>): String = clips.joinToString("\n") {
            (if (it.pinned) "p" else "-") + "\t" + it.time + "\t" +
                Base64.getEncoder().encodeToString(it.text.toByteArray(Charsets.UTF_8))
        }

        fun decode(s: String): List<Clip> = s.lineSequence().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 3) return@mapNotNull null
            val time = parts[1].toLongOrNull() ?: return@mapNotNull null
            val text = try {
                String(Base64.getDecoder().decode(parts[2]), Charsets.UTF_8)
            } catch (_: IllegalArgumentException) {
                return@mapNotNull null
            }
            Clip(text, time, parts[0] == "p")
        }.toList()
    }
}

/**
 * Clipboard history: off until switched on on the Privacy page. While on, every copy anywhere
 * is kept in memory for an hour, and the newest few (as many as the setting says) plus every
 * pinned clip are saved encrypted, so they survive a restart. Copies an app marks sensitive
 * (password managers do) are never recorded, and neither is anything copied while incognito.
 *
 * Android lets only the active keyboard read the clipboard while another app is in front, which
 * is what makes this possible. This file and Paste.kt are the only ones allowed to touch the
 * clipboard (CI checks that).
 */
class ClipboardHistory private constructor(ctx: Context) {
    private val app = ctx.applicationContext ?: ctx
    private val prefs = Prefs.open(app)
    private val store = ClipStore(app, FILE)
    val list = ClipList(prefs.clipKeep)
    private var loaded = false

    /** The last save failed (the phone was locked), so the file is behind. */
    private var unsaved = false
    private var listening: ClipboardManager? = null
    private val main = Handler(Looper.getMainLooper())
    private val expiryDue = Runnable { tidy() }

    /** Asked on every copy: is the keyboard incognito right now? */
    var incognito: () -> Boolean = { prefs.incognito }

    /** Called when the list changes, so an open panel can redraw. */
    var changed: (() -> Unit)? = null

    private val listener = ClipboardManager.OnPrimaryClipChangedListener { onCopy() }

    /**
     * Starts or stops listening to match the switch. Runs every time the keyboard opens, so clips
     * whose hour ran out while the phone slept go then, from the saved file too.
     */
    fun sync() {
        if (prefs.clipHistory) {
            start()
            tidy()
        } else {
            stop()
        }
    }

    /** The keyboard service is going away: let go of it. */
    fun detach() {
        changed = null
        incognito = { prefs.incognito }
    }

    /** Drops clips whose hour is up, saves that, and comes back when the next one is due. */
    private fun tidy() {
        load()
        if (list.expire(System.currentTimeMillis())) {
            save()
            changed?.invoke()
        } else if (unsaved) {
            save()
        }
        schedule()
    }

    private fun schedule() {
        main.removeCallbacks(expiryDue)
        val due = list.nextExpiry() ?: return
        main.postDelayed(expiryDue, (due - System.currentTimeMillis()).coerceAtLeast(0) + EXPIRY_SLACK_MS)
    }

    private fun start() {
        if (listening != null) return
        val cm = app.getSystemService(ClipboardManager::class.java) ?: return
        cm.addPrimaryClipChangedListener(listener)
        listening = cm
        load()
    }

    private fun stop() {
        listening?.removePrimaryClipChangedListener(listener)
        listening = null
        main.removeCallbacks(expiryDue)
    }

    private fun onCopy() {
        if (!prefs.clipHistory || incognito()) return
        try {
            val cm = listening ?: return
            val clip = cm.primaryClip ?: return
            if (sensitive(clip.description)) return
            val text = Paste.textOf(clip)?.toString() ?: return
            load()
            if (list.add(text, System.currentTimeMillis())) {
                save()
                schedule()
                changed?.invoke()
            }
        } catch (_: Exception) {
        }
    }

    /** Password managers and others mark secrets with EXTRA_IS_SENSITIVE (read by name, so it works before Android 13 too). */
    private fun sensitive(d: ClipDescription?): Boolean =
        d?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true

    /** Reads the saved clips once the phone has been unlocked; until then, memory only. */
    fun load() {
        if (loaded) return
        // Null: locked, or the key can't be used yet. Try again later rather than overwrite the file.
        val saved = store.read() ?: return
        loaded = true
        val now = System.currentTimeMillis()
        for (c in ClipList.decode(saved).asReversed()) {
            if (list.items.none { it.text == c.text }) list.items.add(0, c)
        }
        list.items.sortByDescending { it.time }
        if (list.expire(now)) save()
    }

    fun save() {
        // Until the saved clips have been read, writing would throw them away.
        if (!loaded) load()
        if (!loaded) {
            unsaved = true
            return
        }
        list.keep = prefs.clipKeep
        list.expire(System.currentTimeMillis())
        val keep = list.toSave()
        if (keep.isEmpty()) {
            store.delete()
            unsaved = false
        } else {
            unsaved = !store.write(ClipList.encode(keep))
        }
    }

    fun shown(): List<Clip> {
        load()
        val before = list.items.size
        val out = list.shown(System.currentTimeMillis())
        if (out.size != before) save()
        return out
    }

    fun pin(c: Clip, on: Boolean) {
        list.pin(c, on)
        save()
    }

    fun delete(c: Clip) {
        list.delete(c)
        save()
    }

    fun clearUnpinned() {
        list.clearUnpinned()
        save()
    }

    /** Switching history off forgets everything: memory, the saved file, pins included. */
    fun wipe() {
        stop()
        list.items.clear()
        store.delete()
        unsaved = false
    }

    companion object {
        const val FILE = "clips.bin"

        /** Checked just after an hour is up, not on the dot, so the clip has really run out by then. */
        private const val EXPIRY_SLACK_MS = 1000L

        @Volatile
        private var shared: ClipboardHistory? = null

        fun get(ctx: Context): ClipboardHistory = shared ?: synchronized(this) {
            shared ?: ClipboardHistory(ctx).also { shared = it }
        }
    }
}
