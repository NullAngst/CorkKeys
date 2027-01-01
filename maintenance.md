# Maintenance

How to check CorkKeys every couple of months, so it keeps building on the newest Android and keeps typing what you mean. Plan on an hour when nothing broke.

Last checked: not yet

## What can go stale

* The Android Gradle Plugin version in `build.gradle.kts`, and Gradle in `gradle/wrapper/`. When they fall behind, the build stops working with new Android versions.
* `compileSdk` and `targetSdk` in `app/build.gradle.kts`. Android changes how keyboards handle window insets and the screen's edges almost every year.
* The GitHub Actions versions in `.github/workflows/`. Old ones get switched off.
* The word lists in `app/src/main/assets/words/`. New words come up, and autocorrect fixes any it doesn't know into something else.
* `app/src/main/assets/emoji.txt` and `emoji_words/`. Unicode adds emoji about once a year, usually in September, and fixes names with every CLDR release.
* The `devtest` branch. It runs the keyboard on an emulator and only tests what was last merged into it.
* Memory. Two languages loaded take about 63 MB on a phone, see the table at the end.

## Every couple of months

1. Open the repo's Actions tab and look at the latest **build** run on `main`. It should be green.
2. Merge the Dependabot pull requests for Gradle and the GitHub Actions whose checks are green.
3. Look up the newest stable version in the [AGP release notes](https://developer.android.com/build/releases/gradle-plugin) and compare it with `build.gradle.kts`. If it's newer, raise it, and check which Gradle version it needs.
4. Check if a new Android version is out of preview. If so, raise `compileSdk` and `targetSdk`, and read its "behavior changes for apps targeting" page for window insets, edge-to-edge and input methods.
5. Build and test: `bash ./gradlew assembleDebug lintDebug testDebugUnitTest`. It should end with BUILD SUCCESSFUL.
6. Check the release build's libraries: `bash .github/scripts/check_runtime_deps.sh`. It should list nothing but the Kotlin standard library.
7. Check the permissions: `bash .github/scripts/check_permissions.sh`. There should be none. IF THIS FAILS AFTER A BUMP, DON'T WAVE IT THROUGH, since a build tool added a permission on its own.
8. Run `bash .github/scripts/check_no_logging.sh` and `bash .github/scripts/check_clipboard.sh`. Both should pass.
9. Merge `main` into the `devtest` branch and push it. An emulator on GitHub types phrases, swipes, rotates and takes screenshots for about 30 minutes, then puts everything on the `devtest-results` branch. Open `results.txt` there. It should have no FAIL lines.
10. Open `typing-branch.txt` on the same branch. Every line should start with `ok`. `typing-released.txt` shows the same phrases on the last release.
11. Install the debug build from the latest Actions run on your phone (the `CorkKeys-debug` artifact) and go through "On a phone" below.
12. Think back to what autocorrect got wrong since the last time, and add each one. A word it should know goes in `<lang>_extra.txt`, a misspelling it keeps missing in `<lang>_fixes.txt`, and the phrase itself in `app/src/test/resources/typing/<lang>.txt`. The unit tests should pass with all of them in.
13. Look at the [aosp-dictionaries](https://codeberg.org/Helium314/aosp-dictionaries) repository for newer `main_en_US__experimental`, `main_de` and `main_es__experimental` lists. If there are any, go through "Refreshing the word lists" below.
14. Look at https://unicode.org/Public/emoji/ for a new version, and go through "Refreshing the emoji" below. Do the search names even with no new emoji, since those get fixes more often.
15. Change the "Last checked" date at the top.

### On a phone

The emulator can't do the lock screen after a reboot, TalkBack, or a real Chrome and Termux, so these stay with you:

1. Type in each language: accents, ß and ẞ, ñ, ¿ and ¡, symbols on long-press, both symbol pages. Open the dialer and a calculator for the phone and number pads.
2. Rotate mid-word, with gesture and three-button navigation. The keys should fill the width and stay clear of the navigation bar.
3. Swipe a few sentences. Try the editing panel, one-handed on both sides, the floating keyboard and all the heights.
4. Long-press the comma, slide to emoji, type a few with a skin tone and a flag, and backspace them. Each should go in one press.
5. Switch on clipboard history, copy a few things in another app, paste one from the history button and pin one. Restart the phone. The saved ones should come back.
6. With suggestions on, type half a word, open the editing panel, press the left arrow and type a letter. It should go in at the cursor.
7. Turn off "Two languages at once", switch language from the space bar menu and swipe a word without leaving the field. It should come from the new language.
8. Paste in a plain text field, Chrome, Firefox and Termux (Termux uses the fallback).
9. Reboot, and type the lock screen PIN with CorkKeys before unlocking.
10. Lock the phone and reply to a notification from the lock screen, if yours allows that. Type one of your shortcuts. It should not show in the strip.
11. Turn on TalkBack and type a word by sliding and lifting.
12. Pick CorkKeys as the spell checker and type `teh 15th example.com` in another app with suggestions off. Only "teh" should get a red line.

## If something is wrong

* The build is red: open the failed step. Compile errors, lint errors and failed tests are also posted on the run's summary page, so you rarely need the full log.
* A permission showed up: the merged manifest names what added it. Remove it with a `tools:node="remove"` entry in `AndroidManifest.xml`.
* `TypingTest` fails after a word list refresh: the message shows what each phrase turned into. Usually the new list dropped a word, so add it to `<lang>_extra.txt`.
* Autocorrect changes a word it should leave alone: add it to `<lang>_extra.txt` with the flag `-`.
* Autocorrect leaves a typo alone because the list has it as a word: add it to `<lang>_extra.txt` with the frequency `0` and the flag `x`, which takes it out.
* A kind of text gets corrected that never should be, like 15th once did: the rules for that are in `WordContext.kt`, with tests in `WordContextTest`.
* The device test hangs or finds no keys: open the newest screenshot on `devtest-results`. A system dialog is usually sitting over the keyboard, so run it again.
* Memory gets uncomfortable on older phones: lower `WORD_CAP` in `.github/scripts/fetch_wordlists.sh` and refresh the lists.

## When you change something

1. Build and test: `bash ./gradlew assembleDebug lintDebug testDebugUnitTest`
2. Run the four checks in `.github/scripts` (`check_runtime_deps.sh`, `check_permissions.sh`, `check_no_logging.sh`, `check_clipboard.sh`).
3. If it changes what is kept or read, update `PRIVACY.md` and the Privacy page's text in all three `strings.xml` files.
4. Add an entry to `CHANGELOG.md`.
5. For a release, follow "Making a release" in `README.md`.

### Refreshing the word lists

1. Go to Actions, click **word lists**, click **Run workflow**. It fetches the sources on GitHub's runners, converts them with `tools/convert_wordlist.sh` and commits the result to the `wordlists-refresh` branch.
2. Open a pull request from that branch.
3. Copy the new word counts from the run's annotations into the table in `README.md`, since `DictionaryTest` checks that they match.
4. Run the unit tests. `CorrectorTest` and `TypingTest` should still pass.

To look for everyday words the lists miss, `pip install wordfreq` in a Python environment of its own and go through its most common words that aren't in the list. Pick by hand, since it has misspellings in it too. [codespell](https://github.com/codespell-project/codespell)'s dictionary is where most of `en_fixes.txt` came from.

### Refreshing the emoji

Phones only draw new emoji after a system update brings the font, and CorkKeys hides any the font can't draw, so there is no hurry.

1. Download `emoji-test.txt` for the new version from https://unicode.org/Public/emoji/ (the folder named for the version, like `18.0/`).
2. Run `bash tools/convert_emoji.sh emoji-test.txt`. It rewrites `app/src/main/assets/emoji.txt`.
3. If Unicode added a group, give it a tab icon in `EmojiData.icons`, a title in `EmojiPanel.titleOf` and a string in all three `strings.xml` files.
4. For the search names, clone https://github.com/unicode-org/cldr with `git clone --depth 1`.
5. Run `python3 tools/convert_emoji_words.py <path to cldr>/common`. It rewrites `app/src/main/assets/emoji_words/` and prints how many emoji each language names.
6. Run the unit tests. `EmojiDataTest` checks every group is there, and `EmojiWordsTest` checks searches and that common words like "you" still offer no emoji.

### Adding a language

1. Copy `LayoutSpanish.kt` to `Layout<Name>.kt` and change the rows and accents. Add it to `Letters.data()` in `Key.kt`.
2. Add the code to `Languages.ALL`, a name in `Languages.name()`, the currency in `LongPressSymbols.currency()` if it uses €, and a `<subtype>` in both `res/xml/method.xml` and `res/xml/spellchecker.xml`.
3. Add a `convert` line to `.github/scripts/fetch_wordlists.sh` and run the word lists workflow.
4. Add `app/src/main/assets/words/<lang>_extra.txt`. `<lang>_fixes.txt` is optional.
5. For fixing missed spaces, add its small words to `SMALL_WORDS` in `Corrector.kt`. Leave it out for a language that runs words together, like German.
6. Add the code to `LANGS` in `tools/convert_emoji_words.py` and rerun it.
7. Copy `res/values/strings.xml` to `res/values-<lang>/strings.xml` and translate it. Lint fails if a string is missing.
8. Add the language to the tests' language lists, the typo and keep tables in `CorrectorTest`, a phrase file for `TypingTest`, and the table in `README.md`.

### Memory

Each list is cut to 250,000 words. Measured on an Android 15 emulator by the device test (`dumpsys meminfo`, Dalvik heap size):

| Loaded | Heap |
|---|---|
| Nothing (suggestions and swipe off) | about 5 MB |
| English | about 41 MB |
| English and German together | about 63 MB |

Phones give a keyboard 256 MB or more of heap, so this fits. Check your own phone with `adb shell dumpsys meminfo io.github.nullangst.corkkeys` with two languages on. A desktop JVM needs about half, since the phone's figure includes what's left over from building the lists until the next garbage collection.

A list loads on a background thread in about 2 seconds on the emulator. Swipes take 10 to 15 ms to work out on a desktop JVM and a word's suggestions about 5 ms, both on that same thread, so a slower phone shows them a moment later and the keys never wait.
