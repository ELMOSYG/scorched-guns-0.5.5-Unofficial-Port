"""Build the tag vocabulary of a jar or a data folder, and print it as tag ids.

Several different things have to be indexed to answer "does this tag still exist on
1.21.1":  the 1.20.1 Forge vocabulary, the NeoForge 21.1 vocabulary, the vanilla
vocabulary (which in a dev workspace lives in the client-extra jar, not in the merged
jar), the mod's own tree under src/main/resources, and every optional mod jar.

This is the shared index builder; compare_tag_surface.py does the comparing. Both are
read-only.

usage:
    python tools/tag_surface.py <jar-or-dir> [<jar-or-dir> ...]
    python tools/tag_surface.py --files <jar-or-dir>     # also print one location per tag
    python tools/tag_surface.py --registry item <dir>    # restrict to one registry
"""
from __future__ import annotations

import collections
import re
import sys
import zipfile

# data/<ns>/tags/<registry>/<path>.json, where <registry> is either a bare registry name
# (1.21 layout: tags/item/) or a directory group (1.20 layout: tags/items/, tags/blocks/).
# Every one of these is the registry's name, so the tag id drops it.
TAG_PATH = re.compile(r"^(?:.*/)?data/([a-z0-9_.-]+)/tags/(.+)$")
TAG_FILE = re.compile(r"/tags/.*\.json$")

REGISTRIES = {
    "item", "block", "fluid", "entity_type", "game_event", "enchantment",
    "painting_variant", "structure", "point_of_interest_type", "banner_pattern",
    "instrument", "jukebox_song", "cat_variant", "wolf_variant", "frog_variant",
    "damage_type", "trim_material", "trim_pattern", "menu", "recipe_serializer",
    "mob_effect", "attribute", "potion", "worldgen", "configured_feature",
    "placed_feature", "biome", "template_pool", "processor_list", "density_function",
    "noise_settings", "carver", "feature", "flat_level_generator_preset",
    "multi_noise_biome_source_parameter_list", "structure_set", "terrain_adjustment",
    "material_condition", "rule_test", "rule_block_entity_modifier", "spawn_condition",
}


def resolve_source(name: str, *fallbacks: str) -> str:
    """Find a loader jar, preferring the staged copy inside the workspace.

    `.refs/*.jar` is the copy this repo keeps for tooling: reading the same jar straight
    out of the gradle cache is intermittently denied to a child python process, which
    shows up as a confusing FileNotFoundError on a path that plainly exists. Fallbacks
    keep the tools usable if the staged copies have not been made yet.
    """
    import os
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    candidates = [os.path.join(root, ".refs", name)] + list(fallbacks)
    for candidate in candidates:
        if os.path.exists(candidate):
            return candidate
    raise SystemExit("cannot find %s; looked in:\n  %s" % (name, "\n  ".join(candidates)))


def tag_id(under_tags: str) -> tuple:
    """(registry, path) for a path under tags/.

    `item/dusts/nickel` -> (`item`, `dusts/nickel`) — the id is c:dusts/nickel.
    `worldgen/biome/is_plains` -> (`biome`, `is_plains`) — the id is c:is_plains.
    `blocks/ores` -> (`block`, `ores`) — singular/plural is a layout detail, not part
    of the id, so it is normalised away here.
    """
    parts = under_tags.replace("\\", "/").split("/")
    if parts and parts[-1].endswith(".json"):
        parts[-1] = parts[-1][:-5]
    if len(parts) < 2 or not parts[-1]:
        return None, None
    head = parts[0]
    if head == "worldgen" and len(parts) > 2:
        return parts[1], "/".join(parts[2:])
    # tags/item -> item ; tags/items -> item. The plural is purely a layout detail of
    # the 1.20 data pack format, so it is normalised away before comparing vocabularies.
    # Note this must NOT consult REGISTRIES first: `ores/anthralite` is a tag path under
    # the block registry, not a registry called `ores`.
    reg = head[:-1] if head.endswith("s") and len(head) > 2 else head
    return reg, "/".join(parts[1:])


def from_jar(path: str) -> dict:
    """{tag id: [entry names]} for one jar."""
    out = collections.defaultdict(list)
    with zipfile.ZipFile(path) as zf:
        for name in zf.namelist():
            if not TAG_FILE.search(name):
                continue
            m = TAG_PATH.match(name)
            if not m:
                continue
            ns, under = m.group(1), m.group(2)
            reg, rest = tag_id(under)
            if reg is None or not rest:
                continue
            out["%s:%s" % (ns, rest)].append(name)
    return out


def from_dir(root: str) -> dict:
    """{tag id: [relative file names]} for a <...>/data tree."""
    import os
    out = collections.defaultdict(list)
    for base, _dirs, names in os.walk(root):
        for name in names:
            if not name.endswith(".json"):
                continue
            full = os.path.join(base, name)
            rel = os.path.relpath(full, root).replace("\\", "/")
            m = TAG_PATH.match("data/" + rel)
            if not m:
                continue
            ns, under = m.group(1), m.group(2)
            reg, rest = tag_id(under)
            if reg is None or not rest:
                continue
            out["%s:%s" % (ns, rest)].append(rel)
    return out


def load(spec: str) -> dict:
    import os
    if spec.endswith((".jar", ".zip")):
        return from_jar(spec)
    return from_dir(spec)


def main() -> int:
    args = sys.argv[1:]
    files = "--files" in args
    registry = None
    if "--registry" in args:
        i = args.index("--registry")
        registry = args[i + 1].lower()
        del args[i:i + 2]
    args = [a for a in args if a != "--files"]
    if not args:
        print(__doc__)
        return 2
    total = 0
    for spec in args:
        tags = load(spec)
        if registry:
            tags = {k: v for k, v in tags.items() if k.split(":")[0] and tag_registry(k) == registry}
        print("=== %s : %d tag ids" % (spec, len(tags)))
        by_ns = collections.Counter(k.split(":")[0] for k in tags)
        print("    namespaces: %s" % dict(by_ns.most_common()))
        for key in sorted(tags):
            if files:
                print("  %-60s %s" % (key, tags[key][0]))
            else:
                print("  %s" % key)
        total += len(tags)
    return 0


_REG_OF = {}


def tag_registry(tag_id: str) -> str:
    return _REG_OF.get(tag_id, "?")


def build_registry_map(specs) -> None:
    """Fill _REG_OF from the raw files, so --registry works."""
    import os
    for spec in specs:
        if spec.endswith((".jar", ".zip")):
            with zipfile.ZipFile(spec) as zf:
                for name in zf.namelist():
                    if not TAG_FILE.search(name):
                        continue
                    m = TAG_PATH.match(name)
                    if m:
                        reg, rest = tag_id(m.group(2))
                        if rest:
                            _REG_OF["%s:%s" % (m.group(1), rest)] = reg
        elif os.path.isdir(spec):
            for base, _d, names in os.walk(spec):
                for name in names:
                    if not name.endswith(".json"):
                        continue
                    rel = os.path.relpath(os.path.join(base, name), spec).replace("\\", "/")
                    m = TAG_PATH.match("data/" + rel)
                    if m:
                        reg, rest = tag_id(m.group(2))
                        if rest:
                            _REG_OF["%s:%s" % (m.group(1), rest)] = reg


if __name__ == "__main__":
    build_registry_map([a for a in sys.argv[1:] if not a.startswith("--") and a not in ("item", "block", "fluid", "entity_type")])
    sys.exit(main())
