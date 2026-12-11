# Changes

2026.12.11 - Long-press fix, speed-ups and bug fixes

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

Reasons for changes: bug report that long-pressing a gave an accented a instead of @. The rest came out of a code review.

2026.11.30 - Common words, voice keyboard fix

* "Learn my common words" on the Privacy page, off by default: counts how often you use each word (typed in full, swiped and kept, or picked, and only words from the lists), and adds up to 40 points to that word in suggestions and autocorrect, about half of one typo. Counts fade by half every three weeks, top 2000 kept, saved AES-256-GCM encrypted with their own Keystore key
* "Clear common words" on the Privacy page deletes them all; switching off deletes them too. "Your words" lists the top 100 with tap to forget
* Never counted in password fields, incognito or on the lock screen
* Voice keyboard: the list of other keyboards was always empty on Android 11 and later. The manifest now declares it looks for keyboards (a queries entry, not a permission), so FUTO Voice Input and the rest show up
* Device tests for the voice keyboard list, "kbowing" autocorrecting to "knowing" by taps, and the common-words file being encrypted

Reasons for changes: requested after a typo went to a word nobody uses. The voice keyboard setting said no other keyboard was enabled with four of them on.

2026.11.29 - Autocorrect fixes

* Autocorrect fixes a letter hit instead of the space bar: "weekbday" becomes "week day". Only c, v, b, n and m count, the keys right above the space bar, and both halves have to be common words. The fix shows highlighted in the strip before space applies it, and backspace undoes it like any other correction
* New "Capitalize i" switch, off by default: autocorrect no longer turns a lone "i" into "I" or "im" into "I'm", it gives "i'm"
* "Suggestions in no-suggestion fields" is now "Suggestions in every app" and on by default, so suggestions and autocorrect work in apps that mark their text fields as no-suggestion, which Gboard ignores. Password fields are still left alone

Reasons for changes: bug reports. Autocorrect did nothing for "weekbday", since the nearest one-word fix ("weekday") costs a full edit and never cleared the bar. Lower-case "i" was getting capitalized. Autocorrect was missing in Instagram and Gemini.

2026.11.28 - Emoji search, emoji suggestions, text shortcuts

* Emoji search from a magnifier on the emoji board. The letter keys type into it; it matches names and keywords in the keyboard's language and English, ignoring case and accents. With nothing typed it shows recent emoji
* Emoji suggestions, on by default: when the typed word is an emoji's whole name ("pizza", "Hund", "fuego") the emoji takes the last slot of the strip and goes in after the word. The symbols group and emoji the phone can't draw are never offered
* Text shortcuts: a new settings screen to add, change and delete them. A shortcut's text shows in the middle of the strip, autocorrect never changes a shortcut, and they're kept in credential-encrypted storage
* TalkBack reads emoji names in the keyboard's language
* tools/convert_emoji_words.py builds the names and keywords from Unicode CLDR, plus a maintenance step for it

Reasons for changes: requested after the clipboard history and emoji release. Emoji suggestions only match whole names because keyword matching offered an emoji on about one in three of the most common words in each language.

2026.11.28 - Clipboard history and emoji

* Clipboard history, off by default and switched on on the Privacy page, with its own button next to Paste: every copy kept in memory for an hour, pinned clips kept until deleted, Clear for the unpinned ones
* "Saved across restarts" setting: none, 1, 3, 5, 10, 20 or 50 of the newest clips (5 by default) plus every pinned clip are saved, AES-256-GCM encrypted with an Android Keystore key, in credential-encrypted storage
* History skips copies marked sensitive (password managers), records nothing while incognito, hides in password fields and on the lock screen, and deletes everything when switched off
* Emoji board from Unicode 17.0: one scroll of every group with tabs, recently used first, skin tones on long-press, emoji the phone's font can't draw left out, TalkBack reads each emoji's name
* The comma key shows a small :) and its long-press offers settings and emoji; an "Emoji on the comma key" setting puts it back to settings only. Emoji are also in the tools row
* Backspace deletes a whole emoji, flag or family at once instead of leaving pieces behind
* tools/convert_emoji.sh to rebuild the emoji list from Unicode's emoji-test.txt, and a maintenance step for it
* The clipboard CI check allows ClipboardHistory.kt next to Paste.kt

Reasons for changes: requested for v1.0.0. Clipboard history works like Gboard's defaults, with the saved count left to you and the saved part encrypted.

2026.11.27 - Suggestions, swipe, modes and docs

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

Reasons for changes: v0.5.0 went out with only the plain keyboard, because the later pull requests merged into each other's branches instead of main. This brings the rest of the first build in.

2026.11.27 - First build (v0.5.0)

* Build setup matching Corkboard: Android Gradle Plugin 9, minSdk 29, target and compile SDK 37, R8 for release, debug builds installable next to release builds
* CI: debug build, lint and unit tests on pushes and pull requests, plus checks that fail the build on any permission in the merged release manifest, any runtime library besides the Kotlin standard library, any logging call, or clipboard use outside Paste.kt
* Release job on manual dispatch from a tag only, signed APK with build provenance attestation attached with gh release upload
* Word list tooling and the word lists workflow
* Layouts: English QWERTY, German QWERTZ, Spanish, Gboard's long-press symbol map with accents in the same popup, two symbol pages, number and phone pads, optional number row
* Shift and caps lock, automatic capitals, double-space period, space bar cursor, backspace repeat and backspace by word
* Long-press space language menu with incognito, the Paste button, the editing panel
* Six themes matching Corkboard, bordered or flat keys, three heights, TalkBack support, direct boot
* Setup screen, settings and the Privacy page

Reasons for changes: first build of CorkKeys, a from-scratch replacement for OpenBoard, which no longer works well on current Android.
