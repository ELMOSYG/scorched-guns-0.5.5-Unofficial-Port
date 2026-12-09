1.1.8 changes

Added

- Spartan Shields Unofficial support: a gun now has a different chance to knock a shield away depending on its material. Wood and gold go down easily, obsidian and refined obsidian practically ignore gunfire. Toggle: `compat.spartan_shield_material_break_chance`, on by default.

Changed

- Target hitboxes are no longer inflated by default. `gameplay.growBoundingBoxAmount` now defaults to 0; packs that want looser hit detection can raise it again.
- Guard Villagers with guns retreat the way a crossbow piglin does: inside five blocks they walk backwards, keep facing the target, and keep shooting.
- Projectile hit points come from the ray/collision-box intersection, and blood particles spawn there.
- Projectiles now hit mobs riding a seat on a Sable physical structure.
- Firing from a physical structure no longer produces recoil. This is a temporary measure; it will be revisited.

Notes

- Targets Minecraft 1.21.1, NeoForge 21.1.x, Java 21.
- Requires GeckoLib, Framework and Curios.
