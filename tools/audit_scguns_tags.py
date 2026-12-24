"""Check the mod's own tag ids: does every `scguns:*` tag the code names actually ship?

Same failure mode as the `forge:`/`c:` renames, one level in: `ItemTags.create(...)` for a
tag that no file defines resolves to the empty tag, so `stack.is(tag)` is false for
everything and the branch silently never runs. Two sources of tag ids:

  * ModTags.java - the literal `tag("name")` declarations, parsed from the file that owns
    them rather than from any `tag("...")` string in the tree (which also matches sound
    names, animation paths and texture paths);
  * every other file - `ResourceLocation.fromNamespaceAndPath("scguns", "...")` and
    `getTagName()`/`getAmmoTag()` style lookups, reported so they can be checked by hand.

usage: python tools/audit_scguns_tags.py
"""
from __future__ import annotations

import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from flatten_tags import load_dir  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JAVA = os.path.join(ROOT, "src", "main", "java")
DATA = os.path.join(ROOT, "src", "main", "resources")
MODTAGS = os.path.join(JAVA, "top", "ribs", "scguns", "init", "ModTags.java")

DECL = re.compile(r'tag\("([a-z0-9_/]+)"\)')
FROM_NS = re.compile(r'fromNamespaceAndPath\(\s*"scguns"\s*,\s*"([a-z0-9_/]+)"'
                     r'|location\(\s*"scguns"\s*,\s*"([a-z0-9_/]+)"')


def declared_in_modtags() -> dict:
    """{id: [tag names]} grouped by the registry directory the id belongs in."""
    text = open(MODTAGS, encoding="utf-8").read()
    # Split on the nested class declarations; the block of text after each `class X`
    # belongs to one registry.
    groups = {}
    for match in re.finditer(r"public static class (\w+)\b(.*?)(?=\n   public static class |\Z)",
                             text, re.S):
        name, body = match.group(1), match.group(2)
        groups[name] = sorted(set(DECL.findall(body)))
    # ModTags.Blocks/Entities/Items -> the registry directory used on disk.
    return groups


DIR_OF = {"Blocks": "block", "Entities": "entity_type", "Items": "item"}


def main() -> int:
    shipped = load_dir(DATA)
    shipped_scguns = {k for k in shipped if k.startswith("scguns:")}

    problems = []
    checked = 0
    for group, names in declared_in_modtags().items():
        reg = DIR_OF.get(group, "item")
        for name in names:
            tag = "scguns:%s" % name
            checked += 1
            if tag in shipped_scguns:
                continue
            # A tag can legitimately be absent when it is only a lookup filter, but then
            # nothing can ever match it, which is worth a human decision rather than
            # silence. Report it with the registry so the fix is obvious.
            problems.append((tag, reg, group))

    print("ModTags declares %d tag ids; the port ships %d scguns:* tags"
          % (checked, len(shipped_scguns)))
    if problems:
        print()
        for tag, reg, group in problems:
            print("  UNSHIPPED %-40s (declared in ModTags.%s; expected data/scguns/tags/%s/%s.json)"
                  % (tag, group, reg, tag.split(":", 1)[1]))
    print()
    print("-> %d declared tag(s) with no tag file" % len(problems))

    # Every other scguns: tag id named in Java, for manual review.
    others = {}
    for base, _dirs, names in os.walk(JAVA):
        for name in names:
            if not name.endswith(".java"):
                continue
            path = os.path.join(base, name)
            if os.path.abspath(path) == os.path.abspath(MODTAGS):
                continue
            text = open(path, encoding="utf-8", errors="replace").read()
            for match in FROM_NS.finditer(text):
                tag = "scguns:%s" % (match.group(1) or match.group(2))
                others.setdefault(tag, os.path.relpath(path, ROOT))
    print()
    print("=== other scguns: ids named in Java (check against the data by hand) ===")
    for tag in sorted(others):
        mark = "ok " if tag in shipped_scguns else "?? "
        print("  %s%-40s %s" % (mark, tag, others[tag]))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
