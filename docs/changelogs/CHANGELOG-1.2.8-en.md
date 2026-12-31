1.2.8 changes

Fixed
- Generalized the mob gun render optimization to every non-player mob holding a gun (not just Guard Villagers): guns with a static override model use the static third-person model. The client option is now mobGunUseOverrideModels (default on; the old guardGunUseOverrideModels key is removed).
- Bat guano blocks now decay naturally: random ticks remove one layer at a time until the last layer disappears. New option guanoDecayChance defaults to 0.25; set it to 0 to disable decay.
- Fixed creative ammo box log spam: virtual stacks with Integer.MAX_VALUE counts are no longer encoded into the box NBT during reloads, and reload pools skip the creative ammo box.
- Reduced log spam: the aiming camera CAMERA BONE MISS/HIT message is logged once per gun id per session, and SCGUNS-HIT / SCGUNS-BLOOD-SRC hit diagnostics are gated by hitDebugLog (default false).
