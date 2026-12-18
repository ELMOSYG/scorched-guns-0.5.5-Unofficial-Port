1.2.3 changes (current version; the version number is fixed and no longer bumped)

Version note
- The mod version is fixed at 1.2.3 (`mod_version=1.5.0+1.2.3`, jar `scguns-1.2.3.jar`). Do not bump it casually again unless the player explicitly asks.
- 1.2.4–1.2.8 were temporary build labels used by mistake and are retired; all of their content is included in this 1.2.3 build. Their temporary changelog files have been merged here and deleted.

Added
- Optional client-side integration with Fancy Tab Sections (`fancytabsections` >= 6.2.1): the Scorched Guns creative tab (140 guns) is grouped into 12 collapsible blueprint sections: Antique 12, Frontier 11, Rust Ridge 11, Federal 18, Whaler 7, Wrecker 12, Asgharian 21, COG 21, Piglin 7, Deep Dark 4, End 6, Scorched 10. Every gun still comes with a full magazine, exactly like the original flat tab.
  - Section titles reuse the existing blueprint item names and show the blueprint icons; FTS's index jump/collapse features work.
  - Section order follows the blueprint order in the original tab; gun order inside each section is preserved.
  - Grouping follows the blueprint pages: `kiln_gun` belongs to Frontier (a lore-only entry on the Frontier blueprint page, no gun-bench recipe), not Deep Dark. All 140 guns were re-audited against gun-bench recipe `blueprint` ingredients plus `BlueprintScreen.LORE_ONLY_ITEMS`: 0 mismatches.
- Viventrum guide page 6, "Obtaining & Taming": the Viventrum Package releases an already-tamed companion; wild Viventrums do not spawn naturally and only come from the spawn egg (creative) or commands, and are tamed with Diamonds (1 in 3 tries). Added the package tooltip "Releases an already-tamed Viventrum."

Fixed
- Both macerators (Macerator and Powered Macerator) now handle multiple input stacks without stalling. Previously every non-empty input slot had to match its own separate recipe ingredient, so several brass masks in different slots failed to match and the machine stopped. They now consume one item from the first matching slot per craft and leave the rest for later cycles, like the Stamping Press.
  - Recipe matching counts item quantities and tolerates leftover inputs; ingredients can be taken from a stack (e.g. two stacks of 2 Nitrate Powder and 2 Lead Shot satisfy the 4-ingredient Nitro Buckshot recipe).
  - A craft consumes only the required ingredient counts (one from each recipe ingredient); extra items in other slots are kept.
  - When several recipes match, the one with the most ingredients wins, so single-ingredient recipes (sulfur block -> sulfur dust) do not steal multi-ingredient recipes (gunpowder).
  - Verified: 4 brass masks -> consumes 1, leaves 3, yields 2 processed brass mixture; sulfur block + flint + charcoal + niter dust -> 6 gunpowder; 2 Nitrate Powder + 2 Lead Shot -> 3 Nitro Buckshot; 2 Nitro Powder + 2 Vehement Coal -> 11 Nitro Powder Dust with 1 of each left.
- Viventrum companion fixes (all these defects also exist in official 1.20.1 Scorched Guns 2 0.5.5; inherited from upstream):
  - No full heal on reload: `setHealth(40)` now runs only for the actual taming action (`applyTamingSideEffects=true`); loading preserves saved health (clamped to 40; 24 when untamed).
  - Owner-only interaction: added `isOwnedBy(player)` on server and client; other players get PASS and cannot strip its gun/helmet/armor plates, heal it, or cycle modes.
  - Target goals no longer accumulate: goal rebuilds from `setTame` and gun/non-gun main-hand swaps clear both `goalSelector` and `targetSelector`.
  - Friendly fire: the ally/same-type filter in `ProjectileEntity.onHitEntity` now also covers `TamableAnimal`, and tamed pets with the same owner count as allies; direct bullet hits no longer hurt the owner, same-team players or same-owner pets (explosive AoE goes through Explosion and is not separately filtered).
  - Active targeting changed from zombies-only to all hostile mobs (`Mob` + `Enemy` predicate); the owner is still excluded by `TamableAnimal.canAttack`; `OwnerHurt*`/`HurtByTargetGoal` remain.
  - `WaterAvoidingRandomStrollGoal` is disabled while patrolling, so random strolling no longer overrides patrol navigation.
  - Vanilla helmets no longer render twice: `ViventrumRenderer.renderVanillaHelmet` now draws only the outer `PLAYER_OUTER_ARMOR` model once (including `hat`), matching vanilla `HumanoidArmorLayer` for HEAD; GeoLib helmets and BlockItem heads are unchanged.
  - Verified: dedicated test server `/summon scguns:viventrum 0 100 0 {Owner:[I;1,2,3,4],Health:5.0f}` -> `data get entity ... Health` = `5.0f` (older builds reset it to `40.0f`).
- Guide page 3 mode order corrected to match the code: Sitting -> Following -> Patrolling.

Notes / unchanged by design (not bugs)
- Fancy Tab Sections is an optional client-side dependency; without it the original flat tab is unchanged; the server does not need FTS.
- ExoSuit blueprints unlock armor, not guns, so there is no ExoSuit gun section.
- Viventrum: any non-armor item can still be equipped; a sitting Viventrum can still attack; diamond taming is 1 in 3 and consumes on failure; guns still auto-refill without consuming ammo items; gun damage/accuracy/burst still scale with difficulty and `mobGunDamageMultiplier`; the package still releases an already-tamed companion; no natural spawn is added and the diamond taming branch is not removed. All kept as confirmed by the player.
