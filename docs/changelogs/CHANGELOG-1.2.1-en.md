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
- The bayonet charge now hits inside a 75 degree cone in front of the player's view (configurable), and its damage
  interval default went from 25 to 15 ticks.
- The charge's damage interval is now tracked per hit creature: one target can be judged once per
  `damageIntervalTicks` (15 by default), while a target that just entered the cone can be hit right away.
- The charge's base damage now follows the vanilla spear instead of the gun's melee damage: 3.0 by default (roughly
  an iron spear: player base 1 plus the iron bonus 2); the `chargeBaseDamage` option covers diamond (about 4) and
  netherite (about 5).
- Charge damage now scales with the relative speed toward the target: charging into a mob that runs at the player hits
  harder than one fleeing the same way. The three existing bayonet speed factors still apply.
- Fixed loot from bayonet kills showing up half a second to a second late: the charge's per-tick pass now runs on the
  server thread instead of hurting entities from the background timer thread.
- Maid gunner mode gains a hurt bonus: after being attacked the maid temporarily gets 16 extra blocks of range for
  5 seconds (both values configurable).

Notes

- Targets Minecraft 1.21.1, NeoForge 21.1.x and Java 21.
- Requires GeckoLib, Framework and Curios.
