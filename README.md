# CorkKeys

CorkKeys is a private Android keyboard for English, German and Spanish, for anyone who wants swipe, suggestions and a Paste button without a keyboard that phones home or remembers what they type.

It is built the way [Corkboard](https://github.com/NullAngst/Corkboard) is: small enough to read in an afternoon, one feature per file, no networking at all, and nothing that records you unless you switch it on. It replaces OpenBoard, which no longer works well on current Android, and shares no code with it.

## What it does

A new install is a plain keyboard. Suggestions, autocorrect, swipe, learned words and common words stay off until you turn them on.

- English QWERTY, German QWERTZ with ü, ö and ä on the main layer, Spanish with ñ on the main layer.
- A symbol on every letter's long-press, in the same spots as Gboard, with accents in the same popup. Long-press and release types the symbol; slide to an accented letter to pick it instead. ß and ẞ sit on s.
- ?123 opens the symbols page, and a key there opens a second page with currency, math signs, °, ©, ®, ™, • and the less common brackets. The currency key follows the language: € for German and Spanish, $ for English.
- A number pad for number, date and time fields and a phone pad for phone fields, opened on their own from the field type.
- An optional number row, off by default.
- Incognito, by hand from the long-press space menu, or when an app asks for it (Signal's incognito keyboard setting, Firefox and Chrome private tabs, and anything else that sets Android's no-personalised-learning flag). The space bar shows it, nothing is learned, and learned words aren't suggested.
- Long-press the space bar for the language menu and the incognito switch. The space bar always shows the language: `EN`, or `EN • DE` with two languages at once.
- Swipe typing, written from scratch: no Google library, no model files.
- Suggestions and autocorrect from the bundled word lists, on the phone. A space you missed or hit wrong is fixed too: "ofcourse" becomes "of course" and "weekbday" becomes "week day". Backspace straight after a fix takes it back. A lone "i" stays lower case unless you switch on "Capitalize i".
- Autocorrect keeps its hands off what isn't a typo: 15th, 5pm and 20k, web addresses, paths and commands, @names and #tags, abbreviations like lol and TBH, names you give a capital in the middle of a sentence, and a stretched "sooo". Swear words and slurs are never corrected into something else.
- Apps that ask keyboards for no suggestions still get them and autocorrect, like with Gboard, unless you turn off "Suggestions in every app". Nothing is learned in those fields, and password fields get neither.
- Double-space period, automatic capitals at sentence starts, space after a suggestion.
- A Paste button at the right end of the strip. With clipboard history off, nothing touches the clipboard until you press it.
- Clipboard history, off by default, with its own button next to Paste. Every copy is kept in memory for an hour; pin a clip and it stays. You pick how many of the newest clips are also saved, encrypted, across restarts (none, 1, 3, 5, 10, 20 or 50; 5 by default). Copies an app marks sensitive, like passwords from a password manager, are never kept, nor is anything copied while incognito. Hidden in password fields and on the lock screen.
- Emoji: long-press the comma (it shows a small `:)`) and slide to the emoji button, or open them from the tools row. Every group in one scroll with tabs, recently used first, skin tones on long-press. Emoji your phone's font can't draw are left out. Recents and picked tones stay in memory only. Backspace takes a whole emoji, flags and families included.
- Emoji search from the magnifier on the emoji board: the letter keys type into the search, which matches names and keywords in your keyboard's language (from Unicode's CLDR) and in English, ignoring accents.
- Emoji suggestions: when the word you type is an emoji's name, like pizza, dog or Hund, the emoji takes the last slot of the strip. Tap it and it goes in after the word. On by default; only whole names count, so everyday words like "you" or "this" never offer one.
- Text shortcuts you set up in settings: type `brb` and "be right back" shows up in the middle of the strip. Nothing expands on its own, and autocorrect leaves your shortcuts alone. They're saved encrypted and never show on the lock screen.
- Slide along the space bar to move the cursor. Slide left from backspace to delete whole words, slide back right to put them back before you lift. Hold backspace to repeat.
- Common words, off by default: counts how often you use each word, so a typo between a word you use a lot and one you don't goes to yours. Counts fade over a few weeks, are saved encrypted on the phone, and "Clear common words" on the Privacy page deletes them.
- A tools row with the editing panel (arrows, select, select all, cut, copy, paste, start and end of line), emoji, one-handed mode, a floating keyboard you drag anywhere, a voice keyboard handoff and settings.
- Android's spell checker service, from the same word lists and the same rules, for red underlines in other apps. With "Two languages at once" on, it accepts words from every language that is on.
- Themes: Light, Dark, Verdigris, Kawaii Light, Kawaii Dark and Material You, the same palettes as Corkboard. Bordered or flat keys.
- Keyboard height: Short, Normal, Tall, Taller, or a custom row height on a slider.
- TalkBack support with explore-by-touch typing.
- Works on the lock screen right after a reboot.

Left out on purpose: GIF and sticker search, next-word prediction, cloud sync, online spell check, built-in voice typing, analytics, crash reporting, ads.

## Screenshots

Taken by the device test on an Android 15 emulator.

| Suggestions, autocorrect pick in bold | Long-press: symbol first, then accents | Symbols |
|---|---|---|
| <img src="docs/screenshots/suggestions.png" width="270" alt="Suggestion strip showing teh, the and thee"> | <img src="docs/screenshots/long-press.png" width="270" alt="Long-press popup on e with the pipe symbol and accented e's"> | <img src="docs/screenshots/symbols.png" width="270" alt="The first symbols page"> |

| German, ü ö ä on the main layer | Tools row | One-handed |
|---|---|---|
| <img src="docs/screenshots/german.png" width="270" alt="German QWERTZ layout"> | <img src="docs/screenshots/tools-row.png" width="270" alt="Tools row with editing panel, one-handed, floating and settings buttons"> | <img src="docs/screenshots/one-handed.png" width="270" alt="One-handed keyboard on the right with flip and back buttons"> |

| Floating | Landscape |
|---|---|
| <img src="docs/screenshots/floating.png" width="270" alt="Floating keyboard with a drag handle over an app"> | <img src="docs/screenshots/landscape.png" width="450" alt="Landscape keyboard clear of the camera cutout"> |

Themes: Verdigris, Kawaii Light, Kawaii Dark, Dark with flat keys, Material You.

<img src="docs/screenshots/theme-verdigris.png" width="180" alt="Verdigris theme"> <img src="docs/screenshots/theme-kawaii-light.png" width="180" alt="Kawaii Light theme"> <img src="docs/screenshots/theme-kawaii-dark.png" width="180" alt="Kawaii Dark theme"> <img src="docs/screenshots/theme-dark-flat.png" width="180" alt="Dark theme with flat keys"> <img src="docs/screenshots/theme-material.png" width="180" alt="Material You theme">

| Settings | Privacy page |
|---|---|
| <img src="docs/screenshots/settings.png" width="240" alt="Settings screen"> | <img src="docs/screenshots/privacy.png" width="240" alt="Privacy page"> |

## Privacy, in short

CorkKeys asks Android for no permissions at all. Without INTERNET, Android refuses every network connection it could try to make. Nothing you type is written anywhere unless you turn on learned words, common words or clipboard history, and then only the words, their counts, or the clips are kept. Words you remove from suggestions and text shortcuts you add are saved too. All of it is encrypted with keys that can't leave the phone. CI fails the build if a permission, a logging call, or clipboard use outside `Paste.kt` and `ClipboardHistory.kt` ever shows up. The full notes are in [PRIVACY.md](PRIVACY.md).

## What you need

* A phone with Android 10 or newer

## Install

1. Download `CorkKeys-vX.Y.Z.apk` from [Releases](https://github.com/NullAngst/CorkKeys/releases) and install it.
2. Open CorkKeys. The setup screen opens on first launch.
3. Tap **Open keyboard settings** and turn CorkKeys on. Android warns that a keyboard can collect what you type; that's the standard warning for every keyboard.
4. Back in CorkKeys, tap **Switch keyboard** and pick CorkKeys.
5. Type in the test box. **Open settings** takes you to the switches, since suggestions, autocorrect and swipe are all off until you turn them on.

Now CorkKeys is your keyboard in every app.

To use the spell checker too, pick CorkKeys under Android's Settings, System, Languages, Spell checker. The path differs a little between phones, so look for "Spell checker" in the Settings search if it's not there.

Settings open from the launcher icon, from the tools row, or by long-pressing the comma key.

## Languages

English (US), German and Spanish, each on or off in settings; one always stays on. Need another language? Open an issue. Adding one is a layout file, a word list and a strings folder, and [maintenance.md](maintenance.md) walks through it.

## Word lists

The lists come from the [aosp-dictionaries](https://codeberg.org/Helium314/aosp-dictionaries) repository, the ones built from the [Leipzig Corpora Collection](https://wortschatz.uni-leipzig.de/en/download)'s sentence lists, under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Next-word data is dropped, since there is no next-word prediction, and each list is cut to its most frequent words. The files in `app/src/main/assets/words/` are plain gzipped text, one `word<TAB>frequency<TAB>flag` line per word, so anyone can read exactly what the keyboard knows. Two small text files per language sit next to each list, and both are meant to be edited by hand:

- `<lang>_extra.txt` adds words the sources miss: swear words and slurs, so autocorrect knows them and leaves them alone, and everyday words from chat, phones and computers. It also takes a few out, like "cant", which is in the source list but nearly always means "can't".
- `<lang>_fixes.txt` holds known misspellings and the word that was meant, for the ones no count of typos explains, like "wich" and "rythm".

If autocorrect keeps changing a word you use, or keeps missing a typo, open an issue with the word. It is one line in one of these files.

| Language | Code | Words shipped | Source list | Source words | Source date |
|---|---|---|---|---|---|
| English (US) | en | 250,000 | main_en_US__experimental | 279,913 | 2024-01-02 |
| German | de | 250,000 | main_de | 1,343,311 | 2023-09-25 |
| Spanish | es | 250,000 | main_es__experimental | 698,766 | 2023-09-09 |

Built from news and web sentences, so they carry some junk and rare forms. The source repository warns about that too. [maintenance.md](maintenance.md) has the steps to refresh them.

## Building

You need JDK 17 or newer and the Android SDK (compile SDK 37), or just Android Studio, which brings both.

1. `git clone https://github.com/NullAngst/CorkKeys.git`
2. `cd CorkKeys`
3. `bash ./gradlew assembleDebug`, since `bash` works even when the executable bit got lost.
4. The APK is at `app/build/outputs/apk/debug/app-debug.apk`. Debug builds install as "CorkKeys debug" next to a release build.

Unit tests: `bash ./gradlew testDebugUnitTest`. They cover the layouts, geometry, shift, punctuation rules, word lists, corrections, learning, and a synthetic swipe test over the 500 most common words per language. `TypingTest` types the phrases in `app/src/test/resources/typing` key by key through the real autocorrect, so a phrase that goes wrong on your phone can go in there as a new line.

The same checks CI runs, from the repo root:

```
bash .github/scripts/check_runtime_deps.sh
bash .github/scripts/check_permissions.sh
bash .github/scripts/check_no_logging.sh
bash .github/scripts/check_clipboard.sh
```

## Signing

Releases are signed by GitHub Actions with a keystore stored in repo secrets. Make it once. `keytool` comes with a JDK; I use apt, so in my case that's `sudo apt install default-jdk-headless`, or whichever package your system calls it.

1. `keytool -genkeypair -v -keystore corkkeys.jks -alias corkkeys -keyalg RSA -keysize 4096 -validity 10000`
2. `base64 -w0 corkkeys.jks > corkkeys.jks.b64` (on macOS: `base64 -i corkkeys.jks -o corkkeys.jks.b64`)
3. In the repo, go to Settings, Secrets and variables, Actions, and add four repository secrets:
   - `KEYSTORE_BASE64`: the contents of `corkkeys.jks.b64`
   - `KEYSTORE_PASSWORD`: the keystore password
   - `KEY_ALIAS`: `corkkeys`, or whichever alias you used
   - `KEY_PASSWORD`: the key password. Newer JDKs don't ask for a separate one, so it's the same as the keystore password.
4. Delete `corkkeys.jks.b64`.

If a secret is missing, the release run stops at the "Decode signing keystore" step and names it. If one is wrong, it stops at "Build signed release APK" with Gradle's error. Fix the secret and run it again on the same tag; it replaces the APK.

BACK UP THE KEYSTORE AND ITS PASSWORDS. If it is lost, no future APK can install over the current one, and the only way forward is uninstalling the keyboard, which deletes your settings and learned words.

## Making a release

1. Check that the newest entry in `CHANGELOG.md` has the new version in its heading.
2. Go to Releases, draft a new release, and create a new tag there that matches the version (like `v1.7.0`).
3. Set the title to the heading without the date and the link, paste in everything under that heading as the notes, and publish it.
4. Go to Actions, click the **build** workflow, click **Run workflow**.
5. Pick that tag under "Use workflow from" and run it.

The workflow builds from that tag and attaches the signed `CorkKeys-v1.7.0.apk` to the existing release, with a signed SLSA build provenance attestation.

Versions come from the tag: `v1.6.0` becomes versionName `1.6.0` and versionCode `10600`. Releases bump the minor number: `v0.5.0`, then `v0.6.0`, and so on.

The workflow fails with a clear message if it was run on a branch instead of a tag, or if no release exists for that tag yet. Rerunning it on the same tag replaces the APK. Pushes to `main` and pull requests only build a debug APK, run lint and unit tests, and run the four checks above; nothing is released on a tag push.

To check an APK's provenance: `gh attestation verify CorkKeys-v1.7.0.apk --repo NullAngst/CorkKeys`

## More

* [CHANGELOG.md](CHANGELOG.md): what changed in each update
* [maintenance.md](maintenance.md): what to check every couple of months, and how to add a language
* [PRIVACY.md](PRIVACY.md): exactly what is kept, where, and when

## License

CorkKeys is GPL-3.0. The full text is in [LICENSE](LICENSE). Inspired by OpenBoard; written from scratch, with no OpenBoard or AOSP keyboard code. The swipe decoder follows the SHARK2 method from Kristensson and Zhai's 2004 paper.

The word lists are from the Leipzig Corpora Collection, via the aosp-dictionaries repository, under CC BY 4.0, which allows shipping them inside a GPL-3.0 app with this credit.

The known misspellings in `en_fixes.txt` come mostly from [codespell](https://github.com/codespell-project/codespell)'s dictionary, CC BY-SA 3.0, which builds on Wikipedia's list of common misspellings. That file is under CC BY-SA 4.0. The everyday words in the `_extra.txt` files were picked by hand from the gaps [wordfreq](https://github.com/rspeer/wordfreq) (data under CC BY-SA 4.0) showed in the lists.
