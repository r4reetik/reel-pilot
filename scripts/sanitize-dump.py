#!/usr/bin/env python3
"""Strip personal data from an Instagram screen capture so it can become a test fixture.

Input: a uiautomator-style XML dump — either Reel Pilot's own capture (debug builds:
`adb shell am broadcast -a com.r4reetik.reelpilot.DEV_DUMP --es name <name>`, see
docs/INSTAGRAM_UI.md) or `adb shell uiautomator dump`.

What it does to every node:
  * Creator / author names (reel cards, post cards, the viewer) become stable pseudonyms
    ("creator1", "creator2", …): the same real name always maps to the same pseudonym
    within one file, so "two reels by the same creator" stays testable. The same goes for
    "Reel by <name>." descriptions.
  * Post captions become "caption1", "caption2", ….
  * Emoji-only strings (reaction descriptions) and a short allowlist of Instagram's own
    UI labels ("Back", "Message…", "Tap to react with any emoji." …) are kept.
  * Every other text and description — names, messages, timestamps, "Seen by …" — is
    replaced by "[redacted]" (empty stays empty, so presence is preserved).
  * Long digit runs inside view-ids (some embed user ids) are zeroed.
Bounds, classes, view-ids and Reel Pilot's extra attributes (row-index, row-count,
scroll-forward/backward) are kept: they are what the tests need.

Usage:
  scripts/sanitize-dump.py raw.xml > app/src/test/resources/fixtures/ig458_thread_x.xml
  scripts/sanitize-dump.py raw.xml -o out.xml

ALWAYS read the output before committing it. The script is conservative, but you are the
last line of defence: search it for anything that identifies a person.
"""

import argparse
import re
import sys
import unicodedata
import xml.etree.ElementTree as ET

AUTHOR_IDS = {"title_text", "title", "clips_author_username"}
CAPTION_IDS = {"caption_title"}

# Instagram UI chrome that identifies nobody. Kept verbatim so fixtures stay readable.
ALLOWED = {
    "Back", "Profile picture", "Forward message", "Riff cutout icon", "Message…", "Camera",
    "Gallery", "Stickers", "More options", "Voice message, press and hold to record",
    "Tap to react with any emoji.", "Replied to your story", "Reacted to your story",
    "Swipe any message to reply", "Tap and hold messages to forward",
    "Swipe up to turn on disappearing messages", "Blend", "Instagram Calling Dropdown",
    "Home", "Reels", "Profile", "Search and explore", "Message unavailable", "Like", "Comment",
    "Share", "Save", "Follow", "Following", "More", "Audio", "Send", "Search",
    "Double tap to like.",
}

MEDIA_BY = re.compile(r"^(Reel|Post|Photo|Video|Carousel) by (\S+?)\.(\s|$)")
LONG_DIGITS = re.compile(r"\d{6,}")


def is_emoji_only(s: str) -> bool:
    """True for a single short emoji sequence such as a reaction ("😂", "❤️", "👍🏽").

    Fancy-letter names (𝐀𝐍𝐒𝐇𝐔𝐋, 🇷 🇦 🇻 🇮, Ⓐ…) are not emoji: letters, regional
    indicators, enclosed alphanumerics and anything containing a space are rejected."""
    stripped = s.strip()
    if not stripped or len(stripped) > 12 or any(ch.isspace() for ch in stripped):
        return False
    for ch in stripped:
        cp = ord(ch)
        if cp in (0x200D, 0xFE0F) or 0x1F3FB <= cp <= 0x1F3FF:
            continue  # joiners, variation selectors, skin tones
        if (0x1F1E6 <= cp <= 0x1F1FF or 0x2460 <= cp <= 0x24FF or 0x1F100 <= cp <= 0x1F1FF
                or 0x3200 <= cp <= 0x32FF):
            return False  # regional indicators, enclosed letters/numbers: can spell a name
        if unicodedata.category(ch) not in ("So", "Sk"):
            return False
    return True


class Pseudonyms:
    def __init__(self, prefix: str):
        self.prefix = prefix
        self.map = {}

    def __call__(self, real: str) -> str:
        key = real.strip()
        if key not in self.map:
            self.map[key] = f"{self.prefix}{len(self.map) + 1}"
        return self.map[key]


def short_id(rid: str) -> str:
    return rid.rsplit("/", 1)[-1] if rid else ""


def sanitize(root: ET.Element) -> ET.Element:
    creators = Pseudonyms("creator")
    captions = Pseudonyms("caption")

    def clean(value: str, rid: str) -> str:
        if not value:
            return value
        sid = short_id(rid)
        if sid in AUTHOR_IDS:
            return creators(value)
        if sid in CAPTION_IDS:
            return captions(value)
        if value.strip() in ALLOWED or is_emoji_only(value):
            return value
        m = MEDIA_BY.match(value)
        if m:
            return f"{m.group(1)} by {creators(m.group(2))}. Double tap to like."
        return "[redacted]"

    for node in root.iter("node"):
        rid = node.get("resource-id", "")
        for attr in ("text", "content-desc"):
            if attr in node.attrib:
                node.set(attr, clean(node.get(attr, ""), rid))
        if rid:
            node.set("resource-id", LONG_DIGITS.sub(lambda m: "0" * len(m.group()), rid))
        # uiautomator's own dumps carry these; they're noise for the tests.
        for noisy in ("checkable", "checked", "enabled", "focusable", "focused", "long-clickable",
                      "password", "selected", "NAF", "drawing-order", "hint", "display-id"):
            node.attrib.pop(noisy, None)
    return root


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("input", help="raw XML dump")
    ap.add_argument("-o", "--output", help="write here instead of stdout")
    args = ap.parse_args()

    tree = ET.parse(args.input)
    root = sanitize(tree.getroot())
    root.set("sanitized", "true")
    ET.indent(tree, space="  ")
    out = ET.tostring(root, encoding="unicode")
    text = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n" + out + "\n"
    if args.output:
        with open(args.output, "w", encoding="utf-8") as f:
            f.write(text)
    else:
        sys.stdout.write(text)
    return 0


if __name__ == "__main__":
    sys.exit(main())
