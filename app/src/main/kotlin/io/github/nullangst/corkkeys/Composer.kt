/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.InputConnection

/**
 * Everything that changes the app's text goes through here: typed characters, space, enter,
 * backspace, cursor moves and backspace by word, and with suggestions on, the word being typed
 * (the app's composing region), autocorrect and its undo.
 *
 * The keyboard never trusts its own copy of the text. Whatever it needs to know (the character
 * before the cursor, where the cursor is) it reads from the app at the moment it needs it, and
 * the cursor position is taken from the app's own updates every time it moves.
 */
class Composer(private val host: Host, private val clock: () -> Long = { SystemClock.uptimeMillis() }) {
    /** What the composer needs from the keyboard around it. A small fake in the tests. */
    interface Host {
        /** The app's text, or null when no field is open. */
        fun connection(): InputConnection?
        val field: FieldInfo

        /** The double-space period setting. */
        val doubleSpace: Boolean

        /** Suggestions are on and allowed here, so the word being typed is tracked. */
        fun composing(): Boolean
        fun autocorrectOn(): Boolean

        /** What goes in instead of [typed], or null. [name]: it was given a capital by hand, mid-sentence. */
        fun autocorrection(typed: String, name: Boolean): String?

        /** The word being typed changed: its suggestions need working out again. */
        fun wordChanged()

        /** A word went in exactly as tapped out. */
        fun learn(word: String)

        /** A word was meant: typed in full, swiped and kept, or picked. */
        fun used(word: String)
    }

    private val ic: InputConnection? get() = host.connection()

    /** Where the app says the cursor is. -1 when it hasn't said. */
    var selStart = -1
        private set
    var selEnd = -1
        private set

    private var lastSpace = -1L

    /** The keyboard put a space after a word on its own: a picked suggestion or a swiped word. */
    var autoSpaced = false

    /** A backspace slide: the text before it, and the selection it started from. */
    private var slideBefore: CharSequence? = null
    private var slideStart = -1
    private var slideEnd = -1
    private var slideWords = 0

    /** The word being typed, underlined in the app. Empty when there is none. */
    val word = StringBuilder()

    /** Every letter of [word] came from a key tap: what learning counts as "typed in full". */
    private var tapped = true

    /** Caps lock was on when the word started, so suggestions come in capitals too. */
    private var capsLock = false

    private class Correction(val typed: String, val replacement: String, val separator: String)

    /** The last autocorrect, while backspace can still undo it. */
    private var lastCorrection: Correction? = null

    /** Words whose autocorrect was undone in this field. They aren't corrected again, and go when it closes. */
    private val undone = HashSet<String>()

    /** The word as it already stood in the app when the cursor landed on it. Not typed here, so not corrected. */
    private var found: String? = null

    /** What [word] sits against: a word of its own, or a piece of an address, a path, a compound. */
    private var place = WordContext.Place.WORD

    /** [word] got its capital by hand in the middle of a sentence: most likely a name. */
    var name = false
        private set

    private var lastEditAt = 0L

    /** [word] is a swiped word, still swappable for one of its alternatives. */
    var swiped = false
        private set

    /**
     * A field opens. [restarting]: the same field again, which some apps do on every letter. A
     * word being typed there is still being typed, not one that was found.
     */
    fun start(initialSelStart: Int, initialSelEnd: Int, restarting: Boolean = false) {
        val same = if (restarting) word.toString() else ""
        val wasTapped = tapped
        val wasCapsLock = capsLock
        val wasFound = found
        selStart = initialSelStart
        selEnd = initialSelEnd
        lastSpace = -1
        autoSpaced = false
        slideBefore = null
        clearWord()
        lastCorrection = null
        if (!restarting) undone.clear()
        swiped = false
        resync()
        if (same.isNotEmpty() && word.toString() == same) {
            tapped = wasTapped
            capsLock = wasCapsLock
            found = wasFound
        }
    }

    private fun clearWord() {
        word.setLength(0)
        tapped = true
        found = null
        place = WordContext.Place.WORD
        name = false
    }

    /** The field is closing: whatever is being typed stays as it is. */
    fun finish() {
        swiped = false
        undone.clear()
        slideBefore = null
        if (word.isNotEmpty()) {
            ic?.finishComposingText()
            clearWord()
        }
    }

    /**
     * The app moved the cursor or changed the selection, whoever did it. Updates that follow
     * our own edits are ours; anything else is the user moving the cursor, which ends the word
     * being typed and starts over from what the app now has around the cursor.
     */
    fun onSelection(newStart: Int, newEnd: Int, candStart: Int, candEnd: Int) {
        val moved = newStart != selStart || newEnd != selEnd
        selStart = newStart
        selEnd = newEnd
        if (!moved || slideBefore != null) return
        // Still at the end of the word being typed: a slow app catching up with our own typing.
        if (word.isNotEmpty() && newStart == newEnd && candStart >= 0 && candEnd == newEnd && candEnd - candStart == word.length) return
        val left = word.isNotEmpty() && (leftWord(newStart, newEnd, candStart, candEnd) || wordGone())
        if (!left && clock() - lastEditAt < OWN_EDIT_MS) return
        autoSpaced = false
        lastSpace = -1
        lastCorrection = null
        swiped = false
        if (word.isNotEmpty()) {
            ic?.finishComposingText()
            clearWord()
        }
        resync()
        host.wordChanged()
    }

    /**
     * Whether the word being typed is no longer in the app: a chat clears its box when you press send,
     * however soon after the last letter. Without this the next letter would bring the whole word
     * back. The app answers with every edit of ours already in, so a slow one is not mistaken for it.
     */
    private fun wordGone(): Boolean {
        val before = ic?.getTextBeforeCursor(word.length, 0) ?: return false
        return before.toString() != word.toString()
    }

    private fun edit(block: (InputConnection) -> Unit) {
        val c = ic ?: return
        lastEditAt = clock()
        block(c)
    }

    /** How many chars the last user-visible character of [text] takes, by Unicode's rules. */
    private fun lastGrapheme(text: CharSequence): Int {
        val s = text.toString()
        return try {
            val it = android.icu.text.BreakIterator.getCharacterInstance()
            it.setText(s)
            val start = it.preceding(s.length)
            if (start == android.icu.text.BreakIterator.DONE) 1 else (s.length - start).coerceAtLeast(1)
        } catch (_: Exception) {
            if (s.length >= 2 && Character.isSurrogatePair(s[s.length - 2], s[s.length - 1])) 2 else 1
        }
    }

    private fun isWordStart(c: Char) = c.isLetter()
    private fun isWordChar(c: Char) = c.isLetter() || c == '\'' || c == '’'

    /**
     * With suggestions on and the cursor just after a word (not in the middle of one), that word
     * becomes the word being typed again, so its suggestions show. Read fresh from the app.
     */
    private fun resync() {
        if (!host.composing() || word.isNotEmpty()) return
        val c = ic ?: return
        if (selStart < 0 || selStart != selEnd) return
        val after = c.getTextAfterCursor(1, 0)
        if (!after.isNullOrEmpty() && isWordChar(after[0])) return
        val before = c.getTextBeforeCursor(RESYNC_CHARS, 0) ?: return
        var i = before.length
        while (i > 0 && isWordChar(before[i - 1])) i--
        while (i < before.length && !isWordStart(before[i])) i++
        val w = before.substring(i)
        if (w.isEmpty() || w.length > RESYNC_CHARS - 1) return
        if (!placeAfter(before.subSequence(0, i))) return
        edit { it.setComposingRegion(selEnd - w.length, selEnd) }
        word.append(w)
        name = name && w[0].isUpperCase()
        tapped = false
        capsLock = false
        found = w
    }

    /**
     * Works out what a word starting after [before] belongs to. False when it is no word at all: the
     * letters of "15th" go straight into the app, with nothing suggested for them.
     */
    private fun placeAfter(before: CharSequence?): Boolean {
        place = WordContext.of(before)
        name = WordContext.midSentence(before)
        return place != WordContext.Place.AFTER_DIGIT
    }

    /**
     * Whether autocorrect may touch [typed]. Not after you undid a correction to it, not when it was
     * already in the text and the cursor only landed on it (that one you didn't type), and not when
     * it is a piece of an address, a path or a handle.
     */
    fun mayCorrect(typed: String): Boolean = typed !in undone && typed != found && when (place) {
        WordContext.Place.WORD -> true
        WordContext.Place.HYPHENATED -> typed.length >= WordContext.MIN_HALF
        else -> false
    }

    /**
     * Ends the word being typed as it stands, before something other than typing changes the text
     * or moves the cursor: an arrow, a paste, a cut. Otherwise the next letter would replace the
     * old word instead of going in where the cursor is now.
     */
    fun settle() {
        finishWord(false)
        autoSpaced = false
        lastSpace = -1
        lastCorrection = null
    }

    /**
     * Ends the word being typed. With [autocorrect], the corrector may swap it first; returns the
     * replacement when it did. A word that goes in exactly as tapped counts toward learning.
     */
    private fun finishWord(autocorrect: Boolean): String? {
        if (word.isEmpty()) return null
        val typed = word.toString()
        var out = typed
        if (autocorrect && mayCorrect(typed) && host.autocorrectOn()) {
            host.autocorrection(typed, name)?.let { out = Chars.applyCase(typed, it, capsLock) }
        }
        edit { c ->
            if (out != typed) c.commitText(out, 1) else c.finishComposingText()
        }
        // A piece of an address or a handle is not a word of yours: neither learned nor counted.
        val own = out == typed && place != WordContext.Place.ATTACHED
        if (own && tapped) host.learn(typed)
        // Typed in full or swiped and kept: a word you meant. An autocorrected one doesn't count.
        if (own && (tapped || swiped)) host.used(typed)
        clearWord()
        swiped = false
        host.wordChanged()
        return if (out != typed) out else null
    }

    /**
     * A swiped word goes in, with a space before it unless the cursor is at the start or after
     * an opening bracket or quote. It stays the app's composing text, so an alternative from the
     * strip can swap in and backspace can take it all back.
     */
    fun swipe(w: String) {
        finishWord(false)
        lastCorrection = null
        lastSpace = -1
        autoSpaced = false
        edit { c ->
            c.beginBatchEdit()
            if (Punctuation.spaceBeforeSwipe(c.getTextBeforeCursor(1, 0))) c.commitText(" ", 1)
            c.setComposingText(w, 1)
            c.endBatchEdit()
        }
        word.setLength(0)
        word.append(w)
        tapped = false
        swiped = true
    }

    /** Swaps the swiped word for one of its alternatives. */
    fun swapSwiped(w: String) {
        if (!swiped) return
        edit { it.setComposingText(w, 1) }
        word.setLength(0)
        word.append(w)
    }

    /** Picks a word from the strip in place of the word being typed. [slot] 0 is the word as typed. */
    fun pick(choice: String, slot: Int) {
        val typed = word.toString()
        val out = if (typed.isEmpty()) choice else Chars.applyCase(typed, choice, capsLock)
        val own = place != WordContext.Place.ATTACHED
        val learn = own && slot == 0 && tapped && typed.isNotEmpty()
        lastCorrection = null
        lastSpace = -1
        clearWord()
        edit { c ->
            c.beginBatchEdit()
            c.commitText(out, 1)
            val after = c.getTextAfterCursor(1, 0)
            autoSpaced = Punctuation.spaceAfterPick(after)
            if (autoSpaced) c.commitText(" ", 1)
            c.endBatchEdit()
        }
        if (learn) host.learn(typed)
        if (own) host.used(out)
        host.wordChanged()
    }

    /** A key's text, or a pick from a long-press popup. */
    fun text(s: String, shiftLocked: Boolean = false) {
        if (s == "\n") {
            enter()
            return
        }
        val one = if (s.length == 1) s[0] else '\u0000'
        // After a swipe, letters carry on the swiped word while suggestions are on; anything else ends it.
        if (swiped) {
            swiped = false
            if (!host.composing() || !isWordChar(one)) finishWord(false)
        }
        if (one.isLetterOrDigit() || one == '/') restoreAddress()
        if (host.composing() && (word.isNotEmpty() && isWordChar(one) || isWordStart(one) && placeAfter(ic?.getTextBeforeCursor(CONTEXT_CHARS, 0)))) {
            if (word.isEmpty()) {
                capsLock = shiftLocked
                name = name && one.isUpperCase() && !shiftLocked
            }
            lastCorrection = null
            autoSpaced = false
            lastSpace = -1
            word.append(s)
            edit { it.setComposingText(word, 1) }
            host.wordChanged()
            return
        }
        // Punctuation ends the word, and may autocorrect it first.
        val typed = word.toString()
        val corrected = finishWord(Punctuation.pullsBack(one) || one == '"')
        val pull = autoSpaced && s.length == 1 && Punctuation.pullsBack(one)
        autoSpaced = false
        lastSpace = -1
        lastCorrection = null
        edit { c ->
            if (pull) {
                val b = c.getTextBeforeCursor(1, 0)
                if (b != null && b.length == 1 && b[0] == ' ') c.deleteSurroundingText(1, 0)
            }
            c.commitText(s, 1)
        }
        if (corrected != null) lastCorrection = Correction(typed, corrected, s)
    }

    /**
     * "github." was made "GitHub." as if the sentence ended there, and now a letter follows with no
     * space: it is a web address or a file name after all. Puts back what was typed.
     */
    private fun restoreAddress() {
        val lc = lastCorrection ?: return
        if (lc.separator != "." && lc.separator != ":") return
        val c = ic ?: return
        val done = lc.replacement + lc.separator
        if (c.getTextBeforeCursor(done.length, 0)?.toString() != done) return
        edit {
            it.beginBatchEdit()
            it.deleteSurroundingText(done.length, 0)
            it.commitText(lc.typed + lc.separator, 1)
            it.endBatchEdit()
        }
    }

    fun space(now: Long) {
        // A space the keyboard already added counts as this tap, so a second tap can still make ". ".
        if (autoSpaced) {
            autoSpaced = false
            lastSpace = now
            return
        }
        val typed = word.toString()
        val corrected = finishWord(!swiped)
        lastCorrection = null
        edit { c ->
            val before = c.getTextBeforeCursor(2, 0)
            val since = if (lastSpace < 0) -1 else now - lastSpace
            if (Punctuation.doubleSpace(before, since, host.field, host.doubleSpace)) {
                c.beginBatchEdit()
                c.deleteSurroundingText(1, 0)
                c.commitText(". ", 1)
                c.endBatchEdit()
                lastSpace = -1
            } else {
                c.commitText(" ", 1)
                lastSpace = now
            }
        }
        if (corrected != null) lastCorrection = Correction(typed, corrected, " ")
    }

    fun enter() {
        val f = host.field
        val typed = word.toString()
        // A new line ends a word like a space does. Send and search don't correct it first: the text
        // would be gone before you saw what changed.
        val corrected = finishWord(f.enter == Enter.NEWLINE && !swiped)
        autoSpaced = false
        lastSpace = -1
        lastCorrection = null
        if (f.enter != Enter.NEWLINE) {
            edit { it.performEditorAction(f.action) }
            return
        }
        key(KeyEvent.KEYCODE_ENTER)
        if (corrected != null) lastCorrection = Correction(typed, corrected, "\n")
    }

    fun backspace() {
        autoSpaced = false
        lastSpace = -1
        val c = ic ?: return
        // Straight after a swipe, backspace removes the whole swiped word.
        if (swiped && word.isNotEmpty()) {
            swiped = false
            clearWord()
            edit {
                it.setComposingText("", 1)
                it.finishComposingText()
            }
            host.wordChanged()
            return
        }
        // Straight after an autocorrect: put the typed word back, and leave it alone from now on.
        // It's the word being typed again, so letters added to it carry it on.
        lastCorrection?.let { lc ->
            lastCorrection = null
            val n = lc.replacement.length + lc.separator.length
            if (c.getTextBeforeCursor(n, 0)?.toString() == lc.replacement + lc.separator) {
                edit {
                    it.beginBatchEdit()
                    it.deleteSurroundingText(n, 0)
                    it.setComposingText(lc.typed, 1)
                    it.endBatchEdit()
                }
                clearWord()
                word.append(lc.typed)
                tapped = false
                undone += lc.typed
                host.wordChanged()
                return
            }
        }
        if (word.isNotEmpty()) {
            val cut = if (word.length >= 2 && Character.isSurrogatePair(word[word.length - 2], word[word.length - 1])) 2 else 1
            word.setLength(word.length - cut)
            edit { it.setComposingText(word, 1) }
            if (word.isEmpty()) {
                edit { it.finishComposingText() }
                clearWord()
            }
            host.wordChanged()
            return
        }
        if (host.field.raw) {
            key(KeyEvent.KEYCODE_DEL)
            return
        }
        val sel = c.getSelectedText(0)
        if (!sel.isNullOrEmpty()) {
            edit { it.commitText("", 1) }
            return
        }
        val before = c.getTextBeforeCursor(GRAPHEME_CHARS, 0)
        if (before.isNullOrEmpty()) {
            key(KeyEvent.KEYCODE_DEL)
            return
        }
        // One backspace takes one whole character as you see it: a family emoji or a flag is
        // several code points, and taking only the last one leaves junk behind.
        val n = lastGrapheme(before)
        edit { it.deleteSurroundingText(n, 0) }
        // Backspacing into a word brings its suggestions back. The cursor moved left by what went.
        if (selStart >= n && selStart == selEnd) {
            selStart -= n
            selEnd -= n
            resync()
            if (word.isNotEmpty()) host.wordChanged()
        }
    }

    /** Moves the cursor [steps] characters, negative for left. Arrow key events work in every app, terminals too. */
    fun cursor(steps: Int) {
        settle()
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(kotlin.math.abs(steps)) { key(code) }
    }

    /** An arrow, start or end of line from the editing panel. [select] extends the selection. */
    fun move(code: Int, select: Boolean) {
        settle()
        key(code, select)
    }

    /**
     * One key press and release. [shift] holds shift, so arrows extend the selection. The flags are
     * the ones Android's own sendDownUpKeyEvents sets: without them an app takes this for a
     * hardware keyboard, leaves touch mode and may treat enter as "send".
     */
    private fun key(code: Int, shift: Boolean = false) {
        val c = ic ?: return
        val now = clock()
        val meta = if (shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        lastEditAt = now
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            c.sendKeyEvent(KeyEvent(now, now, action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags))
        }
    }

    /**
     * Backspace by word: selects the last [words] words so you see what will go. With text already
     * selected, the words before it join the selection.
     */
    fun selectWords(words: Int) {
        val c = ic ?: return
        if (slideBefore == null) {
            settle()
            slideBefore = c.getTextBeforeCursor(SLIDE_CHARS, 0) ?: ""
            slideStart = minOf(selStart, selEnd)
            slideEnd = maxOf(selStart, selEnd)
        }
        slideWords = words
        if (slideStart < 0) return
        val n = BackspaceSlide.charsFor(slideBefore ?: "", words)
        edit { it.setSelection((slideStart - n).coerceAtLeast(0), slideEnd) }
    }

    /** The finger lifted: delete what the slide selected, or put the selection back if it took no words. */
    fun deleteSelectedWords() {
        val before = slideBefore ?: return
        val n = BackspaceSlide.charsFor(before, slideWords)
        slideBefore = null
        slideWords = 0
        edit { c ->
            when {
                slideStart < 0 && n > 0 -> c.deleteSurroundingText(n, 0)
                slideStart < 0 -> {}
                n > 0 -> {
                    c.setSelection((slideStart - n).coerceAtLeast(0), slideEnd)
                    c.commitText("", 1)
                }
                else -> c.setSelection(slideStart, slideEnd)
            }
        }
    }

    /**
     * Android took the touch away mid-slide (a back gesture, the notification shade): nothing is
     * deleted and the selection goes back to what it was. Forgetting the slide matters most: the
     * next one would otherwise delete at this one's position.
     */
    fun cancelSlide() {
        if (slideBefore == null) return
        slideBefore = null
        slideWords = 0
        if (slideStart >= 0) edit { it.setSelection(slideStart, slideEnd) }
    }

    companion object {
        /** How far back backspace by word looks. */
        const val SLIDE_CHARS = 2000

        /** Cursor updates this soon after an edit of ours are taken as caused by it. */
        const val OWN_EDIT_MS = 500L

        /**
         * Whether the cursor sits somewhere our own typing never puts it. Every edit to the word
         * being typed leaves the cursor at the end of the composing text, so anywhere else is you
         * tapping, however soon after a letter. One character either way is let through, for apps
         * that report the cursor and the composing text one after the other.
         */
        fun leftWord(start: Int, end: Int, candStart: Int, candEnd: Int): Boolean =
            candStart >= 0 && candEnd >= candStart && (start != end || end < candEnd - 1 || end > candEnd + 1)

        /** The longest word picked back up from before the cursor. */
        const val RESYNC_CHARS = 48

        /** How far back a new word looks for what it belongs to. Longer than most web addresses. */
        const val CONTEXT_CHARS = 64

        /** Enough for the longest emoji sequence (a family with skin tones is about 20 chars). */
        const val GRAPHEME_CHARS = 32
    }
}
