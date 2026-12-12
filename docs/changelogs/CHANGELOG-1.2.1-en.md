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
- Maid gunner mode gains a hurt bonus: after being attacked the maid temporarily gets 16 extra blocks of range for
  5 seconds (both values configurable).
- The bayonet charge works like the vanilla spear now, with the numbers of Minecraft 26.4's iron spear: press melee
  to start it and it runs through four timed stages. Damage is attack damage + floor(relative speed * 0.95), damage
  starts at 4.6 m/s relative speed, knockback at 5.1 m/s attacker speed, and a rider is knocked off at 11 m/s while
  still in the active stage. One charge can stab the same target once per 10 ticks. It also has the four-stage first-person animation (lowered, level, raised and
  shaking, dropping away) and start/fatigue/hit sounds. Pressing melee again ends it, and the old sprint charge comes
  back with a config switch.

Notes

- Targets Minecraft 1.21.1, NeoForge 21.1.x and Java 21.
- Requires GeckoLib, Framework and Curios.
