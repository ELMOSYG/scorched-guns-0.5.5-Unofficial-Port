Changes in 1.1.7

This release is about the raid system.

Added

- Guns can now carry their own jam chance in data (`general.jamChance`, a value from 0 to 1). Jamming used to come
  only from low durability and the Gun Rust enchantment; a cheap or worn gun can now say in its own JSON that it is
  jamming-prone.
- Attachments can add to that chance through `IGunModifier#jamChance()`, which is what makes "a cheap magazine jams
  more often" designs possible.
- Both new sources are added to the existing Gun Rust and durability rules and clamped to 0-1, and a gun that does
  not set them behaves exactly as before.

Fixed

- Henchmen no longer spawn on rooftops. The spawn search only looked at the heightmap surface, so a player's base roof
  counted as ground; spawns are now limited to five blocks above or below the boss, which keeps the fight on the boss's
  own floor.
- An unloaded chunk is no longer treated as a dead henchman. A failed entity lookup used to remove the henchman from
  the list, so the boss kept counting zero alive and kept summoning; raiders out of view are now kept for five minutes
  and, once the chunk loads, are still tracked, targeted and cleaned up at the end of the raid.
- Raids no longer stop summoning halfway. `max_total` defaulted to 15, and no raid file sets it, so after 15 spawns the
  boss never summoned again even as henchmen died. There is now no total budget by default; the concurrent cap alone
  bounds the raid, and a raid file can still set `max_total` if it wants one.
- Dead henchmen leave the list immediately: removed entities are pruned instead of holding a concurrency slot.
- A wave that could not place anybody retries after 40 ticks instead of waiting out the full interval.
- Fallback when the open-sky search fails: if the fight drifts under a canopy, into a cave mouth or next to a wall, the
  search now settles for a spot a mob fits into near the boss rather than placing nobody for that wave.
- Explosive rounds no longer detonate a block or two short of the target they hit (the hit box used for collision is
  inflated by the round's radius).

- Fixed stocks showing as the missing-texture checkerboard in third person (most visible on krauser and soul_drummer).
  The held-item third-person path draws attachments as item models, but wrapped them in GunModel, whose render types
  are pinned to the block atlas; stock textures live in the item atlas, so they could not be sampled. That path now
  uses each model's own render types instead, and stocks look the same in first person, the inventory and third
  person. The GeckoLib attachment layer also only takes over when both its model and its texture really ship.

Notes

- Target: Minecraft 1.21.1, NeoForge 21.1.x, Java 21.
- Requires GeckoLib, Framework and Curios.
