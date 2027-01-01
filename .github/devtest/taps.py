#!/usr/bin/env python3
"""Turns a line of text into the taps that type it, for the device test.

  taps.py LETTERS.tsv SYMBOLS.tsv TEXT

The two files are ui.py's key lists for the letters page and the symbols page. Prints one
"input tap x y" per key, joined with ";", ready for adb shell. Letters, shift, the switch to the
symbols page and back, and space are all real key presses on the keyboard.
"""
import sys

BY_NAME = {" ": "Space", ".": "Period", ",": "Comma", "\n": "Enter"}


def load(path):
    keys = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) >= 3:
                keys.setdefault(p[0], (p[1], p[2]))
    return keys


def find(keys, name):
    if name in keys:
        return keys[name]
    for k, v in keys.items():
        if k.startswith(name):
            return v
    sys.exit(f"no key [{name}]")


def main():
    letters, symbols, text = load(sys.argv[1]), load(sys.argv[2]), sys.argv[3]
    out = []
    page = "letters"

    def tap(xy):
        out.append(f"input tap {xy[0]} {xy[1]}")

    for c in text:
        if c in BY_NAME:
            tap(find(letters if page == "letters" else symbols, BY_NAME[c]))
            # Space and enter go back to the letters on their own.
            if c in " \n":
                page = "letters"
            continue
        want = "letters" if c.isalpha() else "symbols"
        if want != page:
            tap(find(letters, "Symbols") if want == "symbols" else find(symbols, "Letters"))
            page = want
        if want == "symbols":
            tap(find(symbols, c))
        elif c.isupper():
            tap(find(letters, "Shift"))
            tap(find(letters, c.lower()))
        else:
            tap(find(letters, c))
    print("; ".join(out))


main()
