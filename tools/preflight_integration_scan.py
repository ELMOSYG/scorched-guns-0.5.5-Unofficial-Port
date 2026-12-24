"""Pre-flight scan of a mods folder before adding an integration mod.

Motivated by a real session: adding/removing the KubeJS family produced

    java.lang.IllegalArgumentException: Wrapper for class
      com.simibubi.create.content.processing.recipe.ProcessingOutput already exists!
        at kubejs_create KubeJSCreatePlugin.registerTypeWrappers(KubeJSCreatePlugin.java:61)

which is a *duplicate registration at mod-construction time*. It has three tells worth checking
before installing anything, all of which this script reports:

  1. two jars claiming the same mod id (a mod and its addon, or a bundled/inner jar, or a stale copy)
  2. two jars contributing KubeJS plugins / plugin service declarations
  3. two jars writing the same `data/<namespace>/...` path (a data-pack override that, between mods,
     is NOT load-order guaranteed)

Usage:
    python tools/preflight_integration_scan.py [path\\to\\mods] [--json out.json]

Exit code is 0 even when findings exist - this is a report, not a gate.
"""
from __future__ import annotations

import glob
import io
import json
import os
import re
import sys
import zipfile
from collections import defaultdict

sys.stdout.reconfigure(errors="replace")

DEFAULT_MODS = os.path.join(
    r"D:\MCJAVA\.minecraft\versions\1.21.1-NeoForge_21.1.250", "mods"
)

TOML_CANDIDATES = ("META-INF/neoforge.mods.toml", "META-INF/mods.toml")
MOD_ID_RE = re.compile(r'^\s*modId\s*=\s*"([^"]+)"', re.M)
MOD_NAME_RE = re.compile(r'^\s*(?:displayName|name)\s*=\s*"([^"]+)"', re.M)
VERSION_RE = re.compile(r'^\s*version\s*=\s*"([^"]+)"', re.M)

# Directories that hold old copies rather than live mods. Scanning these produces nothing but false
# "duplicate mod id" reports (the first version of this script did exactly that: it flagged 20+ mods
# because stale jars sat in backup folders).
SKIP_DIRS = {
    "备份文件", "其他移植", "backup", "backups", "disabled", "old", "unused", ".disabled",
    "scguns移植", "迁移mod",
}


def mods_in_toml(toml: str) -> list[str]:
    """modIds *provided* by this jar.

    Only the `[[mods]]` table counts. Every other table - `[[dependencies.<id>]]`,
    `[[mixins]]`, `[[accessTransformers]]` - also carries a `modId = "..."` line, and counting those
    turns a jar into a false duplicate of everything it depends on.
    """
    ids: list[str] = []
    for chunk in re.split(r"^\s*\[\[", toml, flags=re.M)[1:]:
        header, _, body = chunk.partition("]]")
        head = header.strip().lower()
        # `mods` and `mods.<something>` are the mod-providing tables; dependencies.* are not
        if head == "mods" or head.startswith("mods."):
            ids.extend(MOD_ID_RE.findall(body))
    return ids


def read_toml(zf: zipfile.ZipFile) -> str:
    for name in TOML_CANDIDATES:
        if name in zf.namelist():
            try:
                return zf.read(name).decode("utf-8", "replace")
            except Exception:
                return ""
    return ""


def jar_paths(mods_dir: str) -> list[str]:
    """Jars in the live mods folder, skipping backup/old-copy directories."""
    out: list[str] = []
    for path in sorted(glob.glob(os.path.join(mods_dir, "**", "*.jar"), recursive=True)):
        parts = set(os.path.relpath(path, mods_dir).split(os.sep)[:-1])
        if parts & SKIP_DIRS:
            continue
        out.append(path)
    return out


def scan(mods_dir: str) -> dict:
    jars = jar_paths(mods_dir)
    mod_ids: dict[str, list[str]] = defaultdict(list)
    kubejs_plugin_jars: list[tuple[str, list[str]]] = []
    service_jars: list[tuple[str, list[str]]] = []
    data_paths: dict[str, list[str]] = defaultdict(list)
    unreadable: list[str] = []

    for path in jars:
        rel = os.path.relpath(path, mods_dir)
        try:
            zf = zipfile.ZipFile(path)
        except Exception as exc:  # a corrupt or in-use jar is itself worth reporting
            unreadable.append("%s (%s)" % (rel, exc))
            continue

        toml = read_toml(zf)
        for mod_id in mods_in_toml(toml):
            mod_ids[mod_id].append(rel)

        names = zf.namelist()

        # KubeJS plugins: the discovery marker and the SPI file
        markers = [n for n in names if n.endswith("kubejs.plugins.txt")
                   or ("services" in n and "KubeJSPlugin" in n)]
        if markers:
            kubejs_plugin_jars.append((rel, markers))

        # any other SPI declarations
        svc = [n for n in names if n.startswith("META-INF/services/")]
        if svc:
            service_jars.append((rel, svc))

        # data paths, for spotting same-path overrides between mods
        for n in names:
            if n.startswith("data/") and n.endswith(".json"):
                data_paths[n].append(rel)

    dup_ids = {k: v for k, v in mod_ids.items() if len(set(v)) > 1}
    dup_paths = {k: v for k, v in data_paths.items() if len(set(v)) > 1}

    return {
        "mods_dir": mods_dir,
        "jar_count": len(jars),
        "unreadable": unreadable,
        "duplicate_mod_ids": dup_ids,
        "kubejs_plugin_jars": kubejs_plugin_jars,
        "service_jars": service_jars,
        "duplicate_data_paths": dup_paths,
    }


def report(r: dict) -> None:
    print("mods dir : %s" % r["mods_dir"])
    print("jars     : %d" % r["jar_count"])
    print()

    print("=" * 78)
    print("1. same mod id claimed by more than one jar")
    print("=" * 78)
    if r["duplicate_mod_ids"]:
        for mod_id, jars in sorted(r["duplicate_mod_ids"].items()):
            print("  !! %s" % mod_id)
            for j in jars:
                print("       %s" % j)
        print("  -> bundles / inner jars / stale copies. A duplicate registration at mod-construction")
        print("     time is exactly what makes X 'already exist' at startup.")
    else:
        print("  none")

    print()
    print("=" * 78)
    print("2. jars contributing KubeJS plugins (duplicates here are the classic double-register)")
    print("=" * 78)
    for rel, markers in r["kubejs_plugin_jars"]:
        print("  %s" % rel)
        for m in markers[:4]:
            print("       %s" % m)
    if not r["kubejs_plugin_jars"]:
        print("  none")

    print()
    print("=" * 78)
    print("3. jars with other META-INF/services declarations")
    print("=" * 78)
    for rel, svc in r["service_jars"][:20]:
        print("  %-58s %d service file(s)" % (rel[:56], len(svc)))
    if not r["service_jars"]:
        print("  none")

    print()
    print("=" * 78)
    print("4. same data path written by more than one jar (NOT load-order guaranteed between mods)")
    print("=" * 78)
    if r["duplicate_data_paths"]:
        for path, jars in sorted(r["duplicate_data_paths"].items()):
            print("  !! %s" % path)
            for j in jars:
                print("       %s" % j)
        print("  -> do not rely on one overriding the other. Use a world/global data pack instead, or")
        print("     remove the recipe by id from KubeJS (which runs after every pack has loaded).")
    else:
        print("  none")

    if r["unreadable"]:
        print()
        print("=" * 78)
        print("5. jars that could not be opened")
        print("=" * 78)
        for item in r["unreadable"]:
            print("  %s" % item)


def main() -> int:
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    mods_dir = args[0] if args else DEFAULT_MODS
    if not os.path.isdir(mods_dir):
        print("not a directory: %s" % mods_dir)
        return 2

    result = scan(mods_dir)
    report(result)

    if "--json" in sys.argv:
        out = sys.argv[sys.argv.index("--json") + 1]
        io.open(out, "w", encoding="utf-8").write(json.dumps(result, indent=1, ensure_ascii=False))
        print()
        print("json written to %s" % out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
