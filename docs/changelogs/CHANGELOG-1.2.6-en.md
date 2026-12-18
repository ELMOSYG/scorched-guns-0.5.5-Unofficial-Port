1.2.6 changes

Viventrum companion fixes (all of these defects also exist in official 1.20.1 Scorched Guns 2 0.5.5; they are inherited from upstream and are fixed here in the 1.21.1 port)
- Fixed tamed Viventrum healing to full health on every world reload: `setHealth(40)` now runs only for the actual taming action (`applyTamingSideEffects = true`). Loading calls `setTame(true, false)` after the saved health is read, so the saved health now survives; values above 40 are clamped to 40 (and to 24 when untamed).
- Only the owner can interact with a tamed Viventrum: added `isOwnedBy(player)` checks on both server and client. Other players now get PASS, so they can no longer strip its gun/helmet/armor plates, heal it with a Repair Kit, or cycle its modes.
- Fixed target goals accumulating forever: goal rebuilds from `setTame` and from gun/non-gun main-hand swaps now clear both `goalSelector` and `targetSelector` before `registerGoals()`, instead of adding another copy of the four target goals on every load/tame/gun swap.
- Fixed Viventrum friendly fire: the ally/same-type filter in `ProjectileEntity.onHitEntity` was gated on `shooter instanceof Monster`, which excludes Viventrum (`TamableAnimal`). TamableAnimal shooters now get the protection, and two tamed pets with the same owner count as allies; direct hits no longer hurt the owner, same-team players, or other Viventrums.
- Active target selection changed from zombies-only to hostile mobs: `NearestAttackableTargetGoal<Mob>` with a `target instanceof Enemy` predicate now targets skeletons, creepers, spiders, pillagers, slimes, ghasts, etc. `TamableAnimal.canAttack` still excludes the owner. `OwnerHurtByTargetGoal`, `OwnerHurtTargetGoal` and `HurtByTargetGoal` remain, so it still retaliates against anyone who attacks the owner or itself.
- Patrol: `WaterAvoidingRandomStrollGoal` is no longer usable/continuable while `isPatrolling()`, so random strolling no longer overrides the patrol navigation from `handlePatrolling`.

Unchanged by design (confirmed not bugs)
- Sneak-right-click still puts any non-armor item not in `viventrum_banned_items` into its main hand (including diamonds/axes; original 0.5.5 behavior).
- A sitting Viventrum can still attack (sitting does not stop attacking/targeting; original 0.5.5 behavior).
- Diamond taming 1/3 chance and consumes on failure; guns still auto-refill without consuming ammo items; gun damage/accuracy/burst still scale with difficulty and `mobGunDamageMultiplier`; mode order is still sit -> follow -> patrol -> sit. All unchanged.

Verification
- Dedicated server (1.2.6) temporary test: `/summon scguns:viventrum 0 100 0 {Owner:[I;1,2,3,4],Health:5.0f}` then `data get entity ... Health` returned `5.0f` (1.2.5 and older reset it to `40.0f`).
- Built `scguns-1.2.6.jar` (19,640,025 B, SHA-256 prefix `3E0E3E7C9717CA9B`); client and E:\Server now have 1.2.6, 1.2.5 backups in E:\mod\backups\*1.2.5*.
