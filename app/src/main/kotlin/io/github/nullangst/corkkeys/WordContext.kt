/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

/**
 * What the letters about to be typed belong to, going by the text right before them. The "th" of
 * "15th", the "com" of "example.com" and the "rf" of "-rf" aren't words, so autocorrect has no
 * business there. Pure functions on the text before the cursor.
 */
object WordContext {
    enum class Place {
        /** An ordinary word. */
        WORD,

        /** The second half of one, after a hyphen: "well-known". Short halves ("yt-dlp") are left alone. */
        HYPHENATED,

        /** Part of an address, a path, a handle, a hashtag or a command, or typed into the middle of a word. */
        ATTACHED,

        /** Straight after a digit: "15th", "5pm", "20k". Not a word at all. */
        AFTER_DIGIT,
    }

    /** One of these anywhere since the last space makes the whole run an address, a path or code. */
    private const val CODE = "@/\\_~#=&+|^`$%<>:"

    /** What a sentence ends on, and what starts a list entry. */
    private const val SENTENCE_ENDS = ".!?…:•*-–—\n"

    /** Quotes and brackets that open before a word. */
    private const val OPENERS = "\"'“‘„«‹([{¿¡*"

    /** Half a hyphenated word is corrected from this many letters on. */
    const val MIN_HALF = 4

    fun of(before: CharSequence?): Place {
        if (before.isNullOrEmpty()) return Place.WORD
        var start = before.length
        while (start > 0 && !before[start - 1].isWhitespace()) start--
        val run = before.subSequence(start, before.length)
        if (run.isEmpty()) return Place.WORD
        val last = run.last()
        if (run.takeLastWhile { it.isLetterOrDigit() }.any { it.isDigit() }) return Place.AFTER_DIGIT
        if (last.isLetter() || run.any { it in CODE }) return Place.ATTACHED
        // A dot with no space after it: a web address, a file name, "e.g.". Dots trailing off are not.
        if (dotInside(run) || last == '.' && !run.endsWith("..")) return Place.ATTACHED
        if (last == '\'' || last == '’') return if (run.any { it.isLetter() }) Place.ATTACHED else Place.WORD
        if (last == '-') {
            val stem = run.trimEnd('-')
            return when {
                stem.isEmpty() -> Place.ATTACHED
                stem.last().isDigit() -> Place.ATTACHED
                // "was--and" is a dash.
                run.length - stem.length > 1 -> Place.WORD
                else -> Place.HYPHENATED
            }
        }
        return Place.WORD
    }

    private fun dotInside(run: CharSequence): Boolean =
        (0 until run.length - 1).any { run[it] == '.' && run[it + 1].isLetterOrDigit() }

    /** Whether a word typed after [before] is in the middle of a sentence, where a capital is there on purpose. */
    fun midSentence(before: CharSequence?): Boolean {
        val s = before?.trimEnd { it == ' ' || it in OPENERS } ?: return false
        return s.isNotEmpty() && s.last() !in SENTENCE_ENDS
    }

    /** Whether the spell checker should judge [text] at all. Addresses, paths, handles and numbers are always fine. */
    fun checkable(text: String): Boolean =
        text.any { it.isLetter() } && text.none { it.isDigit() || it in CODE } && !dotInside(text)
}
