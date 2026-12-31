1.2.7 changes

Fixed
- Fixed the reload animation not playing when switching ammo types: the IsReloading flags were written into a stale NBT copy before the swap handler finished.
- Fixed shotguns and other guns firing the old projectile after an ammo type swap: pellet count, spread, gravity and crit now come from the current ammo type, and a reload tracker is rebuilt when the ammo type changes.
- Optimized Guard Villagers gun rendering: guards now use the static override models instead of the full animated GeckoLib renderer every frame. Set guardGunUseOverrideModels to false in the client config to restore the animated models (optimization is on by default).
