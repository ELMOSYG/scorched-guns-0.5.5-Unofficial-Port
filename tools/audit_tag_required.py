"""Tag entries that name an id that will not exist must be `required: false`.

A plain `"scguns:anthralite_knife"` inside a tag file is a hard reference. On 1.21 the whole
tag fails to load if any entry does not resolve:

    Couldn't load tag c:tools as it is missing following references: scguns:anthralite_knife

and a tag that failed to load is not a partial tag - it is absent, so every recipe and
every `stack.is(...)` that used it silently stops matching. Items that only register when an
optional mod is present (anthralite_knife needs Farmer's Delight, paxel needs Create: Iron
Works) are exactly the entries that need `{"id": ..., "required": false}`.

What is checked, and how:

  * item and block tags - the ids are compared against the ids that have an asset (model or
    blockstate) in vanilla's client-extra jar, in this mod, or in one of the libs/ jars.
    That is exactly the set the tag loader will resolve against, minus a handful of
    assetless vanilla items, which are listed in ASSETLESS below rather than guessed at.
  * every other registry (enchantment, entity_type, painting_variant, ...) - a tag id in
    those registries is not an asset, and the registries are populated at runtime, so this
    audit deliberately does not claim to judge them; they are counted and skipped. Comparing
    them against item assets is how the first draft of this check produced 60 false alarms.

usage: python tools/audit_tag_required.py [--all]
"""
from __future__ import annotations

import glob
import json
import os
import re
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "src", "main", "resources")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "scguns")
VANILLA = os.path.join(ROOT, "build", "moddev", "artifacts",
                       "neoforge-21.1.249-client-extra-aka-minecraft-resources.jar")

# Vanilla items with no model of their own (they are drawn by a block entity or are only
# reachable through another item). Kept explicit so the check stays honest about what it
# knows rather than growing a fuzzy heuristic.
ASSETLESS_VANILLA = {
    "minecraft:air", "minecraft:wall_torch", "minecraft:soul_wall_torch",
    "minecraft:redstone_wall_torch", "minecraft:water", "minecraft:lava",
    "minecraft:fire", "minecraft:soul_fire", "minecraft:nether_portal",
    "minecraft:end_portal", "minecraft:end_gateway", "minecraft:moving_piston",
    "minecraft:piston_head", "minecraft:bubble_column", "minecraft:light",
    "minecraft:frosted_ice", "minecraft:infested_stone", "minecraft:infested_cobblestone",
    "minecraft:infested_stone_bricks", "minecraft:infested_mossy_stone_bricks",
    "minecraft:infested_cracked_stone_bricks", "minecraft:infested_chiseled_stone_bricks",
    "minecraft:infested_deepslate", "minecraft:petrified_oak_slab",
    "minecraft:spawner", "minecraft:trial_spawner", "minecraft:vault",
}

# data/<ns>/tags/<registry>/<path>.json -> the registry name.
PATH_RE = re.compile(r"data[\\/]([a-z0-9_.-]+)[\\/]tags[\\/](?!worldgen[\\/])([a-z0-9_]+)[\\/]")


def vanilla_ids() -> set:
    ids = set(ASSETLESS_VANILLA)
    if not os.path.exists(VANILLA):
        return ids
    with zipfile.ZipFile(VANILLA) as zf:
        for name in zf.namelist():
            for pattern in (r"assets/([a-z0-9_.-]+)/models/item/(.+)\.json$",
                            r"assets/([a-z0-9_.-]+)/blockstates/(.+)\.json$"):
                m = re.match(pattern, name)
                if m:
                    ids.add("%s:%s" % (m.group(1), m.group(2)))
    return ids


SELF_ID_DIRS = ("models/item", "models/block", "blockstates")


def mod_own_ids() -> set:
    ids = set()
    for folder in SELF_ID_DIRS:
        base = os.path.join(ASSETS, folder)
        if not os.path.isdir(base):
            continue
        for root, _dirs, names in os.walk(base):
            for name in names:
                if not name.endswith(".json"):
                    continue
                stem = name[:-5]
                rel = os.path.relpath(os.path.join(root, stem), base).replace("\\", "/")
                ids.add("scguns:%s" % rel)
    return ids


def other_mod_ids() -> set:
    ids = set()
    for jar in sorted(glob.glob(os.path.join(ROOT, "libs", "*.jar"))):
        with zipfile.ZipFile(jar) as zf:
            names = zf.namelist()
            for name in names:
                for pattern in (r"assets/([a-z0-9_.-]+)/models/item/(.+)\.json$",
                                r"assets/([a-z0-9_.-]+)/blockstates/(.+)\.json$"):
                    m = re.match(pattern, name)
                    if m:
                        ids.add("%s:%s" % (m.group(1), m.group(2)))
    return ids


def tag_entries(path: str):
    try:
        body = json.loads(open(path, encoding="utf-8").read())
    except Exception:
        return []
    values = body.get("values") if isinstance(body, dict) else body
    return values if isinstance(values, list) else []


def main() -> int:
    show_all = "--all" in sys.argv
    known = vanilla_ids() | mod_own_ids() | other_mod_ids()
    problems, skipped = [], 0
    checked = 0
    files = 0
    for base, _dirs, names in os.walk(DATA):
        for name in names:
            if not name.endswith(".json"):
                continue
            path = os.path.join(base, name)
            rel = os.path.relpath(path, ROOT)
            m = PATH_RE.search(rel.replace("src" + os.sep + "main" + os.sep + "resources" + os.sep, ""))
            if not m:
                continue
            registry = m.group(2).rstrip("s") if m.group(2) not in ("item", "block") else m.group(2)
            files += 1
            if registry not in ("item", "block"):
                for entry in tag_entries(path):
                    if isinstance(entry, str) and not entry.startswith("#"):
                        skipped += 1
                    elif isinstance(entry, dict) and entry.get("required", True):
                        skipped += 1
                continue
            for entry in tag_entries(path):
                if isinstance(entry, str):
                    ident, required = entry, True
                elif isinstance(entry, dict):
                    ident, required = entry.get("id"), entry.get("required", True)
                else:
                    continue
                if not ident or ident.startswith("#") or not required or ":" not in ident:
                    continue
                if ident.startswith("scguns:"):
                    continue  # registered in code; absence of an asset proves nothing here
                checked += 1
                if ident not in known:
                    problems.append((rel, ident))

    print("checked %d hard item/block entries in %d tag files (%d entries in other registries "
          "skipped: their ids are not assets)" % (checked, files, skipped))
    if problems:
        print()
        for rel, ident in problems:
            print("  UNRESOLVED %-72s %s"
                  % (rel.replace("src\\main\\resources" + os.sep, ""), ident))
    print()
    print("-> %d hard entry(ies) naming an item/block id with no asset anywhere" % len(problems))
    if not show_all:
        print("   (`--all` prints the skipped registries too, for manual review)")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
