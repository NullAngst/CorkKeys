/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import java.text.Normalizer
import java.util.PriorityQueue

/** Letters compared the way typos happen: without case, without accents. */
object Chars {
    private val table = CharArray(0x250) { i ->
        val c = i.toChar()
        when (c) {
            'ß', 'ẞ' -> 's'
            'æ', 'Æ' -> 'a'
            'œ', 'Œ', 'ø', 'Ø' -> 'o'
            'đ', 'Đ' -> 'd'
            'ł', 'Ł' -> 'l'
            else -> {
                val d = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
                (if (d.isNotEmpty()) d[0] else c).lowercaseChar()
            }
        }
    }

    /** Lower case, accent dropped: é is e, Ü is u, ß is s. */
    fun base(c: Char): Char = if (c.code < table.size) table[c.code] else c.lowercaseChar()

    fun capitalize(s: String): String = if (s.isEmpty()) s else Key.shiftText(s.substring(0, 1)) + s.substring(1)

    /**
     * Gives a suggestion the case of what was typed: all capitals with caps lock or an
     * all-capitals word, a capital first letter after shift, and otherwise the list's own
     * capitals, so German nouns keep theirs.
     */
    fun applyCase(typed: String, word: String, capsLock: Boolean = false): String {
        val letters = typed.filter { it.isLetter() }
        return when {
            capsLock || (letters.length > 1 && letters.all { it.isUpperCase() }) -> word.map { Key.shiftText(it.toString()) }.joinToString("")
            // iPhone and macOS keep their small letter at the start of a sentence too.
            word.isNotEmpty() && word[0].isLowerCase() && word.any { it.isUpperCase() } -> word
            typed.isNotEmpty() && typed[0].isUpperCase() -> capitalize(word)
            else -> word
        }
    }
}

/**
 * A word the strip can offer, ranked by [score]. A word can be both an ending for what was typed and
 * a fix for it ("wil" begins "will", and is "will" with an l missing): [fix] is its score as a
 * correction, or null when it only completes, and [cost] how many edits that takes.
 */
class Candidate(
    val word: String, val score: Float, val fix: Float?, val cost: Float, val offensive: Boolean, val language: String,
) {
    val correction: Boolean get() = fix != null
}

/**
 * Suggestions and autocorrect from the loaded word lists, all on the phone.
 *
 * Completions are words that start with what was typed, most frequent first. Corrections come
 * from one walk of the trie that allows a few edits: a letter added, dropped, changed, or two
 * letters swapped; one edit for words up to four letters, two above that. A changed letter costs
 * less when the two keys are neighbours on screen. Accents, a missing apostrophe and German
 * ae/oe/ue/ss cost almost nothing. Ranking is frequency minus edit cost.
 *
 * Autocorrect only ever replaces a word that is in none of the loaded lists, and only when the
 * best correction scores at least [margin]. A word in a list is never replaced, which is what
 * keeps swear words and slurs exactly as typed.
 */
class Corrector(
    /** The language in use first, then any others with two languages at once. */
    private val dicts: List<Dictionary>,
    private val keys: KeyMap?,
    private val removed: Set<String> = emptySet(),
    private val learned: Dictionary? = null,
    /** Points for the words you use often (common words), or null with that switch off. */
    private val boost: ((String) -> Float)? = null,
) {
    private val all: List<Dictionary> = dicts + listOfNotNull(learned)

    /** Forms of a typed word that count as the same word: "The" at a sentence start is "the". */
    private fun forms(typed: String): List<String> {
        val out = ArrayList<String>(3)
        // The lists write every apostrophe straight; text from other apps often has curly ones.
        if ('’' in typed) return forms(typed.replace('’', '\''))
        out += typed
        if (typed.isNotEmpty() && typed[0].isUpperCase()) {
            out += typed[0].lowercaseChar() + typed.substring(1)
            val letters = typed.filter { it.isLetter() }
            if (letters.length > 1 && letters.all { it.isUpperCase() }) {
                val lower = typed.lowercase()
                out += lower
                out += Chars.capitalize(lower)
            }
        }
        return out
    }

    private fun listed(typed: String): Boolean = forms(typed).any { f -> all.any { it.find(f) >= 0 } }

    /**
     * Whether the typed word is a real word: in any loaded list, the user's learned words included,
     * or built from one in a way no list can spell out: "Jellyfin's", "the dogs' bowls", "goin'".
     */
    fun inList(typed: String): Boolean {
        if (listed(typed)) return true
        val stem = typed.trimEnd('\'', '’')
        if (stem.length < 2) return false
        if (stem.length < typed.length) return listed(stem) || stem.endsWith("in") && listed(stem + "g")
        val s = typed.length - 2
        return s >= 2 && (typed[s] == '\'' || typed[s] == '’') && typed[s + 1] in "sS" && listed(typed.substring(0, s))
    }

    /**
     * For the spell checker: whether [typed] deserves a red line. Not for words in a list, compounds
     * of them ("well-known"), abbreviations in capitals, names like OPNsense, or a stretched "sooo".
     */
    fun looksWrong(typed: String): Boolean {
        if (inList(typed)) return false
        val parts = typed.split('-').filter { it.isNotEmpty() }
        if (parts.size > 1) return parts.any { looksWrong(it) }
        return maxCost(typed) > (if (typed.length in 2..ABBREVIATION && typed.all { it.isUpperCase() }) CHEAP_TIER else 0f)
    }

    private fun isRemoved(w: String) = removed.isNotEmpty() && (w in removed || w.lowercase() in removed)

    fun suggest(typed: String, offensiveOk: Boolean, limit: Int = 4): List<Candidate> {
        if (typed.isEmpty() || typed.length > MAX_TYPED) return emptyList()
        val t = typed.toCharArray()
        val maxCost = if (t.size <= 4) 1f else 2f
        val best = HashMap<String, Candidate>()
        // For a word that is already real, completions are more use than its cheap variants.
        val tiered = !inList(typed)
        all.forEachIndexed { index, d ->
            val bonus = if (index == 0) CURRENT_LANGUAGE_BONUS else 0f
            Walk(d, t, maxCost, keys).run { id, cost, correction ->
                val w = d.word(id)
                val off = d.offensive(id)
                if ((off && !offensiveOk) || isRemoved(w)) return@run
                val tier = if (tiered && correction && cost <= CHEAP_TIER) tierBonus(typed, w) else 0f
                val score = d.frequency(id) - EDIT_WEIGHT * cost + bonus + tier + (boost?.invoke(w) ?: 0f)
                val key = w.lowercase()
                val prev = best[key]
                val c = Candidate(w, score, if (correction) score else null, cost, off, d.language)
                best[key] = if (prev == null) c else merge(prev, c, prefer(typed, w, score, prev))
            }
        }
        if (tiered) for (d in all) {
            val w = d.knownFix(typed) ?: continue
            if (!isRemoved(w)) best[w.lowercase()] = Candidate(w, KNOWN_FIX_SCORE, KNOWN_FIX_SCORE, 0f, false, d.language)
        }
        val sorted = best.values.sortedByDescending { it.score }
        val top = sorted.take(limit)
        // Completions can fill every place: "th" has "the", "this", "that" and "their" ahead of any
        // fix. Autocorrect reads the best fixes from here, so they come along at the end.
        val fixes = sorted.filter { it.correction }.sortedByDescending { it.fix }.take(FIXES)
        return top + fixes.filter { it !in top }
    }

    /**
     * Matches that differ only cheaply rank above real edits: "im" is "I'm" before it is "in". Less
     * so when all that is missing is a capital, or every "thu" would be a "Thu".
     */
    private fun tierBonus(typed: String, w: String): Float = if (w.equals(typed, ignoreCase = true)) CASE_BONUS else CHEAP_TIER_BONUS

    /** The same word found twice, as an ending and as a fix, or in two case forms: [next] won if [nextWins]. */
    private fun merge(prev: Candidate, next: Candidate, nextWins: Boolean): Candidate {
        val shown = if (nextWins) next else prev
        val fix = listOf(prev, next).filter { it.fix != null }.maxByOrNull { it.fix ?: 0f }
        return Candidate(shown.word, shown.score, fix?.fix, fix?.cost ?: shown.cost, shown.offensive, shown.language)
    }

    /** Between two case forms of one word, the one matching how it was typed wins. */
    private fun prefer(typed: String, w: String, score: Float, prev: Candidate): Boolean {
        val lowerTyped = typed[0].isLowerCase()
        val wLower = w[0].isLowerCase()
        val pLower = prev.word[0].isLowerCase()
        if (wLower != pLower && w.equals(prev.word, ignoreCase = true)) return wLower == lowerTyped
        return score > prev.score
    }

    /**
     * What autocorrect would put in place of [typed], or null to leave it. [candidates] is a
     * [suggest] result for the same word, so the walk isn't run twice. [name]: the word was given a
     * capital by hand in the middle of a sentence, so it is most likely a name no list has.
     *
     * Most of this is about when to do nothing. A typo left alone is a small thing, and a name,
     * an abbreviation or a command turned into some other word is a big one.
     */
    fun autocorrection(typed: String, candidates: List<Candidate>, capitalI: Boolean = true, name: Boolean = false): String? {
        if (typed.any { it.isDigit() } || inList(typed)) return null
        // The apostrophe after "dosg'" belongs to the sentence: fix the word and put it back.
        val stem = typed.trimEnd('\'', '’')
        if (stem.length < typed.length) {
            val fix = (if (stem.isEmpty()) null else autocorrection(stem, suggest(stem, false), capitalI, name)) ?: return null
            // "dont'" had its apostrophe, only one letter late.
            return if ('\'' in fix) fix else fix + typed.substring(stem.length)
        }
        val limit = maxCost(typed)
        val best = candidates
            .filter { it.correction && it.cost <= (if (name && !everyNoun(it)) minOf(limit, TRANSPOSE) else limit) && !farFetched(typed, it) }
            .maxByOrNull { it.fix ?: 0f }
        val score = best?.fix ?: 0f
        if (limit >= 1f && !name) {
            val two = listOfNotNull(spaceSplit(typed), missedSpace(typed)).filter { !isRemoved(it.first) }.maxByOrNull { it.second }
            if (two != null && (best == null || two.second > score)) return two.first
        }
        if (best == null || best.word == typed) return null
        // One letter is only ever fixed in case: i becomes I.
        if (typed.length < 2 && !best.word.equals(typed, ignoreCase = true)) return null
        if (score < margin(typed.length)) return null
        // "dinos" and "Starks" are more than one of them. Only "thats" and the like lost an apostrophe.
        if (score < KNOWN_FIX_SCORE && best.word.length == typed.length + 1 && best.word.endsWith("'s") && best.word.lowercase() !in SHORT_FORMS) return null
        // "nfs" and "rx" are fine in lower case: nobody wants a text message shouting back.
        if (typed.length > 1 && best.word.equals(typed, ignoreCase = true) && (typed.length == 2 || best.word.all { it.isUpperCase() })) return null
        if (!capitalI && best.word in I_FORMS && typed[0].isLowerCase()) {
            // "i" stays "i", and "im" becomes "i'm", not "I'm".
            val lower = "i" + best.word.substring(1)
            return if (lower == typed) null else lower
        }
        return best.word
    }

    /** German writes every noun with a capital, so there it says nothing about a name. */
    private fun everyNoun(c: Candidate): Boolean = c.language == NOUNS_CAPITALIZED && c.word[0].isUpperCase()

    /**
     * In three letters, one that is plain wrong is a third of the word: "hel" is the start of
     * something, not "her" or "he". A missing one, or a slip to the next key over, still counts.
     */
    private fun farFetched(typed: String, c: Candidate): Boolean = typed.length <= 3 && c.word.length <= typed.length && c.cost >= 1f

    /** How many edits away a fix for [typed] may be. 0 for a word that looks deliberate as it is. */
    private fun maxCost(typed: String): Float {
        val upper = typed.count { it.isUpperCase() }
        val letters = typed.count { it.isLetter() }
        return when {
            // "sooo", "noooo": held down on purpose. "helllo" has one l too many and is still a typo.
            stretched(typed) -> 0f
            // "I'd've" and the like: nobody gets two apostrophes into a word by accident.
            typed.count { it == '\'' || it == '’' } > 1 -> 0f
            // Capitals all through are an abbreviation: TBH stays, and DONT is still DON'T.
            letters > 1 && upper == letters -> CHEAP_TIER
            // "THe" and "hELLO" are slips of the shift key. OPNsense and LaTeX are not.
            upper > 1 || upper == 1 && !typed[0].isUpperCase() ->
                if (upper == 2 && typed[1].isUpperCase() && typed[0].isUpperCase() || upper == letters - 1 && typed[0].isLowerCase()) CHEAP_TIER else 0f
            // Two letters are as good as anything else: "th" is not "to".
            letters <= 2 -> TRANSPOSE
            else -> Float.MAX_VALUE
        }
    }

    /** Three or more of one letter in a row, at the end of the word or where taking one out doesn't give a word. */
    private fun stretched(typed: String): Boolean {
        var run = 1
        for (i in 1 until typed.length) {
            run = if (Chars.base(typed[i]) == Chars.base(typed[i - 1])) run + 1 else 1
            if (run < 3) continue
            val one = typed.removeRange(i, i + 1)
            // "willl" is a key that bounced, "sooo" and "awww" are not: consonants, and a common word.
            return if (i == typed.length - 1) Chars.base(typed[i]) in VOWELS || (lookup(one)?.second ?: 0) < BOUNCED_FREQ else !listed(one)
        }
        return false
    }

    /** The highest frequency of a word in any list, matched the way [inList] matches, with the list's spelling. */
    private fun lookup(w: String, capitalToo: Boolean = false): Pair<String, Int>? {
        var out: Pair<String, Int>? = null
        val tries = if (capitalToo) (forms(w) + Chars.capitalize(w)).distinct() else forms(w)
        for (f in tries) for (d in all) {
            val id = d.find(f)
            if (id < 0 || d.offensive(id) || isRemoved(f)) continue
            val fr = d.frequency(id)
            if (out == null || fr > out.second) out = d.word(id) to fr
        }
        return out
    }

    /**
     * A word with a letter where the space should have been: "weekbday" is "week day". Only the
     * letters just above the space bar count, and both halves have to be common words, so a
     * name or an unknown word doesn't get cut in two. Returns the two words and their score,
     * which is ranked against the best one-word correction.
     */
    fun spaceSplit(typed: String): Pair<String, Float>? {
        if (typed.length < 2 * MIN_SPLIT_PART + 1 || typed.length > MAX_TYPED) return null
        var best: Pair<String, Float>? = null
        for (i in MIN_SPLIT_PART until typed.length - MIN_SPLIT_PART) {
            if (Chars.base(typed[i]) !in SPACE_ROW) continue
            val left = typed.substring(0, i)
            val right = typed.substring(i + 1)
            if (!left.all { it.isLetter() } || !right.all { it.isLetter() }) continue
            val l = lookup(left) ?: continue
            // A lower-case half is looked up as typed, so "dow" never becomes "Dow". The right half
            // may take a capital when it's long enough to be more than a short name: "Monday".
            val r = lookup(right, capitalToo = right.length >= 4) ?: continue
            if ((left.length < 3 && l.second < SHORT_PART_FREQ) || (right.length < 3 && r.second < SHORT_PART_FREQ)) continue
            val f = minOf(l.second, r.second)
            if (f < SPLIT_PART_FREQ) continue
            val score = f - EDIT_WEIGHT * WRONG_SPACE
            // The left half keeps the case it was typed in; the right one takes the list's ("Monday").
            val words = (if (left[0].isUpperCase()) left else l.first) + " " + r.first
            if (best == null || score > best.second) best = words to score
        }
        return best
    }

    /**
     * Two words run together: "ofcourse" is "of course", "thisis" is "this is". One of them has to
     * be a small everyday word, or half the names and brands there are would fall in two. Not with
     * German in use, where running words together is how new ones are made.
     */
    fun missedSpace(typed: String): Pair<String, Float>? {
        if (typed.length < 3 || typed.length > MAX_TYPED || !typed.all { it.isLetter() }) return null
        val small = SMALL_WORDS[dicts.first().language] ?: return null
        if (dicts.any { it.language == NOUNS_CAPITALIZED }) return null
        var best: Pair<String, Float>? = null
        for (i in 1..typed.length - 2) {
            val left = typed.substring(0, i)
            val right = typed.substring(i).lowercase()
            // The typed case stays on the left and the list's goes on the right: "i am" keeps its small i.
            val after = small.after[left.lowercase()]
            if (after != null) {
                if (right in after) return "$left $right" to PAIR_SCORE
                continue
            }
            val l = lookup(left) ?: continue
            val r = lookup(right) ?: continue
            val smallLeft = left.lowercase() in small.words
            val smallRight = right in small.words
            if (!smallLeft && !(smallRight && right.length > 1)) continue
            val f = minOf(l.second, r.second)
            val score = f - EDIT_WEIGHT * (if (smallLeft && smallRight) BOTH_SMALL else ONE_SMALL)
            if (f < PART_FREQ || score < SPLIT_MARGIN) continue
            if (best == null || score > best.second) best = "$left ${r.first}" to score
        }
        return best
    }

    /** One walk of one trie against the typed word, a Damerau-Levenshtein row per node. */
    private class Walk(val d: Dictionary, val t: CharArray, val maxCost: Float, val keys: KeyMap?) {
        private val n = t.size
        private val rows = ArrayList<FloatArray>()
        private lateinit var emit: (Int, Float, Boolean) -> Unit

        private fun row(depth: Int): FloatArray {
            while (rows.size <= depth) rows += FloatArray(n + 1)
            return rows[depth]
        }

        fun run(out: (id: Int, cost: Float, correction: Boolean) -> Unit) {
            emit = out
            val r0 = row(0)
            r0[0] = 0f
            for (j in 1..n) r0[j] = r0[j - 1] + delCost(j) + (if (j == 1) FIRST else 0f)
            var c = d.child(0)
            while (c >= 0) {
                visit(c, 1, '\u0000', 0f)
                c = d.sibling(c)
            }
        }

        private fun visit(node: Int, depth: Int, parentChar: Char, parentMin: Float) {
            val ch = d.char(node)
            val p = rows[depth - 1]
            val g = if (depth >= 2) rows[depth - 2] else null
            val r = row(depth)
            val ins = if (ch == parentChar) DOUBLE else insCost(ch)
            r[0] = p[0] + ins + (if (depth == 1) FIRST else 0f)
            var min = r[0]
            for (j in 1..n) {
                val tc = t[j - 1]
                val sub = subCost(tc, ch)
                var v = p[j - 1] + sub + (if (depth == 1 && j == 1 && sub >= NEAR) FIRST else 0f)
                v = minOf(v, p[j] + ins, r[j - 1] + delCost(j))
                if (j >= 2 && g != null && same(t[j - 1], parentChar) && same(t[j - 2], ch) && !same(tc, ch)) {
                    v = minOf(v, g[j - 2] + TRANSPOSE)
                }
                if (j >= 2 && digraph(t[j - 2], tc, ch)) v = minOf(v, p[j - 2] + CHEAP)
                r[j] = v
                if (v < min) min = v
            }
            // Halfway through a swap ("hte"), this row looks worse than the one that comes after it.
            if (min > maxCost && parentMin + TRANSPOSE > maxCost) return
            val full = r[n]
            val word = d.wordAt(node)
            if (word >= 0 && full <= maxCost) emit(word, full, true)
            if (full <= COMPLETE_MAX && p[n] > COMPLETE_MAX) complete(node, depth, full)
            var c = d.child(node)
            while (c >= 0) {
                visit(c, depth + 1, ch, min)
                c = d.sibling(c)
            }
        }

        /** The most frequent words below [start], best first, guided by each node's highest frequency. */
        private fun complete(start: Int, depth: Int, prefixCost: Float) {
            val q = PriorityQueue<Long>()
            fun push(pri: Int, isWord: Boolean, id: Int, len: Int) {
                q.add(((255L - pri) shl 40) or ((if (isWord) 1L else 0L) shl 39) or (len.toLong() shl 31) or id.toLong())
            }
            var c = d.child(start)
            while (c >= 0) {
                push(d.maxFrequency(c), false, c, depth + 1)
                c = d.sibling(c)
            }
            var found = 0
            var steps = 0
            while (q.isNotEmpty() && found < COMPLETIONS && steps++ < 4000) {
                val e = q.poll() ?: break
                val id = (e and 0x7FFFFFFF).toInt()
                val len = ((e shr 31) and 0xFF).toInt()
                if ((e shr 39) and 1L == 1L) {
                    emit(id, prefixCost + COMPLETION_COST + EXTRA_LETTER_COST * (len - n), false)
                    found++
                    continue
                }
                val w = d.wordAt(id)
                if (w >= 0) push(d.frequency(w), true, w, len)
                var k = d.child(id)
                while (k >= 0) {
                    push(d.maxFrequency(k), false, k, len + 1)
                    k = d.sibling(k)
                }
            }
        }

        private fun same(a: Char, b: Char) = a == b || Chars.base(a) == Chars.base(b)

        private fun subCost(tc: Char, dc: Char): Float {
            if (tc == dc) return 0f
            if (tc.lowercaseChar() == dc.lowercaseChar()) return CASE
            val a = Chars.base(tc)
            val b = Chars.base(dc)
            if (a == b) return CHEAP
            return if (keys != null && keys.near(a, b)) NEAR else 1f
        }

        /** Adding the list's letter [dc]: an apostrophe is cheap to leave out, a hyphen less so. */
        private fun insCost(dc: Char) = when (dc) {
            '\'', '’' -> CHEAP
            '-' -> HYPHEN
            else -> 1f
        }

        /**
         * Dropping the typed letter at [j]: cheap when it doubles the one before it, and less than a
         * full edit when a finger landed between two keys and typed both: "revenbue".
         */
        private fun delCost(j: Int): Float {
            val tc = t[j - 1]
            if (j >= 2 && same(tc, t[j - 2])) return DOUBLE
            if (tc == '\'' || tc == '’') return 0.3f
            if (keys != null) {
                val b = Chars.base(tc)
                if (j >= 2 && keys.near(b, Chars.base(t[j - 2])) || j < n && keys.near(b, Chars.base(t[j]))) return EXTRA_NEAR
            }
            return 1f
        }

        private fun digraph(a: Char, b: Char, dc: Char): Boolean {
            val x = a.lowercaseChar()
            val y = b.lowercaseChar()
            return when (dc.lowercaseChar()) {
                'ä' -> x == 'a' && y == 'e'
                'ö' -> x == 'o' && y == 'e'
                'ü' -> x == 'u' && y == 'e'
                'ß' -> x == 's' && y == 's'
                else -> false
            }
        }
    }

    companion object {
        /** Points of frequency (0 to 255) one edit costs. */
        const val EDIT_WEIGHT = 75f

        /**
         * The score the best correction needs, by the length of the typed word. Three letters are one
         * slip away from dozens of words, so only a very common one is a safe guess; "challege" can
         * only be "challenge", however rare. Set by trying them on a few thousand each of known
         * misspellings, made-up slips to the next key, and names and brands no list has.
         */
        private val MARGINS = floatArrayOf(90f, 90f, 90f, 90f, 70f, 55f, 45f, 35f, 25f)
        const val LONG_MARGIN = 15f

        fun margin(length: Int): Float = if (length < MARGINS.size) MARGINS[length] else LONG_MARGIN

        /** The language that writes every noun with a capital and makes new ones by running words together. */
        const val NOUNS_CAPITALIZED = "de"

        const val CURRENT_LANGUAGE_BONUS = 0.5f
        const val CASE = 0.02f
        const val CHEAP = 0.1f
        const val NEAR = 0.65f

        /** A letter typed on top of the one you meant, from the key next to it. */
        const val EXTRA_NEAR = 0.8f

        /** On top of any edit to the first letter: people get that one right more than any other. */
        const val FIRST = 0.2f

        /** A hyphen left out. Dearer than an apostrophe, or "goin" turns into "go-in". */
        const val HYPHEN = 0.5f
        const val TRANSPOSE = 0.5f

        /** A letter typed once that the word has twice, or the other way round. */
        const val DOUBLE = 0.45f

        /** Corrections costing this or less are cheap-only matches and get [CHEAP_TIER_BONUS]. */
        const val CHEAP_TIER = 0.3f
        const val CHEAP_TIER_BONUS = 100f
        const val CASE_BONUS = 40f

        /** The score of a fix straight from the list of known misspellings: above anything worked out. */
        const val KNOWN_FIX_SCORE = 400f

        /** A typed prefix this close to a word's start counts for completions. */
        const val COMPLETE_MAX = 0.35f
        const val COMPLETION_COST = 0.35f
        const val EXTRA_LETTER_COST = 0.04f
        const val COMPLETIONS = 6
        const val MAX_TYPED = 40

        /** How many fixes [suggest] adds past the ones asked for, for autocorrect to choose from. */
        private const val FIXES = 4

        /** All capitals up to this long is an abbreviation to the spell checker. Longer, and it's a shouted word. */
        private const val ABBREVIATION = 5

        /** How common a word has to be for a third letter at its end to count as a slip. */
        private const val BOUNCED_FREQ = 120
        private val VOWELS = setOf('a', 'e', 'i', 'o', 'u', 'y', 'w', 'h')

        /** The letters right above the space bar on every layout: what a thumb hits for a space. */
        val SPACE_ROW = setOf('c', 'v', 'b', 'n', 'm')
        const val MIN_SPLIT_PART = 2

        /** And how common both halves have to be. Lower, and "stockbridge" is "stock ridge". */
        const val SPLIT_PART_FREQ = 115

        /** What the letter in place of the space costs, in edits: a little more than one in place of its neighbour. */
        const val WRONG_SPACE = 0.9f

        /** What a space left out costs, in edits: little between two small words, more than a typo otherwise. */
        const val BOTH_SMALL = 0.5f
        const val ONE_SMALL = 1.2f

        /** How common both words of a missed space have to be, and how well the pair has to score. */
        const val PART_FREQ = 130
        const val SPLIT_MARGIN = 45f

        /** The score of a pair that is spelled out in [SmallWords.after]. */
        const val PAIR_SCORE = 150f

        /**
         * The words people run together with the next one. A single letter starts too many real words
         * and names ("allow", "iris"), so what may come after one is spelled out.
         */
        private class SmallWords(words: String, vararg after: Pair<String, String>) {
            val words: Set<String> = words.split(' ').toSet()
            val after: Map<String, Set<String>> = after.associate { (one, next) -> one to next.split(' ').toSet() }
        }

        private val SMALL_WORDS = mapOf(
            "en" to SmallWords(
                "an and are as at be but by can did do each every for from had has have how if in is it my no not of on one or out she so some " +
                    "that the they this to too up was we were what when will with would you your",
                "a" to "lot bit little few couple while good great",
                "i" to "am was will would can could should do did dont don't didnt have had want need think know like love hope guess got just",
            ),
            "es" to SmallWords(
                "al con de del el en es la las le lo los me mi no por que se si su te tu un una ya",
                "a" to "ver veces lo la mi ti",
                "o" to "sea",
                "y" to "que",
            ),
        )

        /**
         * A two-letter half has to be among the very commonest words ("of", "to", "in"). Run
         * over every rarer English word, looser limits cut "nonstop" into "no stop" and
         * "salesman" into "sales an".
         */
        const val SHORT_PART_FREQ = 205

        /** Words where 's is short for "is", "has" or "us", not an owner. */
        private val SHORT_FORMS = setOf(
            "he's", "she's", "it's", "that's", "this's", "what's", "who's", "where's", "when's", "how's", "why's", "here's", "there's",
            "let's", "one's", "someone's", "everyone's", "anyone's", "nobody's", "somebody's", "everybody's", "everything's", "something's",
            "nothing's", "today's", "yesterday's", "tomorrow's",
        )

        /** The English I and its contractions, for the "Capitalize i" switch. */
        val I_FORMS = setOf("I", "I'm", "I'll", "I've", "I'd", "I’m", "I’ll", "I’ve", "I’d")
    }
}
