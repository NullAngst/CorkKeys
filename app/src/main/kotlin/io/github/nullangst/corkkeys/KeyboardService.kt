/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * The InputMethodService. Builds the view, reacts to a new field or a cursor move, and hands
 * the work to the files named for each feature. The only thing that touches the app is the
 * input connection Android hands the keyboard.
 *
 * The keyboard window covers the screen, so popups can rise above the keys and the floating
 * keyboard can move anywhere, but only the keyboard's own rectangle takes touches
 * ([onComputeInsets]); everything else goes straight to the app.
 */
class KeyboardService : InputMethodService(), TouchHost, SuggestionStrip.Host, ToolsRow.Host,
    EditingPanel.Host, LanguageMenu.Host, KeyAccessibility.Host, FloatingKeyboard.Host,
    ClipboardPanel.Host, EmojiPanel.Host, EmojiSearchBar.Host, Composer.Host {

    lateinit var prefs: Prefs
        private set
    override var field: FieldInfo = FieldInfo.PLAIN
        private set
    val shift = Shift()
    private val composer = Composer(this)
    private lateinit var pal: Palette

    private enum class Page { BASE, SYMBOLS, SYMBOLS_MORE }

    private var page = Page.BASE
    private var editing = false

    private var root: Root? = null
    private var container: LinearLayout? = null
    private var keyArea: FrameLayout? = null
    private var keys: KeyboardView? = null
    private var strip: SuggestionStrip? = null
    private var tools: ToolsRow? = null
    private var panel: EditingPanel? = null
    private var menu: LanguageMenu? = null
    private var floater: FloatingKeyboard? = null
    private var clips: ClipboardPanel? = null
    private var emojis: EmojiPanel? = null
    private val recents = EmojiRecents()
    private lateinit var history: ClipboardHistory

    private var insetLeft = 0
    private var insetTop = 0
    private var insetRight = 0
    private var insetBottom = 0

    private val main = Handler(Looper.getMainLooper())
    private var corrector: Corrector? = null
    private var correctorKey = ""
    private var suggestGen = 0

    /** The last suggestions computed: for which word, the candidates, and what autocorrect would do. */
    private var lastWord = ""
    private var lastCandidates: List<Candidate> = emptyList()
    private var lastAuto: String? = null

    /** The emoji offered in the strip for the word being typed, the same without its skin tone, and its slot. */
    private var emojiOffer: String? = null
    private var emojiOfferBase: String? = null
    private var emojiOfferSlot = -1

    /** Emoji search: the letter keys type into [query] instead of the app. */
    private var searchBar: EmojiSearchBar? = null
    private var searching = false
    private val query = StringBuilder()

    private var decoder: SwipeDecoder? = null
    private var decoderKey = ""
    private var trail: SwipeTrail? = null

    /** The phone is locked, and whoever holds it may not be you: nothing of yours shows up in the strip. */
    private var lockScreen = false

    /** Goes up when a field closes, so a swipe still being worked out isn't typed into the next one. */
    private var fieldGen = 0

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs.open(this)
        pal = Themes.palette(this, prefs.theme)
        history = ClipboardHistory.get(this)
        history.incognito = { incognito() }
        history.changed = { main.post { if (clips?.visibility == View.VISIBLE) showClips() } }
        history.sync()
        recents.paused = { incognito() || field.password }
        // Your own words come out of encrypted files. Done here, off the main thread, so the first letter typed doesn't wait for it.
        Dictionaries.onWorker {
            Shortcuts.get(this).all()
            RemovedWords.get(this).all()
            if (prefs.learn) LearnedWords.get(this).all()
        }
    }

    override fun onDestroy() {
        history.detach()
        super.onDestroy()
    }

    // ---- Views ----

    /** The full-window root. Tells the service when its size changes (rotation, split screen). */
    @SuppressLint("ViewConstructor")
    private class Root(ctx: Context, val onSize: () -> Unit) : FrameLayout(ctx) {
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w != oldw || h != oldh) post { onSize() }
        }
    }

    override fun onCreateInputView(): View {
        val r = Root(this) { applyFrame() }
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val s = SuggestionStrip(this, this)
        val t = ToolsRow(this, this)
        s.toolsRow = t
        val area = FrameLayout(this)
        val kv = KeyboardView(this, this)
        kv.accessibility = KeyAccessibility(kv, this)
        val tr = SwipeTrail(kv)
        kv.trail = { tr.draw(it) }
        trail = tr
        val p = EditingPanel(this, this).apply { visibility = View.GONE }
        val m = LanguageMenu(this, this).apply { visibility = View.GONE }
        val cp = ClipboardPanel(this, this).apply { visibility = View.GONE }
        val ep = EmojiPanel(this, this).apply { visibility = View.GONE }
        area.addView(kv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        area.addView(p, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        area.addView(cp, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        area.addView(ep, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        area.addView(m, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val stripH = (SuggestionStrip.HEIGHT_DP * resources.displayMetrics.density).toInt()
        val fk = FloatingKeyboard(this, this).apply {
            target = c
            visibility = View.GONE
        }
        c.addView(fk, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val sb = EmojiSearchBar(this, this).apply { visibility = View.GONE }
        c.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        c.addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, stripH))
        c.addView(area, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        r.addView(c, FloatingKeyboard.dockedParams())
        val overlay = KeyboardView.Overlay(this, kv)
        kv.overlay = overlay
        r.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        r.setOnApplyWindowInsetsListener { _, wi ->
            readInsets(wi)
            applyFrame()
            wi
        }
        root = r
        container = c
        keyArea = area
        keys = kv
        strip = s
        tools = t
        panel = p
        menu = m
        floater = fk
        clips = cp
        emojis = ep
        searchBar = sb
        ep.names = { e -> EmojiWords.loaded(prefs.language)?.name(e) }
        applyPalette()
        // Get the emoji list ready while nobody is waiting for it.
        if (prefs.emojiComma) Dictionaries.onWorker { EmojiData.load(this) }
        return r
    }

    private fun readInsets(wi: WindowInsets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val i = wi.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            insetLeft = i.left
            insetTop = i.top
            insetRight = i.right
            insetBottom = i.bottom
        } else {
            @Suppress("DEPRECATION")
            insetLeft = wi.systemWindowInsetLeft
            @Suppress("DEPRECATION")
            insetTop = wi.systemWindowInsetTop
            @Suppress("DEPRECATION")
            insetRight = wi.systemWindowInsetRight
            @Suppress("DEPRECATION")
            insetBottom = wi.systemWindowInsetBottom
        }
    }

    /**
     * Makes the keyboard window fill the screen with the keys at the bottom, drawn behind the
     * navigation bar. The insets listener pads the keys clear of it.
     */
    private fun fillWindow() {
        val w = window?.window ?: return
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        w.findViewById<View>(android.R.id.inputArea)?.let { area ->
            val lp = area.layoutParams
            if (lp != null) {
                lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                if (lp is FrameLayout.LayoutParams) lp.gravity = Gravity.BOTTOM
                if (lp is LinearLayout.LayoutParams) lp.gravity = Gravity.BOTTOM
                area.layoutParams = lp
            }
        }
        (root?.parent as? View)?.let { frame ->
            val lp = frame.layoutParams
            if (lp != null && lp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                frame.layoutParams = lp
            }
        }
        root?.layoutParams?.let {
            if (it.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                it.height = ViewGroup.LayoutParams.MATCH_PARENT
                root?.layoutParams = it
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            w.setDecorFitsSystemWindows(false)
            val light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            w.insetsController?.setSystemBarsAppearance(if (pal.isDark) 0 else light, light)
        } else {
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                (if (pal.isDark) 0 else View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        }
        @Suppress("DEPRECATION")
        w.navigationBarColor = Color.TRANSPARENT
        w.isNavigationBarContrastEnforced = false
    }

    override fun updateFullscreenMode() {
        super.updateFullscreenMode()
        fillWindow()
    }

    /** No full-screen typing box in landscape: the app stays visible above the keys. */
    override fun onEvaluateFullscreenMode(): Boolean = false

    private fun frame(): Frame {
        val dm = resources.displayMetrics
        val r = root
        val w = if (r != null && r.width > 0) r.width else dm.widthPixels
        val h = if (r != null && r.height > 0) r.height else dm.heightPixels
        return Frame(w, h, dm.density, insetLeft, insetRight, insetBottom)
    }

    private fun applyFrame() {
        val f = frame()
        keys?.setFrame(f)
        strip?.let { st ->
            val h = ((if (f.landscape) SuggestionStrip.LANDSCAPE_HEIGHT_DP else SuggestionStrip.HEIGHT_DP) * f.density).toInt()
            val lp = st.layoutParams
            if (lp != null && lp.height != h) {
                lp.height = h
                st.layoutParams = lp
            }
            searchBar?.setRowHeight(h)
        }
        applyMode()
        syncPanelHeight()
        // The keys may have moved (rotation, a camera cutout): swipes are matched against where they are now.
        prepareDecoder()
    }

    private fun mode(): Mode = prefs.mode

    /**
     * Docked or floating: docked, the keyboard runs along the bottom, full width, padded clear
     * of the system bars; floating, it is a smaller block with a drag handle, kept inside them.
     */
    private fun applyMode() {
        val c = container ?: return
        val r = root ?: return
        val fk = floater ?: return
        val floating = mode() == Mode.FLOATING
        if (floating) {
            strip?.setPadding(0, 0, 0, 0)
            searchBar?.setPadding(0, 0, 0, 0)
            fk.visibility = View.VISIBLE
            val f = frame()
            val w = Geometry.floatingWidth(f).toInt()
            val lp = c.layoutParams as FrameLayout.LayoutParams
            if (lp.width != w || lp.gravity != (Gravity.TOP or Gravity.START)) {
                lp.width = w
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                lp.gravity = Gravity.TOP or Gravity.START
                c.layoutParams = lp
            }
            val rw = if (r.width > 0) r.width else f.windowWidth
            val rh = if (r.height > 0) r.height else f.windowHeight
            fk.safe.set(insetLeft, insetTop, rw - insetRight, rh - insetBottom)
            fk.place(prefs.floatX, prefs.floatY)
        } else {
            strip?.setPadding(insetLeft, 0, insetRight, 0)
            searchBar?.setPadding(insetLeft, 0, insetRight, 0)
            fk.visibility = View.GONE
            val lp = c.layoutParams as FrameLayout.LayoutParams
            if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT || lp.gravity != Gravity.BOTTOM || lp.topMargin != 0) {
                c.layoutParams = FloatingKeyboard.dockedParams()
            }
        }
    }

    /** The panels that take the keys' place are exactly as tall as the keys, so nothing jumps. */
    private fun syncPanelHeight() {
        val kv = keys ?: return
        kv.post {
            val h = kv.plan?.height?.toInt() ?: return@post
            for (p in listOfNotNull(panel, clips, emojis)) {
                val lp = p.layoutParams
                if (lp.height != h) {
                    lp.height = h
                    p.layoutParams = lp
                }
                val pad = (3 * resources.displayMetrics.density).toInt()
                if (mode() == Mode.FLOATING) p.setPadding(0, p.paddingTop, 0, pad)
                else p.setPadding(insetLeft, p.paddingTop, insetRight, insetBottom + pad)
            }
        }
    }

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        val r = root ?: return
        val c = container ?: return
        if (r.height == 0 || c.height == 0) return
        // Floating, the app keeps the whole screen: it is told the keyboard takes no space.
        val top = if (mode() == Mode.FLOATING) r.height else c.top
        outInsets.contentTopInsets = top
        outInsets.visibleTopInsets = top
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(c.left, c.top, c.right, c.bottom)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        // The palette first: super may build the views again, and they take it as they're made.
        pal = Themes.palette(this, prefs.theme)
        super.onConfigurationChanged(newConfig)
        // Dark mode switched while the keyboard is up: repaint now, not at the next field.
        applyPalette()
        if (root != null) fillWindow()
    }

    // ---- A field opens, the cursor moves ----

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        field = Field.read(info)
        lockScreen = locked()
        pal = Themes.palette(this, prefs.theme)
        if (prefs.commonWords) Dictionaries.onWorker { CommonWords.get(this).load() }
        fillWindow()
        applyPalette()
        if (!restarting) {
            page = Page.BASE
            shift.reset()
            closeEditing()
            closeMenu()
            closeClips()
            closeEmoji()
            closeSearch(false)
            strip?.setToolsOpen(false)
        }
        history.sync()
        strip?.setHistoryShown(historyAllowed())
        loadWords()
        composer.start(info?.initialSelStart ?: -1, info?.initialSelEnd ?: -1, restarting)
        Languages.announce(this, prefs.language)
        showLayout()
        refreshStrip()
        updateShift()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        fieldGen++
        keys?.touch?.cancelAll()
        // A backspace or arrow still held would go on in the next field.
        panel?.stopRepeating()
        emojis?.stopRepeating()
        composer.finish()
        closeMenu()
        closeSearch(false)
        if (!prefs.learn || prefs.incognito) LearnedWords.get(this).forgetPending()
        if (prefs.commonWords) Dictionaries.onWorker { CommonWords.get(this).save() }
    }

    override fun onFinishInput() {
        super.onFinishInput()
        composer.finish()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        composer.onSelection(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        updateShift()
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        val lang = Languages.of(newSubtype) ?: return
        if (lang in prefs.languages && lang != prefs.current) {
            prefs.current = lang
            languageChanged()
        }
    }

    /** The language in use changed while the keyboard is up: its keys, its words, its swipes. */
    private fun languageChanged() {
        loadWords()
        showLayout()
        updateShift()
        wordChanged()
    }

    private fun applyPalette() {
        keys?.pal = pal
        keys?.bordered = prefs.bordered
        strip?.applyPalette(pal)
        tools?.applyPalette(pal)
        panel?.applyPalette(pal)
        clips?.applyPalette(pal)
        emojis?.applyPalette(pal)
        searchBar?.applyPalette(pal)
        floater?.applyPalette(pal)
        container?.setBackgroundColor(pal.keyboardBg)
        keys?.invalidate()
    }

    private fun baseLayout(): Layout =
        if (searching) Letters.build(Letters.data(prefs.language), prefs.numberRow, emojiComma = false)
        else Field.layoutFor(field.kind, prefs.language, prefs.numberRow, prefs.emojiComma)

    /** The letter keys are up: a text field, or an emoji search in any field. */
    private fun lettersField(): Boolean = searching || field.kind == FieldKind.TEXT || field.kind == FieldKind.EMAIL || field.kind == FieldKind.URL

    private fun letterRows(): Int = Letters.build(Letters.data(prefs.language), prefs.numberRow).rows.size

    private fun showLayout() {
        val kv = keys ?: return
        val lang = prefs.language
        val layout = when (page) {
            Page.BASE -> baseLayout()
            Page.SYMBOLS -> LayoutSymbols.page1(lang, prefs.emojiComma && !searching)
            Page.SYMBOLS_MORE -> LayoutSymbols.page2(lang, prefs.emojiComma && !searching)
        }
        val rows = if (lettersField()) letterRows() else 4
        kv.enter = field.enter
        kv.spaceLabel = spaceLabel()
        kv.setLayout(layout, frame(), prefs.rowDp, mode(), rows)
        applyMode()
        syncPanelHeight()
        prepareDecoder()
    }

    private fun spaceLabel(): String {
        val label = Languages.spaceLabel(prefs.language, prefs.languages, mixing())
        return if (incognito()) label + " · " + getString(R.string.space_incognito) else label
    }

    /**
     * Incognito: switched on by hand, or asked for by the app (Signal's incognito keyboard,
     * private browser tabs). Nothing is learned and learned words aren't suggested.
     */
    private fun incognito(): Boolean = field.incognito(prefs.incognito)

    /** Words from every language that is on, in one sentence. Only matters with suggestions on. */
    private fun mixing(): Boolean = prefs.twoAtOnce && prefs.suggestions && prefs.languages.size > 1

    private fun updateShift() {
        val kv = keys ?: return
        val onLetters = page == Page.BASE && lettersField()
        if (onLetters && !searching && prefs.autoCaps && field.allowsAutoCaps) {
            val caps = currentInputConnection?.getCursorCapsMode(field.inputType) ?: 0
            shift.auto(caps != 0)
        } else {
            shift.auto(false)
        }
        if (kv.shift != shift.state) {
            kv.shift = shift.state
            kv.invalidate()
            keys?.accessibility?.invalidateAll()
        }
    }

    private fun refreshStrip() {
        wordChanged()
    }

    // ---- Words: suggestions, autocorrect, learning ----

    override fun connection(): InputConnection? = currentInputConnection

    override val doubleSpace: Boolean get() = prefs.doubleSpace

    /** Suggestions are on, and this field allows them. */
    override fun composing(): Boolean = prefs.suggestions && field.allowsSuggestions(prefs.inNoSuggestFields)

    override fun autocorrectOn(): Boolean = composing() && prefs.autocorrect && field.allowsAutocorrect

    /** Languages whose lists the keyboard needs right now. None at all for a plain keyboard. */
    private fun wordLanguages(): List<String> =
        if (prefs.suggestions || prefs.swipe) Languages.mixed(prefs.language, prefs.languages, mixing()) else emptyList()

    private fun loadWords() {
        val need = wordLanguages()
        Dictionaries.keepOnly(need + SpellCheck.sessions.languages)
        if (need.isEmpty()) {
            // The corrector and the decoder hold on to the lists too: without this, switching
            // suggestions and swipe off would free nothing.
            corrector = null
            correctorKey = ""
            dropDecoder()
            return
        }
        Dictionaries.load(this, need) {
            main.post {
                correctorKey = ""
                if (composer.word.isNotEmpty()) wordChanged()
                prepareDecoder()
            }
        }
    }

    /** The corrector for the languages in use, or null while their lists are still loading. */
    private fun corrector(): Corrector? {
        val langs = wordLanguages()
        if (langs.isEmpty()) return null
        val dicts = langs.mapNotNull { Dictionaries.get(it) }
        if (dicts.isEmpty() || dicts[0].language != prefs.language) return null
        val learned = LearnedWords.get(this)
        val removed = RemovedWords.get(this)
        val learnOn = prefs.learn && !incognito() && !lockScreen
        val commonOn = prefs.commonWords && !incognito() && !lockScreen
        val key = langs.joinToString(",") + "|" + dicts.size + "|" + learnOn + "|" + learned.version + "|" + removed.version + "|" + commonOn
        if (key != correctorKey || corrector == null) {
            val keyMap = KeyMap.of(Letters.build(Letters.data(prefs.language), false))
            val mine = if (learnOn) learned.all().toList().takeIf { it.isNotEmpty() }?.let { Dictionary.ofWords("user", it, LEARNED_FREQUENCY) } else null
            val common = CommonWords.get(this)
            corrector = Corrector(dicts, keyMap, removed.all().toSet(), mine, if (commonOn) common::boost else null)
            correctorKey = key
        }
        return corrector
    }

    /** The word being typed changed: work out its suggestions off the main thread. */
    override fun wordChanged() {
        val s = strip ?: return
        val typed = composer.word.toString()
        val gen = ++suggestGen
        if (composer.swiped) return
        emojiOffer = null
        emojiOfferBase = null
        emojiOfferSlot = -1
        if (typed.isEmpty() || !composing()) {
            lastWord = ""
            s.show(emptyList(), -1)
            return
        }
        val c = corrector()
        val swear = prefs.swearWords
        val auto = autocorrectOn() && composer.mayCorrect(typed)
        val name = composer.name
        val locked = shift.locked
        val shortcut = shortcutFor(typed)
        val capitalI = prefs.capitalI
        val emojiLangs = if (prefs.emojiSuggest) wordLanguages().ifEmpty { listOf(prefs.language) } else emptyList()
        val removed = if (emojiLangs.isEmpty()) emptySet<String>() else RemovedWords.get(this).all().toSet()
        Dictionaries.onWorker {
            val cands = c?.suggest(typed, swear).orEmpty()
            val fix = if (auto && shortcut == null) c?.autocorrection(typed, cands, capitalI, name) else null
            val emoji = emojiFor(typed, emojiLangs, removed)
            main.post {
                if (gen != suggestGen) return@post
                lastWord = typed
                lastCandidates = cands
                lastAuto = fix
                showSuggestions(typed, cands, fix, locked, shortcut, emoji)
            }
        }
    }

    /** Your text for a shortcut. Not on the lock screen, where "addr" would hand out your address. */
    private fun shortcutFor(typed: String): String? = if (lockScreen) null else Shortcuts.get(this).find(typed)

    /** The emoji whose name is [typed] in one of the languages in use, unless you [removed] it. Runs on the word thread. */
    private fun emojiFor(typed: String, langs: List<String>, removed: Set<String>): String? {
        if (langs.isEmpty() || typed.length < EmojiWords.MIN_SUGGEST) return null
        val ok = EmojiSuggestable.get(this)
        for (l in langs) EmojiWords.get(this, l)?.suggest(typed) { it in ok && it !in removed }?.let { return it }
        return null
    }

    /**
     * Fills the strip: what was typed, then the best guesses. A shortcut's text takes the middle
     * slot. An emoji for the word takes the last slot, unless autocorrect is about to use it.
     */
    private fun showSuggestions(typed: String, cands: List<Candidate>, fix: String?, locked: Boolean, shortcut: String?, emoji: String?) {
        val words = ArrayList<String>(SuggestionStrip.SLOTS)
        words += typed
        if (shortcut != null) words += Chars.applyCase(typed, shortcut, locked)
        for (cand in cands) {
            if (words.size == SuggestionStrip.SLOTS) break
            val w = Chars.applyCase(typed, cand.word, locked)
            if (words.none { it == w } && !cand.word.equals(typed, ignoreCase = false)) words += w
        }
        // A fix the list doesn't offer as a word of its own ("week day" for "weekbday") goes in
        // the middle, so what space is about to do is always on show.
        val fixShown = fix?.let { Chars.applyCase(typed, it, locked) }
        if (fixShown != null && fixShown !in words) {
            words.add(minOf(1, words.size), fixShown)
            while (words.size > SuggestionStrip.SLOTS) words.removeAt(words.size - 1)
        }
        val highlight = if (fixShown == null) -1 else words.indexOf(fixShown).takeIf { it > 0 } ?: -1
        if (emoji != null) {
            val shown = recents.toned(emoji)
            val last = SuggestionStrip.SLOTS - 1
            val slot = if (words.size < SuggestionStrip.SLOTS) words.size else last
            if (slot != highlight && !(shortcut != null && slot == 1)) {
                if (slot < words.size) words[slot] = shown else words += shown
                emojiOffer = shown
                emojiOfferBase = emoji
                emojiOfferSlot = slot
            }
        }
        strip?.show(words, highlight)
    }

    /** What autocorrect would put in place of [typed], from the last suggestions when they match. */
    override fun autocorrection(typed: String, name: Boolean): String? {
        // A shortcut is a word you made up on purpose: autocorrect leaves it alone.
        if (shortcutFor(typed) != null) return null
        if (typed == lastWord) return lastAuto
        val c = corrector() ?: return null
        return c.autocorrection(typed, c.suggest(typed, prefs.swearWords), prefs.capitalI, name)
    }

    /** A word went in exactly as tapped out. Learned only with the switch on, outside incognito and private fields. */
    override fun learn(word: String) {
        val allowed = prefs.learn && !incognito() && field.allowsLearning && !lockScreen
        if (!allowed) return
        val c = corrector() ?: return
        if (LearnedWords.get(this).typedInFull(word, true, c.inList(word))) correctorKey = ""
    }

    /** Lock screen up: nothing is learned or counted there. */
    private fun locked(): Boolean = try {
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    } catch (_: Exception) {
        true
    }

    /** A word you meant to put in (see [Composer]): counted for common words, when that's on. */
    override fun used(word: String) {
        if (!prefs.commonWords || incognito() || !field.allowsLearning || lockScreen) return
        // Only real words, from the lists or learned: a name or code typed once isn't kept.
        val c = corrector() ?: return
        if (!WordCounts.countable(word) || !c.inList(word)) return
        CommonWords.get(this).used(word)
    }

    // ---- Keys ----

    override fun pressed(k: PlacedKey, slid: Boolean) {
        val kv = keys ?: return
        if (!slid) Haptics.key(kv, prefs.vibrate)
        kv.pressed.clear()
        kv.pressed += k
        if (prefs.bubbles && field.allowsBubbles && k.key.kind == Kind.CHAR) {
            kv.preview.show(k, kv.labelOf(k.key))
        } else {
            kv.preview.hide()
        }
        kv.invalidate()
        kv.invalidateOverlay()
    }

    override fun released() {
        val kv = keys ?: return
        if (kv.pressed.isEmpty() && kv.preview.key == null) return
        kv.pressed.clear()
        kv.preview.hide()
        kv.invalidate()
        kv.invalidateOverlay()
    }

    override fun tap(k: PlacedKey) {
        val key = k.key
        if (searching && searchKey(key)) return
        when (key.kind) {
            Kind.CHAR -> type(if (key.isLetter && shift.upper) key.shifted() else key.output, key.isLetter)
            Kind.SPACE -> {
                composer.space(Touch.now())
                if (page != Page.BASE) toPage(Page.BASE)
            }
            Kind.ENTER -> {
                composer.enter()
                if (page != Page.BASE) toPage(Page.BASE)
            }
            Kind.BACKSPACE -> composer.backspace()
            Kind.SHIFT -> {
                shift.tap(Touch.now())
                keys?.shift = shift.state
                keys?.invalidate()
                keys?.accessibility?.invalidateAll()
                return
            }
            Kind.SYMBOLS -> toPage(Page.SYMBOLS)
            Kind.SYMBOLS_MORE -> toPage(Page.SYMBOLS_MORE)
            Kind.LETTERS -> toPage(Page.BASE)
            Kind.ONE_HANDED_FLIP -> {
                OneHanded.flip(prefs)
                showLayout()
            }
            Kind.ONE_HANDED_EXIT -> {
                OneHanded.set(prefs, Mode.DOCKED)
                showLayout()
            }
        }
        updateShift()
    }

    private fun type(text: String, letter: Boolean) {
        composer.text(text, shift.locked)
        if (letter) shift.typed()
    }

    private fun toPage(p: Page) {
        page = p
        showLayout()
        updateShift()
    }

    override fun popupPicked(text: String) {
        when (text) {
            Key.ACTION_SETTINGS -> {
                openSettings()
                return
            }
            Key.ACTION_EMOJI -> {
                openEmoji()
                return
            }
        }
        if (searching) {
            searchType(text)
            return
        }
        type(text, text.length == 1 && text[0].isLetter())
        updateShift()
    }

    override fun popupOpened() {
        keys?.let { Haptics.longPress(it, prefs.vibrate) }
    }

    override fun longPress(k: PlacedKey): Boolean {
        val kv = keys ?: return false
        return when {
            k.key.kind == Kind.SPACE -> {
                Haptics.longPress(kv, prefs.vibrate)
                openMenu()
                true
            }
            k.key.longPressSettings -> {
                Haptics.longPress(kv, prefs.vibrate)
                openSettings()
                true
            }
            else -> false
        }
    }

    override fun backspaceRepeat() {
        if (searching) {
            searchBackspace()
            return
        }
        composer.backspace()
        updateShift()
    }

    override fun cursor(steps: Int) {
        if (!searching) composer.cursor(steps)
    }

    override fun selectWords(words: Int) {
        if (!searching) composer.selectWords(words)
    }

    override fun deleteSelectedWords() {
        if (searching) {
            query.setLength(0)
            updateSearch()
            return
        }
        composer.deleteSelectedWords()
        updateShift()
    }

    override fun cancelSelectedWords() = composer.cancelSlide()

    // ---- Swipe ----

    private fun swipeOn(): Boolean = prefs.swipe && field.allowsSwipe && page == Page.BASE &&
        (field.kind == FieldKind.TEXT)

    /**
     * The decoder for the keys on screen right now. Its index of words by first and last key is
     * built on the word thread, so the first swipe after a layout change never waits for it. It
     * is kept while the letters stay where they are, so a trip to ?123 or a new field doesn't
     * build it again, and dropped as soon as they move: matching a swipe against another
     * language's keys only gives wrong words.
     */
    private fun prepareDecoder() {
        if (!prefs.swipe) dropDecoder()
        if (!swipeOn()) return
        val plan = keys?.plan ?: return
        val langs = wordLanguages()
        val dicts = langs.mapNotNull { Dictionaries.get(it) }
        if (dicts.isEmpty() || dicts[0].language != prefs.language) {
            dropDecoder()
            return
        }
        // The lists themselves, not only their languages: one that was let go and loaded again is a new one.
        val key = dicts.joinToString(",") { it.language + "@" + System.identityHashCode(it) } + "|" + plan.lettersId()
        if (key == decoderKey) return
        decoder = null
        decoderKey = key
        val keyMap = KeyMap.of(baseLayout(), plan)
        Dictionaries.onWorker {
            val d = SwipeDecoder(dicts, keyMap)
            main.post { if (decoderKey == key) decoder = d }
        }
    }

    private fun dropDecoder() {
        decoder = null
        decoderKey = ""
    }

    override fun swipeAllowed(): Boolean = !searching && swipeOn() && decoder != null

    override fun swipeMoved(x: Float, y: Float) {
        trail?.add(x, y)
    }

    override fun swiped(xs: FloatArray, ys: FloatArray) {
        trail?.lift()
        val d = decoder ?: return
        val unit = keys?.plan?.unit ?: return
        val kx = FloatArray(xs.size) { xs[it] / unit }
        val ky = FloatArray(ys.size) { ys[it] / unit }
        val gen = fieldGen
        val swear = prefs.swearWords
        val removed = RemovedWords.get(this).all().toSet()
        Dictionaries.onWorker {
            val found = d.decode(kx, ky, 8).filter { it.word.lowercase() !in removed }
            main.post {
                // Every swipe gets typed, in order, even when the next one started before this one was worked out.
                if (gen != fieldGen || found.isEmpty()) return@post
                val upper = shift.state
                fun cased(w: String) = when (upper) {
                    Shift.State.LOCK -> w.map { Key.shiftText(it.toString()) }.joinToString("")
                    Shift.State.ONE, Shift.State.AUTO -> Chars.capitalize(w)
                    Shift.State.OFF -> w
                }
                // The word you swiped goes in whatever it is; only the alternatives follow the swear-word switch.
                val best = found.first()
                val alts = found.drop(1).filter { swear || !it.offensive }.take(SuggestionStrip.SLOTS - 1)
                composer.swipe(cased(best.word))
                if (upper != Shift.State.LOCK) shift.typed()
                strip?.show((listOf(best) + alts).map { cased(it.word) }, 0)
                updateShift()
            }
        }
    }

    // ---- Accessibility ----

    override fun describe(k: PlacedKey): String {
        val key = k.key
        return when (key.kind) {
            Kind.SHIFT -> getString(
                when (shift.state) {
                    Shift.State.OFF -> R.string.cd_shift
                    Shift.State.LOCK -> R.string.cd_caps_lock
                    else -> R.string.cd_shift_on
                },
            )
            Kind.BACKSPACE -> getString(R.string.cd_backspace)
            Kind.SPACE -> getString(R.string.cd_space) + ", " + keys?.spaceLabel.orEmpty()
            Kind.ENTER -> getString(
                when (field.enter) {
                    Enter.SEARCH -> R.string.cd_search
                    Enter.SEND -> R.string.cd_send
                    Enter.NEXT -> R.string.cd_next
                    Enter.DONE -> R.string.cd_done
                    Enter.GO -> R.string.cd_go
                    Enter.PREVIOUS -> R.string.cd_previous
                    Enter.NEWLINE -> R.string.cd_enter
                },
            )
            Kind.SYMBOLS -> getString(R.string.cd_symbols)
            Kind.SYMBOLS_MORE -> getString(R.string.cd_more_symbols)
            Kind.LETTERS -> getString(R.string.cd_letters)
            Kind.ONE_HANDED_FLIP -> getString(R.string.cd_flip)
            Kind.ONE_HANDED_EXIT -> getString(R.string.cd_one_handed_off)
            Kind.CHAR -> when (key.output) {
                "," -> getString(R.string.cd_comma)
                "." -> getString(R.string.cd_period)
                else -> keys?.labelOf(key) ?: key.label
            }
        }
    }

    override fun typeFromAccessibility(k: PlacedKey) {
        keys?.let { Haptics.key(it, prefs.vibrate) }
        tap(k)
    }

    // ---- Strip, tools, editing panel, language menu ----

    override fun buttonFeedback(v: View) = Haptics.key(v, prefs.vibrate)

    override fun toolsPressed() {
        val s = strip ?: return
        // The mic only exists once a voice keyboard is picked, and only while it is still enabled.
        tools?.setShown(ToolsRow.Tool.VOICE, VoiceHandoff.picked(this, prefs.voiceIme) != null)
        s.setToolsOpen(!s.toolsOpen)
    }

    override fun pastePressed() {
        composer.settle()
        Paste.paste(this, currentInputConnection)
    }

    override fun picked(slot: Int, word: String) {
        val offer = emojiOffer
        if (offer != null && slot == emojiOfferSlot && word == offer) {
            // The word stays and the emoji goes after it: "pizza 🍕".
            val typed = composer.word.toString()
            recents.used(offer)
            composer.pick(if (typed.isEmpty()) offer else "$typed $offer", slot)
            updateShift()
            return
        }
        if (composer.swiped) {
            composer.swapSwiped(word)
            return
        }
        composer.pick(word, slot)
        updateShift()
    }

    /** Long-press on a suggestion: never suggest it again. */
    override fun removeAsked(word: String) {
        keys?.let { Haptics.longPress(it, prefs.vibrate) }
        // An emoji is removed whatever skin tone it was shown in.
        val gone = if (word == emojiOffer) emojiOfferBase ?: word else word
        RemovedWords.get(this).add(gone)
        if (prefs.commonWords) CommonWords.get(this).forget(gone)
        correctorKey = ""
        // A swiped word's alternatives aren't worked out again, so this one is taken off the strip here.
        if (composer.swiped) strip?.let { it.show(it.words - word, 0) } else wordChanged()
    }

    override fun tool(t: ToolsRow.Tool, v: View) {
        buttonFeedback(v)
        when (t) {
            ToolsRow.Tool.EDIT -> openEditing()
            ToolsRow.Tool.EMOJI -> openEmoji()
            ToolsRow.Tool.SETTINGS -> openSettings()
            ToolsRow.Tool.ONE_HANDED -> {
                OneHanded.toggle(prefs)
                showLayout()
            }
            ToolsRow.Tool.FLOATING -> {
                OneHanded.set(prefs, if (mode() == Mode.FLOATING) Mode.DOCKED else Mode.FLOATING)
                showLayout()
            }
            ToolsRow.Tool.VOICE -> {
                strip?.setToolsOpen(false)
                if (!VoiceHandoff.switchTo(this, prefs.voiceIme)) prefs.voiceIme = ""
                return
            }
        }
        strip?.setToolsOpen(false)
    }

    private fun openEditing() {
        val p = panel ?: return
        closeClips()
        closeEmoji()
        editing = true
        p.reset()
        syncPanelHeight()
        p.visibility = View.VISIBLE
        keys?.visibility = View.INVISIBLE
    }

    private fun closeEditing() {
        if (!editing && panel?.visibility == View.GONE) return
        editing = false
        panel?.visibility = View.GONE
        keys?.visibility = View.VISIBLE
    }

    override fun edit(a: EditingPanel.Action, select: Boolean, v: View) {
        Haptics.key(v, prefs.vibrate)
        when (a) {
            EditingPanel.Action.LEFT -> composer.move(KeyEvent.KEYCODE_DPAD_LEFT, select)
            EditingPanel.Action.RIGHT -> composer.move(KeyEvent.KEYCODE_DPAD_RIGHT, select)
            EditingPanel.Action.UP -> composer.move(KeyEvent.KEYCODE_DPAD_UP, select)
            EditingPanel.Action.DOWN -> composer.move(KeyEvent.KEYCODE_DPAD_DOWN, select)
            EditingPanel.Action.HOME -> composer.move(KeyEvent.KEYCODE_MOVE_HOME, select)
            EditingPanel.Action.END -> composer.move(KeyEvent.KEYCODE_MOVE_END, select)
            EditingPanel.Action.SELECT -> {}
            EditingPanel.Action.SELECT_ALL -> appEdit(android.R.id.selectAll)
            EditingPanel.Action.CUT -> appEdit(android.R.id.cut)
            EditingPanel.Action.COPY -> appEdit(android.R.id.copy)
            EditingPanel.Action.PASTE -> pastePressed()
            EditingPanel.Action.BACKSPACE -> composer.backspace()
            EditingPanel.Action.CLOSE -> closeEditing()
        }
    }

    /** One of the app's own menu actions (select all, cut, copy), with the word being typed ended first. */
    private fun appEdit(id: Int) {
        composer.settle()
        currentInputConnection?.performContextMenuAction(id)
    }

    // ---- Clipboard history ----

    /** The history button shows with history on, outside password fields, and never on the lock screen. */
    private fun historyAllowed(): Boolean = prefs.clipHistory && !field.password && !locked()

    override fun historyPressed() {
        if (clips?.visibility == View.VISIBLE) {
            closeClips()
            return
        }
        if (!historyAllowed()) return
        closeEditing()
        closeEmoji()
        keys?.touch?.cancelAll()
        strip?.setToolsOpen(false)
        syncPanelHeight()
        showClips()
        clips?.visibility = View.VISIBLE
        keys?.visibility = View.INVISIBLE
        strip?.setHistoryOpen(true)
    }

    private fun showClips() {
        clips?.show(history.shown())
    }

    private fun closeClips() {
        val c = clips ?: return
        if (c.visibility == View.GONE) return
        c.visibility = View.GONE
        keys?.visibility = View.VISIBLE
        strip?.setHistoryOpen(false)
    }

    override fun clipPicked(text: String) {
        closeClips()
        composer.text(text)
        updateShift()
    }

    override fun clipPin(c: Clip, on: Boolean) {
        history.pin(c, on)
        showClips()
    }

    override fun clipDelete(c: Clip) {
        history.delete(c)
        showClips()
    }

    override fun clipClear() {
        history.clearUnpinned()
        showClips()
    }

    override fun clipClose() = closeClips()

    // ---- Emoji ----

    private fun openEmoji() {
        val ep = emojis ?: return
        closeEditing()
        closeClips()
        closeMenu()
        keys?.touch?.cancelAll()
        strip?.setToolsOpen(false)
        syncPanelHeight()
        ep.visibility = View.VISIBLE
        keys?.visibility = View.INVISIBLE
        val lang = prefs.language
        Dictionaries.onWorker {
            val groups = EmojiData.load(this)
            EmojiWords.get(this, lang)
            main.post { if (ep.visibility == View.VISIBLE) ep.show(groups, recents) }
        }
    }

    private fun closeEmoji() {
        val ep = emojis ?: return
        if (ep.visibility == View.GONE) return
        ep.visibility = View.GONE
        keys?.visibility = View.VISIBLE
    }

    override fun emojiPicked(text: String) {
        composer.text(text)
    }

    override fun emojiBackspace() {
        composer.backspace()
    }

    override fun emojiClose() {
        closeEmoji()
        updateShift()
    }

    // ---- Emoji search ----

    /** Opens the search: the letter keys come back and type into it, the strip makes way. */
    override fun emojiSearch() {
        val sb = searchBar ?: return
        closeEmoji()
        searching = true
        query.setLength(0)
        page = Page.BASE
        shift.reset()
        strip?.visibility = View.GONE
        sb.visibility = View.VISIBLE
        showLayout()
        updateShift()
        updateSearch()
    }

    /** Leaves the search. With [toBoard], back to the emoji board; otherwise to the keys. */
    private fun closeSearch(toBoard: Boolean) {
        if (!searching) return
        searching = false
        query.setLength(0)
        searchBar?.visibility = View.GONE
        strip?.visibility = View.VISIBLE
        page = Page.BASE
        showLayout()
        updateShift()
        if (toBoard) openEmoji()
    }

    /** A key while searching. Returns false for keys that work as usual (shift, symbols). */
    private fun searchKey(key: Key): Boolean {
        when (key.kind) {
            Kind.CHAR -> searchType(if (key.isLetter && shift.upper) key.shifted() else key.output)
            Kind.SPACE -> if (query.isNotEmpty() && query.last() != ' ') searchType(" ")
            Kind.BACKSPACE -> searchBackspace()
            Kind.ENTER -> closeSearch(true)
            else -> return false
        }
        if (key.isLetter) shift.typed()
        updateShift()
        return true
    }

    private fun searchType(text: String) {
        if (query.length >= MAX_QUERY) return
        query.append(text)
        updateSearch()
    }

    private fun searchBackspace() {
        if (query.isEmpty()) return
        val n = if (query.length >= 2 && Character.isSurrogatePair(query[query.length - 2], query[query.length - 1])) 2 else 1
        query.setLength(query.length - n)
        updateSearch()
    }

    /** Searches the keyboard's language first, then English, and shows what it found. */
    private fun updateSearch() {
        val sb = searchBar ?: return
        val q = query.toString()
        val lang = prefs.language
        Dictionaries.onWorker {
            val found = if (q.isBlank()) {
                null
            } else {
                val ok = EmojiData.all(this)
                val out = LinkedHashSet<String>()
                for (l in listOf(lang, "en").distinct()) {
                    EmojiWords.get(this, l)?.search(q)?.forEach { if (it in ok) out += it }
                }
                out.toList()
            }
            EmojiWords.get(this, lang)
            main.post {
                if (!searching || q != query.toString()) return@post
                val list = (found ?: recents.list).map { recents.toned(it) }
                sb.show(q, list) { e -> EmojiWords.loaded(lang)?.name(e) ?: EmojiWords.loaded("en")?.name(e) ?: e }
            }
        }
    }

    override fun searchPicked(emoji: String) {
        recents.used(emoji)
        composer.text(emoji)
    }

    override fun searchClose() = closeSearch(true)

    private fun openMenu() {
        val m = menu ?: return
        keys?.touch?.cancelAll()
        m.fill(pal, prefs.languages, prefs.language, prefs.incognito)
        m.visibility = View.VISIBLE
    }

    private fun closeMenu() {
        menu?.visibility = View.GONE
    }

    override fun menuClosed() = closeMenu()

    override fun languagePicked(lang: String) {
        prefs.current = lang
        closeMenu()
        Languages.announce(this, lang)
        languageChanged()
    }

    override fun incognitoToggled(on: Boolean) {
        prefs.incognito = on
        closeMenu()
        keys?.spaceLabel = spaceLabel()
        keys?.invalidate()
        // Learned words come and go from the strip with it.
        wordChanged()
    }

    private fun openSettings() {
        try {
            startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } catch (_: Exception) {
        }
        requestHideSelf(0)
    }

    // ---- Floating ----

    override fun floatMoved(fx: Float, fy: Float) {
        prefs.floatX = fx
        prefs.floatY = fy
    }

    override fun dockPressed() {
        keys?.let { Haptics.key(it, prefs.vibrate) }
        OneHanded.set(prefs, Mode.DOCKED)
        showLayout()
    }

    companion object {
        const val MAX_QUERY = 40

        /** Learned words count as real words, about as common as an everyday word. */
        const val LEARNED_FREQUENCY = 120
    }
}
