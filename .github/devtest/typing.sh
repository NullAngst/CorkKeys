#!/usr/bin/env bash
# The typing part of the device test, sourced by devtest.sh: types phrases.txt on the keyboard, key
# by key, and compares what lands in the text field. Runs once on the last release and once on this
# branch, so the results show what changed. Needs the functions of devtest.sh, and its here, out and
# keys_file, which is what shellcheck can't see from here.
# shellcheck disable=SC2154

# type_phrase <text>: real taps, through the symbols page where needed.
type_phrase() {
    cmds=$(python3 "$here/taps.py" "$out/typing-letters.tsv" "$out/typing-symbols.tsv" "$1") || { log "can't type [$1]: $cmds"; return 1; }
    adb shell "$cmds"
}

# clear_all: everything selected and deleted in two keys. The device test's own clear_field sends sixty
# fast deletes, which is a test of its own.
clear_all() {
    sleep 1
    adb shell input keycombination 113 29
    sleep 1
    adb shell input keyevent 67
    sleep 1
}

# typing_round <name>: every phrase, one field each round of eight to keep the dumps few.
typing_round() {
    name=$1
    prefs suggestions=true autocorrect=true common_words=true
    open_field
    read_keys "typing-$name-letters"
    cp -- "$keys_file" "$out/typing-letters.tsv"
    tap_key "Symbols" || true
    sleep 1
    read_keys "typing-$name-symbols"
    cp -- "$keys_file" "$out/typing-symbols.tsv"
    tap_key "Letters" || true
    sleep 1
    cp -- "$out/typing-letters.tsv" "$keys_file"
    type_text "teh"
    wait_for "typing-$name-ready" "the" 90
    cp -- "$out/typing-letters.tsv" "$keys_file"
    clear_all
    # Someone who types "to" a lot, with common words on: that is what made "15th" into "15to".
    type_phrase "to to to to to to to to to to to to to to to to to to to to to to to to to to to to to to"
    sleep 1
    clear_all
    right=0
    total=0
    : > "$out/typing-$name.txt"
    # On its own descriptor: adb shell would read the rest of the list from stdin.
    while IFS=$'\t' read -r typed want <&3 || [ -n "$typed" ]; do
        case "$typed" in "# "* | "") continue ;; esac
        type_phrase "$typed "
        sleep 1
        got=$(field_text)
        got=${got% }
        total=$((total + 1))
        if [ "$got" = "$want" ]; then
            right=$((right + 1))
            printf 'ok     [%s] -> [%s]\n' "$typed" "$got" >> "$out/typing-$name.txt"
        else
            printf 'WRONG  [%s] -> [%s], wanted [%s]\n' "$typed" "$got" "$want" >> "$out/typing-$name.txt"
        fi
        clear_all
    done 3< "$here/phrases.txt"
    log "typing, $name: $right of $total phrases right"
    printf 'typing %s: %s of %s\n' "$name" "$right" "$total" >> "$out/typing-summary.txt"
}
