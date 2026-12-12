1.2.1 changes

Changed

- Guards now get their gun solely from the equipment loot table; the code paths that armed and re-armed them are gone.
- Collateral rounds work like the vanilla Piercing enchantment: up to 1 + level targets, each hit once, max level IV.
  The old behaviour stays behind a config option.
- Collateral hits are resolved nearest first, fixing the wrong hit order at high levels.
- Explosions only affect living entities: dropped items, experience orbs and the maid mod's power points survive.
- Explosive rounds detonate at the block contact point instead of in mid air.
- Mobs placed by structures or commands keep their own equipment.
- Gunners replace only an empty hand or a vanilla weapon by default; other mods' weapons are kept (three options).
- Blood particles are capped at 250 per tick on the client, reducing stutter during dense hits.
- Bayonet charge: 35 degree cone, 15 tick damage interval by default.
- Bayonet charge: damage interval is tracked per target.
- Bayonet charge: base damage is the full melee sum.
- Bayonet charge: damage scales with relative speed.
- Bayonet charge: fixed late loot from kills.
- Maid gunner mode gains a hurt bonus: after being attacked the maid temporarily gets 16 extra blocks of range for
  5 seconds (both values configurable).

Notes

- Targets Minecraft 1.21.1, NeoForge 21.1.x and Java 21.
- Requires GeckoLib, Framework and Curios.
