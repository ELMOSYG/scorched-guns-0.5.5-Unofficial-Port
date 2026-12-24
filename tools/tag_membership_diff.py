"""Compare what every tag RESOLVED TO on 1.20.1/Forge with what it resolves to on 1.21.1/NeoForge.

This is the check that answers "did the rename change what the tag means". It builds the
two complete vocabularies a client would have seen:

    1.20.1 : Forge 1.20.1 universal  +  the 0.5.5 jar's own data/forge + data/scguns trees
    1.21.1 : NeoForge 21.1.249       +  vanilla 1.21.1 resources  +  this port's tree
             (+ the libs/ jars for cross-mod tags)

then walks both sides of every mod-shipped tag, follows the `#` links inside each universe
and reports tags whose resolved membership changed. A `forge:glass` -> `c:glass_blocks`
rename is fine if the two resolve to the same items; it is a bug if the new one resolves
to fewer, because the mod's recipes were written against the old contents.

usage: python tools/tag_membership_diff.py [--verbose]
"""
from __future__ import annotations

import collections
import glob
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from flatten_tags import load_jar, load_dir, resolve  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FORGE_1201 = os.path.join(ROOT, ".refs", "forge-1.20.1-47.4.10-universal.jar")
VANILLA_1201 = os.path.join(ROOT, ".refs", "vanilla-1.20.1-client-extra.jar")
NEOFORGE_211 = os.path.join(ROOT, ".refs", "neoforge-21.1.249-universal.jar")
VANILLA_1211 = os.path.join(ROOT, "build", "moddev", "artifacts",
                            "neoforge-21.1.249-client-extra-aka-minecraft-resources.jar")
MOD_055 = os.path.join(ROOT, "需要移植的mod", "ScorchedGuns-0.5.5-1.20.1.jar")
PORT = os.path.join(ROOT, "src", "main", "resources")

# The one family whose path changed as well as its namespace. Without this, `forge:glass`
# would be compared against a `c:glass` that NeoForge does not define.
STEM = {"c:glass": "c:glass_blocks", "c:gunpowder": "c:gunpowders",
        "c:stained_glass": "c:glass_blocks/cheap",
        "c:stained_glass_panes": "c:glass_panes"}


def modern_name(tag: str) -> str:
    if tag in STEM:
        return STEM[tag]
    return tag


def compare(port_tags: dict, legacy: dict, modern: dict, label: str) -> list:
    """[(tag, foreign_lost, own_lost, gained)] for tags whose resolved contents changed."""
    report = []
    for tag in sorted(port_tags):
        old = set(resolve(tag, legacy)[0])
        new = set(resolve(modern_name(tag), modern)[0])
        if not old and not new:
            continue
        foreign_lost = sorted(x for x in old - new if not x.startswith("scguns:"))
        own_lost = sorted(x for x in old - new if x.startswith("scguns:"))
        gained = sorted(x for x in new - old if not x.startswith("scguns:"))
        if foreign_lost or own_lost:
            report.append((tag, foreign_lost, own_lost, gained))
    return report


def selftest() -> int:
    """Prove the comparison notices a tag that stopped resolving to an item it used to.

    A check that only ever reports zero is indistinguishable from a broken check, so this
    builds a deliberately faulty pair of vocabularies and asserts the loss is reported:
    the "old" side resolves `demo:metal` to two items, the "new" side lost one of them.
    """
    legacy = {"demo:metal": ["minecraft:iron_ingot", "minecraft:gold_ingot"]}
    modern = {"demo:metal": ["minecraft:iron_ingot"]}
    report = compare(["demo:metal"], legacy, modern, "selftest")
    failures = []
    if not report:
        failures.append("a tag that lost an item was not reported at all")
    else:
        tag, foreign_lost, own_lost, _ = report[0]
        if foreign_lost != ["minecraft:gold_ingot"]:
            failures.append("wrong lost list: %r" % (foreign_lost,))
    # And the control: identical vocabularies must produce nothing, or every real run is noise.
    if compare(["demo:metal"], legacy, dict(legacy), "selftest"):
        failures.append("identical vocabularies were reported as changed")
    # The rename table must point at the modern spelling, or a rename reads as a loss.
    if modern_name("c:gunpowder") != "c:gunpowders":
        failures.append("the gunpowder rename is not applied")
    if modern_name("c:ingots") != "c:ingots":
        failures.append("an ordinary tag was rewritten by the rename table")
    for failure in failures:
        print("SELFTEST FAIL %s" % failure)
    if failures:
        print("selftest: %d failure(s)" % len(failures))
        return 1
    print("selftest: 3/3 ok (loss detected, no-change silent, rename applied)")
    return 0


def main() -> int:
    verbose = "--verbose" in sys.argv
    if "--selftest" in sys.argv:
        return selftest()
    for path in (FORGE_1201, VANILLA_1201, NEOFORGE_211, VANILLA_1211, MOD_055):
        if not os.path.exists(path):
            raise SystemExit("missing source: %s" % path)

    # Each side is loader + vanilla + the mod's own tree: exactly what the game merges.
    # Vanilla comes first so the loader's own file for the same id wins, as it does in game.
    legacy = dict(load_jar(VANILLA_1201))
    legacy.update(load_jar(FORGE_1201))
    legacy.update(load_jar(MOD_055))
    modern = dict(load_jar(NEOFORGE_211))
    modern.update(load_jar(VANILLA_1211))
    for jar in sorted(glob.glob(os.path.join(ROOT, "libs", "*.jar"))):
        for key, vals in load_jar(jar).items():
            modern.setdefault(key, list(vals))
    port = load_dir(PORT)
    for key, vals in port.items():
        modern[key] = modern.get(key, []) + list(vals)

    mod_tags = sorted(k for k in port)
    print("0.5.5 ships %d tags, the port ships %d; comparing what each resolves to"
          % (len(load_jar(MOD_055)), len(mod_tags)))
    print()

    report = compare(mod_tags, legacy, modern, "port")
    identical = len(mod_tags) - len(report)

    for tag, foreign_lost, own_lost, gained in report:
        print("  CHANGED %-38s" % tag)
        if foreign_lost:
            print("          no longer resolves to: %s" % ", ".join(foreign_lost[:8])
                  + (" ..." if len(foreign_lost) > 8 else ""))
        if own_lost:
            print("          the mod's own items dropped: %s" % ", ".join(own_lost))
        if gained:
            print("          newly resolves to: %s" % ", ".join(gained[:6])
                  + (" ..." if len(gained) > 6 else ""))
    print()
    print("identical: %d   changed: %d" % (identical, len(report)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
