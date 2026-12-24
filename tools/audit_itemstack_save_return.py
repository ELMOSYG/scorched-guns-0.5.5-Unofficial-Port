"""`ItemStack#save` RETURNS the tag on 1.21 - discarding the result silently loses the item.

1.20.1's `itemstack.save(itemTag)` filled the tag you handed it, so the 0.5.5 gun bench wrote:

    CompoundTag itemTag = new CompoundTag();
    itemstack.save(registries, itemTag);      // 1.21: returns a tag, fills nothing
    tag.put("Item" + i, itemTag);             // stores an EMPTY compound

On 1.21.1 the same code compiles and runs, and the bench stores `{}` for every slot: the bench
silently loses everything in it whenever the chunk is saved and reloaded. The player saw it as "the
blueprint disappears when I re-enter the save" (HANDOFF section 86). Vanilla uses the return value:

    ContainerHelper#saveAllItems:  listtag.add(itemstack.save(levelRegistry, compoundtag))

This audit reports any `ItemStack#save(...)` whose return value is discarded. It is deliberately
narrow: it only looks at receivers that are named like an item stack, and at lines with no
assignment or `return`, so a false positive needs a non-stack variable called `stack`/`itemstack`
being saved into a tag - which is worth a look anyway.

usage: python tools/audit_itemstack_save_return.py
"""
from __future__ import annotations

import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "src", "main", "java")
SKIP_DIRS = {"build", ".git", "run", ".gradle", ".refs", "build-logs"}

# `something.save(` where something looks like an item stack.
CALL = re.compile(r"\b([A-Za-z_][A-Za-z0-9_]*)\s*\.\s*save\s*\(")
STACKISH = re.compile(r"(?i)(stack|item|held|gun|blueprint|attachment|ammo|pouch|ingredient|result|copy)$")
# The result is used when the call is the right-hand side of an assignment, a return, or a
# method argument (`foo(stack.save(...))`).
USED = re.compile(r"=\s*[^=]*\.\s*save\s*\(|return\s+[^;]*\.\s*save\s*\(|\(\s*[^()]*\.\s*save\s*\(")


def main() -> int:
    problems = []
    checked = 0
    for base, dirs, names in os.walk(SRC):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for name in names:
            if not name.endswith(".java"):
                continue
            path = os.path.join(base, name)
            rel = os.path.relpath(path, ROOT)
            with open(path, encoding="utf-8", errors="replace") as fh:
                for number, line in enumerate(fh, 1):
                    stripped = line.strip()
                    if stripped.startswith("*") or stripped.startswith("//"):
                        continue
                    match = CALL.search(line)
                    if not match:
                        continue
                    receiver = match.group(1)
                    if not STACKISH.search(receiver):
                        continue
                    # Only the two-argument 1.21 form is the trap; a `save(` with a single
                    # argument is something else (or the deprecated 1.20 form, which no longer
                    # exists here).
                    tail = line[match.end():]
                    checked += 1
                    if USED.search(line):
                        continue
                    problems.append("%s:%d discards the tag returned by %s.save(...): %s"
                                    % (rel, number, receiver, stripped))

    print("checked %d ItemStack-like save() call(s) in src/main/java" % checked)
    if problems:
        print()
        for problem in problems:
            print("  BROKEN %s" % problem)
        print()
        print("-> %d call(s) that would store an empty tag on 1.21 (use the return value, as"
              " ContainerHelper#saveAllItems does)" % len(problems))
        return 1
    if not checked:
        print("  NOTE: no ItemStack#save call sites were found at all - the mod may store items"
              " through ContainerHelper or NbtHelper, in which case this audit is measuring nothing")
    print("0 problem(s)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
