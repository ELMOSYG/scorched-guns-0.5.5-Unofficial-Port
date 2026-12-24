"""Flatten tags to the item ids they actually resolve to, and compare across versions.

A tag reference that still compiles and still loads can be wrong because the *contents*
changed. `#forge:glass` on 1.20.1 resolved (through #forge:stained_glass and friends) to
every glass block; NeoForge's `#c:glass_blocks` is the same idea but its sub-tag names
changed shape (`#c:glass_blocks/cheap` instead of `#forge:stained_glass`), so the only way
to know whether a reference is still equivalent is to follow the `#` links and compare the
resulting item sets.

This resolves tags recursively (depth-limited, with a cycle guard) and prints the resolved
members for the pairs under test, side by side:

    1.20.1 Forge universal   ->  data/forge/tags/{items,blocks,...}
    1.21.1 NeoForge universal ->  data/{c,neoforge}/tags/{item,block,...}
    1.21.1 vanilla resources  ->  data/minecraft/tags/...
    this port                 ->  src/main/resources/data/...

usage:
    python tools/flatten_tags.py c:glass_blocks c:gunpowders c:tools ...
    python tools/flatten_tags.py --all c:       # every c: tag NeoForge defines
"""
from __future__ import annotations

import collections
import json
import os
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from tag_surface import tag_id, TAG_PATH, TAG_FILE, resolve_source  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FORGE_1201 = resolve_source(
    "forge-1.20.1-47.4.10-universal.jar",
    r"C:\Users\len\.gradle\caches\forge_gradle\maven_downloader\net\minecraftforge"
    r"\forge\1.20.1-47.4.10\forge-1.20.1-47.4.10-universal.jar")
NEOFORGE_211 = resolve_source(
    "neoforge-21.1.249-universal.jar",
    r"C:\Users\len\.gradle\caches\modules-2\files-2.1\net.neoforged\neoforge"
    r"\21.1.249\6bb029ee4e7c4893495d75909208bbc3f6d97b55\neoforge-21.1.249-universal.jar")
VANILLA_1211 = os.path.join(ROOT, "build", "moddev", "artifacts",
                            "neoforge-21.1.249-client-extra-aka-minecraft-resources.jar")
MOD_055 = os.path.join(ROOT, "需要移植的mod", "ScorchedGuns-0.5.5-1.20.1.jar")
PORT = os.path.join(ROOT, "src", "main", "resources")


def entries_of(body):
    values = body.get("values") if isinstance(body, dict) else body
    if not isinstance(values, list):
        return []
    out = []
    for entry in values:
        if isinstance(entry, str):
            out.append(entry)
        elif isinstance(entry, dict) and "id" in entry:
            out.append(entry["id"])
    return out


def load_jar(path: str) -> dict:
    """{full tag id: [entries]} with the registry normalised to the singular name."""
    out = {}
    with zipfile.ZipFile(path) as zf:
        for name in zf.namelist():
            if not TAG_FILE.search(name):
                continue
            m = TAG_PATH.match(name)
            if not m:
                continue
            reg, rest = tag_id(m.group(2))
            if not rest:
                continue
            try:
                body = json.loads(zf.read(name).decode("utf-8"))
            except Exception:
                continue
            out["%s:%s" % (m.group(1), rest)] = entries_of(body)
    return out


def load_dir(root: str) -> dict:
    out = {}
    for base, _dirs, names in os.walk(root):
        for name in names:
            if not name.endswith(".json"):
                continue
            full = os.path.join(base, name)
            rel = os.path.relpath(full, root).replace("\\", "/")
            m = TAG_PATH.match("data/" + rel)
            if not m:
                continue
            reg, rest = tag_id(m.group(2))
            if not rest:
                continue
            try:
                body = json.loads(open(full, encoding="utf-8").read())
            except Exception:
                continue
            out["%s:%s" % (m.group(1), rest)] = entries_of(body)
    return out


def resolve(tag: str, tables: dict, depth: int = 0, seen=None) -> tuple:
    """(items, unresolved tag refs) for a tag, following # links through every table.

    A sub-tag reference is looked up as written first, then in the other loader namespace:
    NeoForge's `c:is_general` refers to `#c:is_plains`, while the 1.20.1 file it replaces
    refers to `#forge:is_plains`. Without the fallback those land in `missing` on one side
    only, and a tag whose sub-tag merely moved namespace looks like a tag whose contents
    cannot be determined.
    """
    if seen is None:
        seen = set()
    if tag in seen or depth > 8:
        return [], []
    seen = seen | {tag}
    items, missing = [], []
    for entry in tables.get(tag, []):
        if entry.startswith("#"):
            ref = entry[1:]
            alternatives = [ref]
            ns, _, path = ref.partition(":")
            if ns == "forge":
                alternatives += ["c:%s" % path, "neoforge:%s" % path]
            elif ns in ("c", "neoforge"):
                alternatives.append("forge:%s" % path)
            hit = next((alt for alt in alternatives if alt in tables), None)
            if hit:
                sub_items, sub_missing = resolve(hit, tables, depth + 1, seen)
                items += sub_items
                missing += sub_missing
            else:
                missing.append(ref)
        else:
            items.append(entry)
    return items, missing


def main() -> int:
    args = sys.argv[1:]
    all_prefix = None
    if "--all" in args:
        all_prefix = args[args.index("--all") + 1]
        args = [a for a in args if a not in ("--all", all_prefix)]

    forge = load_jar(FORGE_1201)
    neo = load_jar(NEOFORGE_211)
    vanilla = load_jar(VANILLA_1211)
    mod055 = load_jar(MOD_055)
    port = load_dir(PORT)

    # One table per side: the loader plus the mod's own contribution to the same ids,
    # because that is what the game sees once a data pack merges.
    legacy_tables = dict(forge)
    for key, vals in mod055.items():
        legacy_tables.setdefault(key, [])
        legacy_tables[key] = list(legacy_tables[key]) + list(vals)
    modern_tables = dict(vanilla)
    modern_tables.update(neo)
    for key, vals in port.items():
        modern_tables.setdefault(key, [])
        modern_tables[key] = list(modern_tables[key]) + list(vals)

    if all_prefix:
        wanted = sorted(t for t in modern_tables if t.startswith(all_prefix + ":"))
    else:
        wanted = args
    if not wanted:
        print(__doc__)
        return 2

    for tag in wanted:
        ns, _, path = tag.partition(":")
        legacy_candidates = [tag]
        if ns == "c":
            legacy_candidates.append("forge:%s" % path)
        print("### %s" % tag)
        for label, table, cands in (("1.20.1", legacy_tables, legacy_candidates),
                                    ("1.21.1", modern_tables, [tag])):
            found = [c for c in cands if c in table]
            if not found:
                print("   %-7s <tag not defined by loader or mod>" % label)
                continue
            items, missing = [], []
            for cand in found:
                i, m = resolve(cand, table)
                items += i
                missing += m
            items = sorted(set(items))
            print("   %-7s %3d item(s)%s" % (label, len(items), ("  via %s" % ", ".join(found))))
            if items:
                print("           %s" % ", ".join(items))
            if missing:
                print("           unresolved sub-tags: %s" % ", ".join(sorted(set(missing))))
        print()
    return 0


if __name__ == "__main__":
    sys.exit(main())
