/*
 * CorkKeys, a private keyboard for Android.
 * Copyright (C) 2026 CorkKeys contributors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
package io.github.nullangst.corkkeys

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.UserManager
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Text shortcuts: the list, with Add at the top. Tap one to change or delete it. */
class ShortcutsActivity : Activity() {
    private lateinit var pal: Palette
    private lateinit var scroll: ScrollView
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply { addView(list) }
        setContentView(scroll)
        Ui.hideFromRecents(this)
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun str(id: Int) = getString(id)

    private fun add(v: View) = list.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

    private fun unlocked(): Boolean = try {
        getSystemService(UserManager::class.java)?.isUserUnlocked != false
    } catch (_: Exception) {
        false
    }

    private fun build() {
        pal = Themes.palette(this, Prefs.open(this).theme)
        Ui.edgeToEdge(this, scroll, pal)
        scroll.setBackgroundColor(pal.bg)
        list.removeAllViews()
        add(Ui.title(this, pal, str(R.string.shortcuts_title)))
        add(Ui.note(this, pal, str(R.string.shortcuts_intro)))
        if (!unlocked()) {
            add(Ui.note(this, pal, str(R.string.shortcuts_locked)))
            return
        }
        val all = Shortcuts.get(this).all()
        add(Ui.row(this, pal, str(R.string.shortcuts_add), null) { edit(null, "") })
        if (all.isEmpty()) add(Ui.note(this, pal, str(R.string.shortcuts_none)))
        for ((k, v) in all) add(Ui.row(this, pal, k, v.replace('\n', ' ').take(PREVIEW)) { edit(k, v) })
        list.addView(View(this), LinearLayout.LayoutParams(1, Ui.dp(this, 24f)))
    }

    /** The add or change dialog. [key] is null for a new one. */
    private fun edit(key: String?, text: String) {
        val pad = Ui.dp(this, 20f)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, Ui.dp(this@ShortcutsActivity, 8f), pad, 0)
        }
        fun label(id: Int) = TextView(this).apply {
            this.text = str(id)
            textSize = 13f
            setTextColor(pal.textDim)
        }
        val keyField = EditText(this).apply {
            setText(key.orEmpty())
            hint = str(R.string.shortcuts_key_hint)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setTextColor(pal.text)
        }
        val textField = EditText(this).apply {
            setText(text)
            hint = str(R.string.shortcuts_text_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 6
            setTextColor(pal.text)
        }
        val error = TextView(this).apply {
            textSize = 13f
            setTextColor(pal.accent)
            visibility = View.GONE
        }
        box.addView(label(R.string.shortcuts_key))
        box.addView(keyField)
        box.addView(label(R.string.shortcuts_text))
        box.addView(textField)
        box.addView(error)
        val b = AlertDialog.Builder(this, Themes.dialogTheme(pal))
            .setTitle(if (key == null) R.string.shortcuts_add else R.string.shortcuts_edit)
            .setView(box)
            .setPositiveButton(R.string.shortcuts_save, null)
            .setNegativeButton(android.R.string.cancel, null)
        if (key != null) {
            b.setNeutralButton(R.string.words_delete) { _, _ ->
                Shortcuts.get(this).remove(key)
                build()
            }
        }
        val dlg = b.show()
        // Checked before closing, so a bad shortcut keeps what was typed.
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val k = Shortcuts.normalize(keyField.text.toString())
            val t = textField.text.toString().trim()
            val all = Shortcuts.get(this)
            val problem = when {
                !Shortcuts.valid(k) -> R.string.shortcuts_bad_key
                t.isEmpty() -> R.string.shortcuts_no_text
                t.length > Shortcuts.MAX_TEXT -> R.string.shortcuts_too_long
                !k.equals(key, ignoreCase = true) && all.find(k) != null -> R.string.shortcuts_taken
                else -> 0
            }
            if (problem != 0) {
                error.text = str(problem)
                error.visibility = View.VISIBLE
                return@setOnClickListener
            }
            if (!all.put(k, t, key)) {
                error.text = str(R.string.shortcuts_not_saved)
                error.visibility = View.VISIBLE
                return@setOnClickListener
            }
            dlg.dismiss()
            build()
        }
    }

    companion object {
        private const val PREVIEW = 80
    }
}
