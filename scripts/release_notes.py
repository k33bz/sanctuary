#!/usr/bin/env python3
"""Release notes for a tag: that version's CHANGELOG.md entry.

release.yml gives the output to `gh release create`, and publish.yml sends a release's text on to
Modrinth, so the changelog entry is what players read in both places.

    python3 scripts/release_notes.py v0.8.23.0+26.4.1 > notes.md

The changelog is wrapped at a fixed width, and GitHub shows every line end of a release as a line
break. Each paragraph and list item is therefore joined onto one line; nothing else changes.
Exits 1 when the version has no entry, so the caller can fall back.
"""
import re
import sys

BULLET = re.compile(r"^\s*[-*+]\s+\S")
ORDERED = re.compile(r"^\s*(\d{1,9})[.)]\s+\S")
# A line that is a block of its own: heading, table row, quote, rule.
ALONE = re.compile(r"^\s*(#{1,6}\s|\||>|([-*_])(\s*\2){2,}\s*$)")
FENCE = re.compile(r"^\s*(```|~~~)")


def entry(changelog, version):
    """The lines under `## <version>`, or the older `## [<version>] - date`, up to the next heading of
    that level or above."""
    heading = re.compile(r"^##\s+\[?" + re.escape(version) + r"\]?(\s|$)")
    out, inside = [], False
    for line in changelog.splitlines():
        if re.match(r"^##?\s", line):
            if inside:
                break
            inside = heading.match(line) is not None
            continue
        if inside:
            out.append(line.rstrip())
    while out and not out[0]:
        out.pop(0)
    while out and not out[-1]:
        out.pop()
    return out


def unwrap(lines):
    """Joins the wrapped lines of each paragraph and list item."""
    out, open_text, fenced = [], False, False  # open_text: the last line can take a continuation
    for line in lines:
        if FENCE.match(line):
            fenced = not fenced
            out.append(line)
            open_text = False
        elif fenced:
            out.append(line)
        elif not line.strip() or ALONE.match(line):
            out.append(line)
            open_text = False
        else:
            ordered = ORDERED.match(line)
            # As in CommonMark, inside running text only "1." starts a numbered list: a wrapped line
            # that happens to begin with "100. " is still the same sentence.
            starts_item = BULLET.match(line) or (ordered and (not open_text or ordered.group(1) == "1"))
            if starts_item or not open_text:
                out.append(line)
                open_text = True
            else:
                out[-1] += " " + line.strip()
    return out


def main(argv):
    if len(argv) < 2:
        print(__doc__, file=sys.stderr)
        return 2
    version = argv[1].removeprefix("refs/tags/").removeprefix("v").split("+", 1)[0]
    path = argv[2] if len(argv) > 2 else "CHANGELOG.md"
    with open(path, encoding="utf-8") as f:
        lines = unwrap(entry(f.read(), version))
    if not lines:
        print(f"no entry for {version} in {path}", file=sys.stderr)
        return 1
    print("\n".join(lines))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
