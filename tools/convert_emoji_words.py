#!/usr/bin/env python3
"""Turns CLDR's emoji annotations into the files emoji search and emoji suggestions read.

Writes app/src/main/assets/emoji_words/<lang>.txt for every language below, one line per emoji
in app/src/main/assets/emoji.txt (skin tone variants left out, they search as their base):

    emoji<TAB>name<TAB>keyword|keyword|...

The name is CLDR's spoken name (TalkBack reads it); the keywords are what people search for.
An emoji CLDR has nothing for in a language is left out of that language's file, and the app
falls back to the English name from emoji.txt.

Usage: python3 tools/convert_emoji_words.py <path to cldr/common>
Get the files from https://github.com/unicode-org/cldr: common/annotations/<lang>.xml and
common/annotationsDerived/<lang>.xml. Run tools/convert_emoji.sh first when emoji.txt changes.
"""

import os
import sys
import xml.etree.ElementTree as ET

# Every language CorkKeys has a layout for. Add one here when adding a language.
LANGS = ["en", "de", "es"]

VS16 = "️"


def base_emoji(path):
    """Emoji from emoji.txt in board order, keyed by the emoji without variation selectors."""
    out = {}
    order = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if not line or line.startswith("%"):
                continue
            emoji = line.split("\t", 1)[0]
            key = emoji.replace(VS16, "")
            if key not in out:
                out[key] = emoji
                order.append(emoji)
    return out, order


def read_annotations(path, known, names, keywords):
    if not os.path.isfile(path):
        return
    for a in ET.parse(path).getroot().iter("annotation"):
        cp = a.get("cp", "").replace(VS16, "")
        text = (a.text or "").strip()
        if cp not in known or not text or text == "↑↑↑":
            continue
        emoji = known[cp]
        if a.get("type") == "tts":
            names[emoji] = text
        else:
            words = keywords.setdefault(emoji, [])
            for k in text.split("|"):
                k = " ".join(k.split()).lower()
                if k and k not in words:
                    words.append(k)


def main():
    if len(sys.argv) != 2:
        print(f"Usage: python3 {sys.argv[0]} <path to cldr/common>", file=sys.stderr)
        return 1
    common = sys.argv[1]
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    assets = os.path.join(root, "app", "src", "main", "assets")
    known, order = base_emoji(os.path.join(assets, "emoji.txt"))
    out_dir = os.path.join(assets, "emoji_words")
    os.makedirs(out_dir, exist_ok=True)
    for lang in LANGS:
        names, keywords = {}, {}
        for sub in ("annotations", "annotationsDerived"):
            read_annotations(os.path.join(common, sub, lang + ".xml"), known, names, keywords)
        lines = []
        for emoji in order:
            name = names.get(emoji, "")
            kws = [k for k in keywords.get(emoji, []) if "\t" not in k and "|" not in k]
            if not name and not kws:
                continue
            lines.append(f"{emoji}\t{name}\t{'|'.join(kws)}")
        with open(os.path.join(out_dir, lang + ".txt"), "w", encoding="utf-8", newline="\n") as f:
            f.write("\n".join(lines) + "\n")
        print(f"{lang}: {len(lines)} of {len(order)} emoji")
    return 0


if __name__ == "__main__":
    sys.exit(main())
