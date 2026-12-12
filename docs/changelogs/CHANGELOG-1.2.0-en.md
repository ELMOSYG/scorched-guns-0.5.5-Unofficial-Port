1.2.0 changes

This release reworks the gun-holding behaviour of Guard Villagers, how beam weapons hurt mobs, and the looting
bonus of Gibbs and Beowulf rounds.

Changed

- Guards keep moving while they reload: they back away from a target that is too close and close the distance
  when it is out of range, instead of standing still until the magazine is full.
- Single-item guns use their real magazine size in a guard's hands, so a 15 or 150 round gun no longer fires one
  shot and starts reloading.
- Mobs firing laser weapons now have their damage scaled by difficulty and the mob gun damage config; maids keep
  the gun's listed damage.
- Guard weapon pool adjusted: the Fencer carabine and the repeating musket were added, Winnie Millend became
  Winnie, the longarm weight was lowered, and the Pax was removed.
- Helmets from this mod are shifted up for villager-shaped guard heads, which stops the helmet clipping.
- The Gibbs and Beowulf looting bonus now raises the actual looting level, so both normal and rare drops follow
  the loot table's formulas. This also removes the extra drops and item duplication the old stack-growing
  fallback could cause.
- The maid compat's "hide gun hit particles" option is now on the config screens, both the mod's own screen and the
  one Touhou Little Maid builds, with English and Chinese labels and tooltips.
- The maid compat's config screen was regrouped: reload, target handling and shield entries were folded into the
  Combat category and no longer get their own sections. Search radius, integrations and the native AI keep their
  own categories.
- Guards now get their gun solely from Guard Villagers' equipment loot table. The code paths that armed a guard on
  join and put the gun back after Guard Villagers overwrote it were removed, along with their two config options;
  two systems filling the same hand made a guard visibly swap weapons right after spawning.
- Blood particles are cheaper: the client spawns at most 24 droplets per tick across all hits (new option, 0
  removes the cap), and the per-hit default dropped from 12 to 6 with the per-hit ceiling from 50 to 32. A piercing
  round that hits several mobs in one tick no longer throws several full bursts at once.
- Collateral rounds now resolve their pierce targets nearest-first, which fixes a high-level case where the
  first four targets were hit and the fifth one landed on a mob much further down the line.
- Collateral (piercing) rounds now work like vanilla's Piercing enchantment, and the enchantment's maximum level
  went from I to IV: a round passes through at most 1 + level entities (two at I, five at IV), never hits the same entity twice, and is then spent. The old "pierce every entity for the whole
  flight" behaviour is kept behind a config option (off by default).
- Explosive rounds now only affect living entities: rockets, HE, fire, gas and bouncing grenade blasts no longer
  destroy dropped items, experience orbs or non-living modded entities such as the maid mod's power points - those
  are only pushed away. The custom explosion loops used to damage every entity in the box, and the shrapnel rays did
  not filter their targets either.
- Fixed explosive rounds detonating in mid air when they hit a block: rockets, HE, fire, gas, micro jets and
  grenades now go off at the contact point instead of short of the wall. The thrown explosives were moved to their
  contact point on hit as well. Only the entity hit path had been fixed before; the block hit path was missed.
- Mobs placed by a structure or a command are no longer turned into gunners, so the gear those structures were
  built with stays intact (natural spawns, spawners, raids and patrols are unaffected). A config option in the gunner
  mob section re-enables it.
- Gunners now only replace an empty hand or a vanilla weapon (sword, axe, bow, crossbow): vindicators, pillagers,
  piglins and zombified piglins still become gunners, while another mod's weapon is never taken away - a mage tower
  vindicator keeps its own blade. Three options are offered: allow replacing vanilla weapons, allow replacing
  anything, and allow replacing existing armour.

Notes

- Targets Minecraft 1.21.1, NeoForge 21.1.x and Java 21.
- The Spartan Shields compat performs no registry lookups when that mod is absent; material-based shield breaking
  only applies when it is installed.
- Requires GeckoLib, Framework and Curios.
