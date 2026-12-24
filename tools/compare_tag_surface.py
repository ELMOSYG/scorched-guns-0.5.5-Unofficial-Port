"""Compare the tags this port defines and references with the tags 1.21.1 actually has.

The question this answers: after moving from 1.20.1/Forge to 1.21.1/NeoForge, is every
tag name the mod uses still the name the game spells? A tag nobody defines is not an
error - it is an empty tag - so a rename shows up as silently missing items, never as a
log line. `forge:gunpowder` -> `c:gunpowders` and `forge:glass` -> `c:glass_blocks` were
two such slips; this checks for the rest.

Three checks:

  A. AVAILABILITY. Every tag the port ships or references must be defined by something
     that will actually be installed: NeoForge, vanilla, one of the libs/ jars, or the
     mod itself. Anything else can only ever be empty.
  B. RENAME. For every `forge:`/`neoforge:` tag the port references, ask whether the
     modern namespace spells it the same way. If the exact name is missing but a
     same-stem variant exists (`c:gunpowders` for `c:gunpowder`), that is the fingerprint
     of a rename slip, reported even though the mod's own private tag makes it "available".
  C. MEMBERSHIP. When both sides define the same tag id, compare the contents. A tag can
     keep its name and still change meaning.

usage:
    python tools/compare_tag_surface.py              # all three checks
    python tools/compare_tag_surface.py --check A    # one check
    python tools/compare_tag_surface.py --quiet      # only failures/counts
"""
from __future__ import annotations

import collections
import glob
import json
import os
import re
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from tag_surface import load, TAG_PATH, TAG_FILE, tag_id, resolve_source  # noqa: E402
from flatten_tags import load_jar, load_dir, resolve as flat  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "src", "main", "resources")
SRC = os.path.join(ROOT, "src", "main", "java")
TAGDIR = os.path.join(ROOT, "build-logs", "tags")

FORGE_1201 = resolve_source(
    "forge-1.20.1-47.4.10-universal.jar",
    r"C:\Users\len\.gradle\caches\forge_gradle\maven_downloader\net\minecraftforge"
    r"\forge\1.20.1-47.4.10\forge-1.20.1-47.4.10-universal.jar")
NEOFORGE_211 = resolve_source(
    "neoforge-21.1.249-universal.jar",
    r"C:\Users\len\.gradle\caches\modules-2\files-2.1\net.neoforged\neoforge"
    r"\21.1.249\6bb029ee4e7c4893495d75909208bbc3f6d97b55\neoforge-21.1.249-universal.jar")
# The real 1.20.1 vanilla tags. Without them every tag the mod points at a #minecraft:
# sub-tag cannot be compared at all - which is exactly how the first version of check C
# produced seven "the contents shrank" reports that were really missing data.
VANILLA_1201 = resolve_source(
    "vanilla-1.20.1-client-extra.jar",
    r"C:\Users\len\.gradle\caches\forge_gradle\minecraft_repo\versions\1.20.1\client-extra.jar")
VANILLA_1211 = os.path.join(ROOT, "build", "moddev", "artifacts",
                            "neoforge-21.1.249-client-extra-aka-minecraft-resources.jar")
MOD_055 = os.path.join(ROOT, "需要移植的mod", "ScorchedGuns-0.5.5-1.20.1.jar")

# A tag named in an ingredient, a tag list entry, a loot condition, or Java code. Bare
# "c:"-looking strings are everywhere in codecs, so only #-prefixed or "tag":-field
# strings count, plus the explicit TagKey.create(...) calls in Java.
HASH_REF = re.compile(r'"#([a-z0-9_.-]+):([a-z0-9_/.+-]+)"')
TAG_FIELD = re.compile(r'"tag"\s*:\s*"#?([a-z0-9_.-]+):([a-z0-9_/.+-]+)"')
JAVA_REF = re.compile(r'(?:TagKey|ItemTags|BlockTags|EntityTypeTags|FluidTags|BiomeTags|'
                      r'StructureTags|EnchantmentTags|GameEventTags|PaintingVariantTags|'
                      r'InstrumentTags|PointOfInterestTypeTags)\s*\.\s*create\s*\(([^;]*?)\)\s*;', re.S)
JAVA_NS = re.compile(r'(?:fromNamespaceAndPath\(\s*"([a-z0-9_.-]+)"\s*,\s*"([^"]+)"'
                     r'|ResourceLocation\(\s*"([a-z0-9_.-]+):([^"]+)"'
                     r'|location\(\s*"([a-z0-9_.-]+)"\s*,\s*"([^"]+)")')

SKIP_DIRS = {"build", ".git", "run", ".gradle", ".refs", "build-logs"}


def read_text(path: str) -> str:
    with open(path, encoding="utf-8", errors="replace") as fh:
        return fh.read()


def iter_files(roots, exts):
    for root in roots:
        for base, dirs, names in os.walk(root):
            dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
            for name in names:
                if name.endswith(exts):
                    yield os.path.join(base, name)


def load_surface(path: str) -> set:
    cached = os.path.join(TAGDIR, "%s.txt" % path)
    if os.path.exists(cached):
        with open(cached, encoding="utf-8") as fh:
            return set(line.strip() for line in fh if line.strip())
    return set(load(path))


def collect_refs() -> dict:
    """{tag id: sorted list of 'file:line'} for everything the port names."""
    refs = collections.defaultdict(set)

    def add(tag, where):
        if tag:
            refs[tag].add(where)

    for path in iter_files([DATA], (".json",)):
        rel = os.path.relpath(path, ROOT)
        text = read_text(path)
        for ns, tag in HASH_REF.findall(text):
            add("%s:%s" % (ns, tag), rel)
        for ns, tag in TAG_FIELD.findall(text):
            add("%s:%s" % (ns, tag), rel)
    for path in iter_files([SRC], (".java",)):
        rel = os.path.relpath(path, ROOT)
        text = read_text(path)
        for hit in JAVA_REF.finditer(text):
            inner = hit.group(1)
            for m in JAVA_NS.finditer(inner):
                g = m.groups()
                if g[0]:
                    add("%s:%s" % (g[0], g[1]), rel)
                elif g[2]:
                    add("%s:%s" % (g[2], g[3]), rel)
                elif g[4]:
                    add("%s:%s" % (g[4], g[5]), rel)
    return refs


def tag_members_from_jar(jar: str, want_ns=None) -> dict:
    """{tag id: sorted members} read from the JSON inside a jar."""
    out = {}
    with zipfile.ZipFile(jar) as zf:
        for name in zf.namelist():
            if not TAG_FILE.search(name):
                continue
            m = TAG_PATH.match(name)
            if not m:
                continue
            ns = m.group(1)
            if want_ns and ns not in want_ns:
                continue
            reg, rest = tag_id(m.group(2))
            if not rest:
                continue
            try:
                body = json.loads(zf.read(name).decode("utf-8"))
            except Exception:
                continue
            values = body.get("values") if isinstance(body, dict) else body
            if not isinstance(values, list):
                continue
            members = []
            for entry in values:
                if isinstance(entry, str):
                    members.append(entry)
                elif isinstance(entry, dict) and "id" in entry:
                    members.append(("#" if entry.get("required") is False else "") + entry["id"])
            out["%s:%s" % (ns, rest)] = sorted(members)
    return out


def tag_members_from_dir(root: str) -> dict:
    out = {}
    for base, dirs, names in os.walk(root):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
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
                body = json.loads(read_text(full))
            except Exception:
                continue
            values = body.get("values") if isinstance(body, dict) else body
            if not isinstance(values, list):
                continue
            members = []
            for entry in values:
                if isinstance(entry, str):
                    members.append(entry)
                elif isinstance(entry, dict) and "id" in entry:
                    members.append(("#" if entry.get("required") is False else "") + entry["id"])
            out["%s:%s" % (m.group(1), rest)] = sorted(members)
    return out


def modern_equivalents(tag: str, candidates: set) -> list:
    """Plausible modern spellings of a legacy tag name."""
    ns, _, path = tag.partition(":")
    out = []
    for other_ns in ("c", "neoforge", "minecraft"):
        for cand in ("%s:%s" % (other_ns, path), "%s:%ss" % (other_ns, path),
                     "%s:%s_blocks" % (other_ns, path), "%s:%s_block" % (other_ns, path)):
            if cand != tag and cand in candidates:
                out.append(cand)
    return sorted(set(out))


def check_availability(refs, port, neo, vanilla, libs, mod055, verbose) -> int:
    print("\n=== A. AVAILABILITY: is every tag the port uses defined by something installed? ===")
    problems = 0
    ship_problems = 0
    for tag in sorted(set(refs) | port):
        sources = []
        if tag in neo:
            sources.append("NeoForge")
        if tag in vanilla:
            sources.append("vanilla-1.21.1")
        if tag in libs:
            sources.append("libs/%s" % libs[tag])
        if tag in port:
            sources.append("the port itself")
        if sources:
            if verbose:
                print("  ok      %-42s %s" % (tag, ", ".join(sources)))
            continue
        where = sorted(refs[tag])[0] if tag in refs else "the tag file itself"
        if tag in mod055 and tag.split(":")[0] in ("forge", "neoforge"):
            partners = modern_equivalents(tag, set(neo) | set(vanilla) | set(libs))
            suffix = ("  (NeoForge has %s)" % ", ".join(partners)) if partners else ""
            print("  BROKEN  %-42s %s is gone from 1.21.1%s" % (tag, tag, suffix))
        else:
            print("  GHOST   %-42s defined by nobody; first used in %s" % (tag, where))
        problems += 1
    print("  -> %d unresolved tag name(s); %d shipped by the port" % (problems, ship_problems))
    return problems


def check_rename(refs, port, neo, vanilla, libs, mod055, verbose) -> int:
    print("\n=== B. RENAME: legacy Forge/NeoForge names vs the modern spelling ===")
    modern_all = set(neo) | set(vanilla) | set(libs)
    renamed = missing = 0
    for tag in sorted(set(refs) | set(mod055)):
        ns, _, path = tag.partition(":")
        if ns not in ("forge", "neoforge"):
            continue
        where = sorted(refs.get(tag, ["the mod's own tag tree"]))[0]
        exact = ("c:%s" % path) in modern_all or ("neoforge:%s" % path) in modern_all
        if exact:
            if verbose:
                print("  ok      %-42s -> c:%s exists" % (tag, path))
            continue
        partners = modern_equivalents(tag, modern_all)
        if partners:
            renamed += 1
            print("  RENAMED %-42s -> %s   (used in %s)" % (tag, ", ".join(partners), where))
            continue
        # A private sub-tag of the mod's own (forge:ores/anthralite, forge:dusts/niter...)
        # has no Forge-wide equivalent by construction; the port simply ships the same tag
        # under `c:`. That is the intended migration, not a missing name. Reporting these
        # as "GONE" is how the first version of this check buried the two real renames
        # under 33 lines of noise.
        c_name = "c:%s" % path
        if c_name in port or c_name in modern_all:
            if verbose:
                print("  moved   %-42s -> %s (the mod's own tag, renamed with the namespace)"
                      % (tag, c_name))
            continue
        missing += 1
        print("  GONE    %-42s no c: equivalent, and the port does not ship %s"
              % (tag, c_name))
    print("  -> %d renamed famil(ies); %d legacy name(s) with nothing on the other side"
          % (renamed, missing))
    return renamed + missing


def check_membership(refs, verbose) -> int:
    print("\n=== C. MEMBERSHIP: resolved contents of the tags the port uses, 1.20.1 vs 1.21.1 ===")
    forge = load_jar(FORGE_1201)
    neo = load_jar(NEOFORGE_211)
    vanilla = load_jar(VANILLA_1211)
    mod055 = load_jar(MOD_055)
    port = load_dir(DATA)

    # Each side is the loader's tree plus the mod's own contributions to the same ids,
    # because that is what a client ends up with once the data pack merges.
    legacy = dict(load_jar(VANILLA_1201))
    legacy.update(load_jar(FORGE_1201))
    legacy.update(load_jar(MOD_055))
    modern = dict(vanilla)
    modern.update(neo)
    for key, vals in port.items():
        modern[key] = modern.get(key, []) + list(vals)

    # `forge:glass` is the one rename where the whole family changed stem, not just the
    # namespace; everything else keeps its path. The `<colour>` leaves move with the family
    # (`forge:glass/red` -> `c:glass_blocks/red`), so they are handled by prefix below.
    STEM = {"forge:glass": "c:glass_blocks", "forge:gunpowder": "c:gunpowders",
            "forge:stained_glass": "c:glass_blocks/cheap",
            "forge:stained_glass_panes": "c:glass_panes"}

    def modern_name(tag):
        if tag in STEM:
            return STEM[tag]
        ns, _, path = tag.partition(":")
        if ns in ("forge", "neoforge"):
            if path.startswith("glass/"):
                return "c:glass_blocks/%s" % path.split("/", 1)[1]
            return "c:%s" % path
        return tag

    findings = {}
    unverifiable = []
    for tag in sorted(set(refs) | set(port)):
        candidates = [tag]
        if tag.split(":")[0] in ("c", "neoforge"):
            candidates.append("forge:%s" % tag.split(":", 1)[1])
        old_items, old_missing = set(), []
        for cand in candidates:
            items, missing = flat(cand, legacy)
            old_items |= set(items)
            old_missing += missing
        if not old_items:
            continue
        modern_tag = modern_name(tag)
        new_items, new_missing = flat(modern_tag, modern)
        new_items = set(new_items)
        lost = sorted(i for i in old_items - new_items
                      if not i.startswith(("#", "forge:", "scguns:")))
        if not lost:
            continue
        if old_missing or new_missing:
            # One side could not see a sub-tag's contents, so "it lost members" is not a
            # conclusion this data can support.
            unverifiable.append((tag, lost, sorted(set(old_missing + new_missing))))
            continue
        findings[tag] = lost

    # Which references point at the tags that shrank - that is the impact.
    for tag, lost in findings.items():
        users = sorted(refs.get(tag, []))
        print("  SHRANK  %-34s lost %2d foreign item(s): %s"
              % (tag, len(lost), ", ".join(lost[:4]) + (" ..." if len(lost) > 4 else "")))
        if users:
            print("            referenced by %s" % ", ".join(users[:4]))
        elif tag in port:
            print("            (the port ships this tag but nothing in the mod reads it)")
    for tag, lost, missing in unverifiable:
        print("  UNKNOWN %-34s cannot be decided: a sub-tag is invisible on one side (%s)"
              % (tag, ", ".join(missing[:3])))
    print("  -> %d tag(s) resolved to fewer foreign items on 1.21.1; %d undecidable"
          % (len(findings), len(unverifiable)))
    return len(findings)


def main() -> int:
    args = sys.argv[1:]
    verbose = "--quiet" not in args
    only = None
    if "--check" in args:
        only = args[args.index("--check") + 1].upper()

    refs = collect_refs()
    port = load_surface(os.path.join(ROOT, "src", "main", "resources"))
    neo = load_surface(NEOFORGE_211)
    vanilla = load_surface(VANILLA_1211)
    mod055 = load_surface(MOD_055)
    libs = {}
    for jar in sorted(glob.glob(os.path.join(ROOT, "libs", "*.jar"))):
        for tag in load(jar):
            libs.setdefault(tag, os.path.basename(jar))

    print("port ships %d tags, references %d; NeoForge defines %d, vanilla %d, libs %d, "
          "0.5.5 shipped %d" % (len(port), len(refs), len(neo), len(vanilla), len(libs), len(mod055)))

    total = 0
    if only in (None, "A"):
        total += check_availability(refs, port, neo, vanilla, libs, mod055, verbose)
    if only in (None, "B"):
        total += check_rename(refs, port, neo, vanilla, libs, mod055, verbose)
    if only in (None, "C"):
        total += check_membership(refs, verbose)
    print("\nTOTAL %d finding(s)" % total)
    return 0


if __name__ == "__main__":
    sys.exit(main())
