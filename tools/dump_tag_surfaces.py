"""Write the tag vocabulary of every tag-bearing source to build-logs/tags-*.txt.

Read-only reconnaissance for compare_tag_surface.py: it dumps what each loader, the
vanilla client resources, the mod's own tree and every optional mod jar actually
defines, so the comparison can be a pure set operation instead of guesswork.

usage: python tools/dump_tag_surfaces.py
"""
from __future__ import annotations

import glob
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from tag_surface import load, resolve_source  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "build-logs", "tags")
GRADLE = os.path.expanduser(r"~\.gradle\caches\modules-2\files-2.1")

SOURCES = {
    # The loader vocabulary on each side. Forge 1.20.1 is the "before"; NeoForge 21.1
    # is the "after". The mod's own `forge:` tree is what Forge merged with its own.
    # These are staged in .refs/ because the gradle cache path can be unreadable from a
    # child process; the cache is still the fallback so a fresh checkout keeps working.
    "forge1201": resolve_source(
        "forge-1.20.1-47.4.10-universal.jar",
        r"C:\Users\len\.gradle\caches\forge_gradle\maven_downloader\net\minecraftforge"
        r"\forge\1.20.1-47.4.10\forge-1.20.1-47.4.10-universal.jar"),
    "neoforge211": resolve_source(
        "neoforge-21.1.249-universal.jar",
        r"C:\Users\len\.gradle\caches\modules-2\files-2.1\net.neoforged\neoforge"
        r"\21.1.249\6bb029ee4e7c4893495d75909208bbc3f6d97b55\neoforge-21.1.249-universal.jar"),
    # Vanilla. The merged jar only carries NeoForge's own minecraft tags; the full
    # vanilla set lives in the client-extra jar.
    "vanilla1211": os.path.join(ROOT, "build", "moddev", "artifacts",
                                "neoforge-21.1.249-client-extra-aka-minecraft-resources.jar"),
    "mod055": os.path.join(ROOT, "需要移植的mod", "ScorchedGuns-0.5.5-1.20.1.jar"),
    "port1211": os.path.join(ROOT, "src", "main", "resources"),
}


def main() -> int:
    os.makedirs(OUT, exist_ok=True)
    summary = {}
    for label, spec in SOURCES.items():
        if not os.path.exists(spec):
            print("MISSING %s -> %s" % (label, spec))
            continue
        tags = load(spec)
        path = os.path.join(OUT, "%s.txt" % label)
        with open(path, "w", encoding="utf-8") as fh:
            for key in sorted(tags):
                fh.write("%s\n" % key)
        summary[label] = len(tags)
        print("%-12s %5d tag ids -> %s" % (label, len(tags), os.path.relpath(path, ROOT)))

    # Every optional mod jar in libs/ is part of the installed 1.21.1 vocabulary: a tag
    # the mod references is fine if one of them defines it.
    libs = sorted(glob.glob(os.path.join(ROOT, "libs", "*.jar")))
    per_jar = {}
    total = {}
    for jar in libs:
        tags = load(jar)
        if not tags:
            continue
        per_jar[os.path.basename(jar)] = len(tags)
        for key in tags:
            total[key] = os.path.basename(jar)
    path = os.path.join(OUT, "libs_mods.txt")
    with open(path, "w", encoding="utf-8") as fh:
        for key in sorted(total):
            fh.write("%s\n" % key)
    print("%-12s %5d tag ids from %d jars -> %s"
          % ("libs/", len(total), len(per_jar), os.path.relpath(path, ROOT)))
    for name, count in sorted(per_jar.items(), key=lambda kv: -kv[1]):
        print("    %5d  %s" % (count, name))

    with open(os.path.join(OUT, "_summary.json"), "w", encoding="utf-8") as fh:
        json.dump({"surfaces": summary, "libs": per_jar}, fh, indent=2)
    return 0


if __name__ == "__main__":
    sys.exit(main())
