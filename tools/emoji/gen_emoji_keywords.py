#!/usr/bin/env python3
"""Generate the emoji search keyword assets used by TranslateBoard.

Usage:
    npm pack emojibase-data && tar xzf emojibase-data-*.tgz
    python3 tools/emoji/gen_emoji_keywords.py package java/assets/emoji

Data: emojibase-data (MIT, https://emojibase.dev), which is based on Unicode CLDR
annotations. Each output line is:  <emoji>\t<order>\t<label>\t<tag>|<tag>|...
"""
import json
import os
import sys

LANGS = ["en", "nl", "de", "fr", "es", "it", "pt", "da", "sv", "nb", "fi", "pl"]
COMPONENT_GROUP = 2  # skin tones / hair components


def main(src, dst):
    os.makedirs(dst, exist_ok=True)
    for lang in LANGS:
        path = os.path.join(src, lang, "compact.json")
        if not os.path.exists(path):
            print("skip", lang)
            continue
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
        rows = []
        for e in data:
            group = e.get("group")
            if group is None or group == COMPONENT_GROUP or "order" not in e:
                continue
            label = e.get("label", "").replace("\t", " ").strip()
            tags = [t.replace("\t", " ").replace("|", " ").strip() for t in e.get("tags", [])]
            if lang == "en" and e.get("emoticon"):
                emo = e["emoticon"]
                tags += emo if isinstance(emo, list) else [emo]
            rows.append((e["order"], e["unicode"], label, "|".join(t for t in tags if t)))
        rows.sort()
        out = os.path.join(dst, lang + ".tsv")
        with open(out, "w", encoding="utf-8") as f:
            for order, uni, label, tags in rows:
                f.write(f"{uni}\t{order}\t{label}\t{tags}\n")
        print(lang, len(rows))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
