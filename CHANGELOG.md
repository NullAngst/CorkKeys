# Changelog

Format: [Better Changelogs](https://github.com/NullAngst/Better_Changelogs)

## 2027.01.01 - v1.7.0 - Autocorrect and spell check overhaul, encrypted word files - Release [here](https://github.com/NullAngst/CorkKeys/releases/tag/v1.7.0)

* SECURITY: Changed learned words, removed words and text shortcuts to be saved encrypted, AES-256-GCM with an Android Keystore key, like clipboard history already was. They were plain text in the app's private storage. The old files are moved over and deleted the first time the keyboard starts
* SECURITY: Fixed personal words showing on the lock screen. Learned words, common words and text shortcuts stay out of the strip there, so a shortcut for your address can't be read by whoever holds the phone
* SECURITY: Changed learned words and common words to skip email and web address fields, and fields where the app asks keyboards not to suggest. That is how apps mark user names, one-time codes and a wallet's recovery words. Suggestions and autocorrect still show there, as before
* SECURITY: Fixed copied files and images being opened to look for text in them, by clipboard history and by Paste in apps that can't paste by themselves. Another app could have hung the keyboard or filled its memory that way. Only the copied text, or a copied web link, is read now, and copies over 100,000 characters stay out of the history
* Fixed "15th" turning into "15to". Letters straight after a number are never suggested for, corrected or learned: 1st, 2nd, 5pm, 20k, 16gb, 6ft
* Fixed autocorrect inside web addresses, email addresses, file names, paths, @names, #tags and --options. A word corrected before a dot goes back to what you typed when a letter follows, so github.com stays github.com
* Fixed autocorrect depending on how many endings a word has. Completions could push the right fix out, so "wil", "peopl" and "tomorro" were never corrected, and common words could tip "th" into "to"
* Fixed names being corrected into other words. A word you give a capital in the middle of a sentence is only fixed for swapped letters, a missing accent or a known misspelling
* Fixed abbreviations being corrected or put in capitals: lol, idk, btw, ngl, TBH, NFS and the like stay as typed. So do sooo and yesss, and OPNsense and LaTeX
* Fixed "iphone" at the start of a sentence becoming "IPhone"
* Fixed the apostrophe of "the dogs' bowls" and a closing single quote being swallowed
* Fixed "cant", "wont", "whats", "hes" and "shes" being left alone, since the source list has them as words. Along with about 250 more rare words and lower-case names that are nearly always a slip ("calender", "hows", "english"), they are corrected now
* Fixed fixes with a hyphen nobody asked for: "goin" became "go-in" and "infact" became "in-fact"
* Fixed typing two capitals fast (shift, O, shift, P) turning on caps lock
* Fixed the last word coming back into a chat's empty box when you type on within half a second of sending, in apps that clear the box by themselves
* Fixed the spell checker underlining words with a curly apostrophe (don’t), owners (Jellyfin's), compounds (well-known), web addresses and abbreviations
* Added about 1,800 everyday words the source lists miss: chat, phones and computers, newer names, and British spellings, so "colour" is left alone
* Added about 880 known misspellings with the word that was meant, for the ones no count of typos explains: wich, calender, noone, rythm
* Added fixes for a missed space: "alot", "ofcourse", "thisis"
* Added autocorrect on a new line, the same as on space. Enter keys that send or search still send what you typed
* Changed how autocorrect weighs a typo. Long words need less proof than short ones, a letter typed on top of its neighbour costs less, and a wrong first letter costs more. On made-up English slips it had not been tuned on, it fixes 86% (74% before) and gets 7% wrong (11% before)
* Changed an undone autocorrect to stay undone until the field closes. Before, moving the cursor forgot it
* Changed the spell checker to accept words from every language that is on, with "Two languages at once" on, and to put the fix autocorrect would pick first
* Changed emoji used while incognito or in a password field to stay out of the recent row, and the skin tone picked there to be forgotten
* Changed Recents to show no picture of the shortcuts and "Your words" screens, on Android 13 and later
* Added unit tests that type about 650 phrases and 430 misspellings through the real composer and word lists. New ones go in app/src/test/resources/typing

Why: A bug report that 15th became 15to. Typing everyday things through the keyboard, in tests and on an emulator, turned up the rest.

## 2026.12.23 - v1.6.0 - Typing, swipe, clipboard and spell checker fixes - Release [here](https://github.com/NullAngst/CorkKeys/releases/tag/v1.6.0)

* SECURITY: Fixed saved clips outliving their hour. A clip only left memory and the encrypted file when you opened the clipboard panel, so one you copied and forgot could sit there for days. Clips now go when their hour is up, or the next time the keyboard opens if the phone was asleep or locked
* Fixed letters landing in the wrong place with suggestions on. After an arrow, a paste or a cut from the editing panel, or a tap elsewhere in the text right after a letter, the next letter still went to the old word
* Fixed Paste replacing the word being typed in apps that can't paste by themselves
* Fixed autocorrect rewriting words you didn't type: putting the cursor after a word that was already there and pressing space could change it. Only words you type or edit are corrected now
* Fixed typing on after undoing an autocorrect. The restored word is the current word again, before that the letters you added were corrected as a word of their own
* Fixed a backspace slide that Android cancels, with a back gesture for example. The words stayed selected, and the next slide deleted text at the old position
* Fixed sliding on backspace with text selected: it deleted words in front of the selection without showing them. They join the selection now, so you see what will go
* Fixed the first space after picking a suggestion and moving the cursor being swallowed
* Fixed lost and swapped keys in fast typing. A key already held for the next letter was dropped in apps that restart the field on every letter, and a letter could overtake a space, enter or backspace pressed just before it
* Fixed switching the language while the keyboard is open with one language at a time, or with swipe on and suggestions off. The new language's words weren't loaded, and swipes were matched against the old language's keys until the next field
* Fixed swipes being matched against the wrong key positions after a rotation, beside a camera cutout for example, and a word going missing when the next swipe started before it was worked out
* Fixed arrows and enter reaching apps as if from a hardware keyboard, which some apps answer with focus outlines or by sending the message
* Fixed the spell checker going quiet in every app once one text field using it closed
* Fixed common words losing what was counted since the last save when the phone was locked with the keyboard open
* Fixed the floating keyboard opening in the corner instead of where you left it when you switch to it from full width
* Fixed long-press to remove a suggestion doing nothing on emoji, on two-word fixes like "week day" and on a swiped word's alternatives
* Fixed a held backspace or arrow in the emoji board or editing panel going on in the next field when the first one closes
* Changed picking a suggestion in front of a comma, period or closing bracket: no space goes in between
* Changed the swipe index to be kept while the letters stay where they are, so a trip to ?123 or a new field no longer builds it again
* Changed switching suggestions and swipe off to free the word lists' memory right away
* Changed the Privacy page to say that nothing you type is written anywhere while learned and common words are off, since with them on the words are
* Changed changes.md to CHANGELOG.md in the Better Changelogs format, with each release's tag on its entry

Why: A code review of the whole app turned these up.

## 2026.12.11 - v1.5.0 - Long-press fix, speed-ups and bug fixes - Release [here](https://github.com/NullAngst/CorkKeys/releases/tag/v1.5.0)

* Long-press and release always types the key's symbol now: @ on a, < on u, { on o, the comma on the period key. It gave an accent instead on keys whose popup has two rows (a, o, the period key), and on keys near the right edge whose popup had to shift left to fit (u, i, o and others)
* The symbol sits in the row right above the key, nearest the finger. On keys near the right edge the popup runs leftwards from the key instead of being pushed off it, and a second row of accents goes above the first instead of between the first row and the key
* The pick follows how far the finger slides from where the popup opened, one cell per cell width, so it can't jump to a different entry before you move
* A long-press popup gives the firmer long-press vibration when it opens, like the language menu does
* An encrypted file that can never be read (damaged, or its Keystore key gone) is deleted and started fresh. Before, clipboard history and common words would stop saving for good and retry the read on every copy
* Switching the system between light and dark while the keyboard is up repaints Material You and the navigation bar right away, instead of at the next text field
* Faster autocorrect and suggestions: the "are these keys neighbours" check the corrector runs for every letter of every word it looks at is worked out once per layout, not with map lookups each time
* Faster swipe: distances use a plain square root instead of hypot, which is several times slower on Android and runs about 200 times for every candidate word a swipe scores. The scoring scratch arrays are per swipe, with no lock
* Emoji search no longer rebuilds the set of every emoji on each letter typed
* LongPressPopupTest: every popup key on every layout, portrait and landscape, shift on and off, types its first entry when released without sliding, and one cell of slide picks the next

Why: Bug report that long-pressing a gave an accented a instead of @. The rest came out of a code review.

## 2026.11.30 - v1.4.0 - Common words, voice keyboard fix - Release [here](https://github.com/NullAngst/CorkKeys/releases/tag/v1.4.0)

* "Learn my common words" on the Privacy page, off by default: counts how often you use each word (typed in full, swiped and kept, or picked, and only words from the lists), and adds up to 40 points to that word in suggestions and autocorrect, about half of one typo. Counts fade by half every three weeks, top 2000 kept, saved AES-256-GCM encrypted with their own Keystore key
* "Clear common words" on the Privacy page deletes them all; switching off deletes them too. "Your words" lists the top 100 with tap to forget
* Never counted in password fields, incognito or on the lock screen
* Voice keyboard: the list of other keyboards was always empty on Android 11 and later. The manifest now declares it looks for keyboards (a queries entry, not a permission), so FUTO Voice Input and the rest show up
* Device tests for the voice keyboard list, "kbowing" autocorrecting to "knowing" by taps, and the common-words file being encrypted

Why: Requested after a typo went to a word nobody uses. The voice keyboard setting said no other keyboard was enabled with four of them on.

## 2026.11.29 - v1.3.0 - Autocorrect fixes - Release [here](https://github.com/NullAngst/CorkKeys/releases/tag/v1.3.0)

* Autocorrect fixes a letter hit instead of the space bar: "weekbday" becomes "week day". Only c, v, b, n and m count, the keys right above the space bar, and both halves have to be common words. The fix shows highlighted in the strip before space applies it, and backspace undoes it like any other correction
* New "Capitalize i" switch, off by default: autocorrect no longer turns a lone "i" into "I" or "im" into "I'm", it gives "i'm"
* "Suggestions in no-suggestion fields" is now "Suggestions in every app" and on by default, so suggestions and autocorrect work in apps that mark their text fields as no-suggestion, which Gboard ignores. Password fields are still left alone

Why: Bug reports. Autocorrect did nothing for "weekbday", since the nearest one-word fix ("weekday") costs a full edit and never cleared the bar. Lower-case "i" was getting capitalized. Autocorrect was missing in Instagram and Gemini.

## 2026.11.28 - v1.2.0 - Emoji search, emoji suggestions, text shortcuts - Release [here](https://github.com/NullAngst/CorkKeys/releases/tag/v1.2.0)

* Emoji search from a magnifier on the emoji board. The letter keys type into it; it matches names and keywords in the keyboard's language and English, ignoring case and accents. With nothing typed it shows recent emoji
* Emoji suggestions, on by default: when the typed word is an emoji's whole name ("pizza", "Hund", "fuego") the emoji takes the last slot of the strip and goes in after the word. The symbols group and emoji the phone can't draw are never offered
* Text shortcuts: a new settings screen to add, change and delete them. A shortcut's text shows in the middle of the strip, autocorrect never changes a shortcut, and they're kept in credential-encrypted storage
* TalkBack reads emoji names in the keyboard's language
* tools/convert_emoji_words.py builds the names and keywords from Unicode CLDR, plus a maintenance step for it

Why: Requested after the clipboard history and emoji release. Emoji suggestions only match whole names because keyword matching offered an emoji on about one in three of the most common words in each language.

## 2026.11.28 - v1.1.0 - Clipboard history and emoji - Release [here](https://github.com/NullAngst/CorkKeys/releases/tag/v1.1.0)

* Clipboard history, off by default and switched on on the Privacy page, with its own button next to Paste: every copy kept in memory for an hour, pinned clips kept until deleted, Clear for the unpinned ones
* "Saved across restarts" setting: none, 1, 3, 5, 10, 20 or 50 of the newest clips (5 by default) plus every pinned clip are saved, AES-256-GCM encrypted with an Android Keystore key, in credential-encrypted storage
* History skips copies marked sensitive (password managers), records nothing while incognito, hides in password fields and on the lock screen, and deletes everything when switched off
* Emoji board from Unicode 17.0: one scroll of every group with tabs, recently used first, skin tones on long-press, emoji the phone's font can't draw left out, TalkBack reads each emoji's name
* The comma key shows a small :) and its long-press offers settings and emoji; an "Emoji on the comma key" setting puts it back to settings only. Emoji are also in the tools row
* Backspace deletes a whole emoji, flag or family at once instead of leaving pieces behind
* tools/convert_emoji.sh to rebuild the emoji list from Unicode's emoji-test.txt, and a maintenance step for it
* The clipboard CI check allows ClipboardHistory.kt next to Paste.kt

Why: Requested for v1.0.0. Clipboard history works like Gboard's defaults, with the saved count left to you and the saved part encrypted.

## 2026.11.27 - v1.0.0 - Suggestions, swipe, modes and docs - Release [here](https://github.com/NullAngst/CorkKeys/releases/tag/v1.0.0)

* Word lists for English (US), German and Spanish from aosp-dictionaries (Leipzig Corpora Collection, CC BY 4.0), 250,000 words each, with extra lists for swear words and slurs
* Suggestions with three slots, autocorrect that never touches words in the lists, undo with backspace, long-press a suggestion to remove it
* Learned words on the Privacy page, off by default, deleted when switched off; a page to view and delete learned and removed words
* Two languages at once, and Android's spell checker service from the same lists
* Swipe typing with a from-scratch SHARK2 decoder and a trail in the theme's accent colour
* One-handed mode, floating keyboard, voice keyboard handoff
* Word list credit in the About section of settings
* Word lists load whether the APK holds them gzipped or unpacked: on a device they never loaded, which left suggestions, autocorrect, swipe and the spell checker empty
* A word list that fails to load is named in settings instead of failing silently
* Incognito when an app asks for it (Signal's incognito keyboard, private browser tabs): the space bar shows it, and learned words stay out of suggestions as well as nothing being learned
* Keyboard height: a Taller preset and a custom row height slider
* Landscape: the keys take at most 34% of the screen's height (42% in portrait) and the suggestion strip is shorter, so the app keeps room for the field being typed in
* Settings screens scroll a focused field back into view when the keyboard opens, so the setup screen's test field isn't hidden in landscape
* Screenshots in the README, from the device test
* Memory measured on Android 15 and written into maintenance.md, along with the device test on the devtest branch
* Full README, PRIVACY.md, maintenance.md and this file

Why: v0.5.0 went out with only the plain keyboard, because the later pull requests merged into each other's branches instead of main. This brings the rest of the first build in.

## 2026.11.27 - v0.5.0 - First build - Release [here](https://github.com/NullAngst/CorkKeys/releases/tag/v0.5.0)

* Build setup matching Corkboard: Android Gradle Plugin 9, minSdk 29, target and compile SDK 37, R8 for release, debug builds installable next to release builds
* CI: debug build, lint and unit tests on pushes and pull requests, plus checks that fail the build on any permission in the merged release manifest, any runtime library besides the Kotlin standard library, any logging call, or clipboard use outside Paste.kt
* Release job on manual dispatch from a tag only, signed APK with build provenance attestation attached with gh release upload
* Word list tooling and the word lists workflow
* Layouts: English QWERTY, German QWERTZ, Spanish, Gboard's long-press symbol map with accents in the same popup, two symbol pages, number and phone pads, optional number row
* Shift and caps lock, automatic capitals, double-space period, space bar cursor, backspace repeat and backspace by word
* Long-press space language menu with incognito, the Paste button, the editing panel
* Six themes matching Corkboard, bordered or flat keys, three heights, TalkBack support, direct boot
* Setup screen, settings and the Privacy page

Why: First build of CorkKeys, a from-scratch replacement for OpenBoard, which no longer works well on current Android.
