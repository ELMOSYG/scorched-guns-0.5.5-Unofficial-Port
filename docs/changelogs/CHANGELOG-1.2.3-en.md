1.2.3 changes

Added
- Fancy Tab Sections support for the creative gun tab (optional client-side dependency, fancytabsections >= 6.2.1): with it installed, the 140 Scorched Guns are grouped into 12 collapsible blueprint sections — Antique, Frontier, Rust Ridge, Federal, Whaler, Wrecker, Asgharian, COG, Piglin, Deep Dark, End, Scorched; every gun still comes with a full magazine. Without it, the original flat list is unchanged.
- Maid Compat updated to 1.3.0: adds an independent gun damage multiplier (default 0.75); config tooltips now wrap across multiple lines.
- New client gun volume option gunSoundVolume (default 0.7, in scguns-client.toml).
- Shared burst system: maid and Guard Villagers gunner AI fire short bursts by weapon type and then pause, so automatic guns no longer fire continuously; maid burst toggle, burst size and pause are configurable in scg2_maid_compat-common.toml.
- Native gunner AI overhaul is now opt-in by entity type: the original GunAttackGoal (and the movement/animation contract used by Scorched Guns' own monsters, raids and SCExtra RRC) is kept as the default. The three-tier movement (zombies hold at close range, skeletons strafe, piglins back away), 2-3 shot bursts and 20-30 tick pauses apply only to mobs in the `scguns:new_gunner_ai` tag (default: zombie/husk/drowned/zombie_villager, skeleton/stray/wither_skeleton, piglin/piglin_brute/zombified_piglin). Gun-holding/reload crossbow poses, left-handed mirroring and reload facing remain. Add or remove entity types in that data-pack tag to choose which mobs use the new AI; SCguns' own gunners, SCExtra RRC and illagers keep their original AI.
- Gunner AI feedback fixes: MANUAL per-round reload guns now load only reloadAmount rounds per reloadTimer cycle and play the mag_in sound after intermediate rounds, while the final round keeps the original cock sound; MAG_FED and SINGLE_ITEM are unchanged. The old COWARD/blind panic-flee branch is removed; low-damage pellets hitting a shield now play the block sound and consume 1 durability.
- Restored mob headshots and critical hits, with separate mobGunHeadshots and mobGunCrits toggles; lacerated and sulfur poisoning damage now responds to Protection and resistance.

Fixed
- Macerator and Powered Macerator now accept multiple or stacked inputs without stalling; a craft consumes only the required ingredient amounts and leaves extra items in place.
- Fixed GeckoLib armors such as Ridgetop logging "without using GeoRenderProvider" and failing to render under GeckoLib 4.9.6; Viventrum and Cog Minion GeoLib helmet rendering was updated to match.
- Maid Compat now tidies gunner combat state when changing work modes; gunner and bow/crossbow tasks keep their own movement behavior.
- Mobs from structures or commands now take part in gunner assignment again; equipment replacement still applies only to vanilla weapons, leaving other mods' weapons untouched.
- Restored missing models, a structure pool and a sound: the vicious_acid_block block model, sulfur, phosphor_layer and bat_guano_layer item models, the scguns:special template pool and the Sulfurhead death sound; fixed the pyroclastic_flow and temporary_light particle texture references.
- Fixed invalid advanced_composter blockstate variants and extra lightning_in_a_bottle animation frames; removed the unused duplicate model callwell_warmonger.geo.json (identical to the combat shotgun model); normalized the format_version of 4 Scorched Guns GeckoLib models to clear the related startup warnings.

Notes
- Fancy Tab Sections is an optional client-side dependency; the server does not need it. Without it the gun tab stays as before.
