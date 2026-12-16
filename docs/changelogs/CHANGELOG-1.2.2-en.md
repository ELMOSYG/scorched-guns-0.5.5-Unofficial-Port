1.2.2 changes

Changed

- Shield blocking reworked: a blocked projectile now deals 0 main damage. The 3-damage threshold checks the projectile's OWN damage (before crit, target armor or Projectile Protection): ordinary tiny pellets below 3 (every shotgun pellet, for example) no longer deal the 0.5 minimum damage, wear the shield, or roll to disable it; a projectile whose own damage is 3 or more keeps the 0.5 minimum damage, the fixed 12 shield durability loss and the shield-disable roll even if armor / Projectile Protection reduces the hit below 3. The shot that disables a shield is still blocked, and only later shots meet the lowered guard.
- Special-round shield penetration is kept and no longer gated behind the 3-damage threshold: BearPackShell 40%, Beowulf 30%, Krahg 40%, MicroJet 20%, OsborneSlug 75%, Plasma 25%, Ramrod 35%, SculkCell 70%. Low-damage special rounds such as echoes_2 also keep their percentage; ordinary shotgun pellets still do not penetrate.
- Modded shields are recognised through `ItemAbilities.SHIELD_BLOCK`. Spartan Shields and Immersive Engineering shields now disable one-handed gunfire while raised (client and server) and take part in blocking, durability and shield-breaking normally; previously only the vanilla `Items.SHIELD` was recognised. The custom crosshair, shield poses and first-person offhand shield rendering follow the same check.
- Gunfire armor durability loss is throttled to at most one wear event per armor slot per 10 ticks (vanilla's hurt-immunity window), covering projectiles, shrapnel and AI beams; health damage is unchanged. A shotgun no longer shreds every armor piece's durability in one shot.
- Projectiles fired by non-player shooters no longer crit or headshot; player shots are unchanged.
- Removed the double difficulty scaling on hard: the AI gun damage factor goes from HARD 0.65 to 0.5, so with vanilla's player-side HARD x1.5 multiplier hard is 1.5x normal (was 1.95x). EASY and PEACEFUL are unchanged.
- Zombie gunners: the gun chance for zombie, zombie_villager, husk and drowned is halved (NORMAL 0.3 -> 0.15, HARD 0.45 -> 0.225, EASY 0.225 -> 0.1125); zombie reinforcements spawn unarmed. Other gunner mobs are unchanged.
- MicroJet's mini-explosion knockback is now 35% of the old value, weaker than a normal rocket at every distance, so it no longer launches mobs into the air. Explosion damage and radius are unchanged.
- Collateral (Perforator) enchantment: max level 4 -> 3; total hits 3 / 4 / 5 (2 / 3 / 4 extra targets); legacy level-IV items are clamped to level III; every pierced target takes 10% of the original damage off the next hit (linear 100% / 90% / 80% / 70% / 60%).
- Banzai bayonet charge speed formula: the player's speed term is now capped at the movement-speed attribute (including sprinting and Speed/Slowness effects), so the +0.2 blocks/tick sprint-jump impulse no longer adds damage. Normal sprint numbers are unchanged; Speed II sprinting is higher, and jumping no longer beats running under Speed II.
- F1 (hide GUI) now also hides this mod's gun HUD (ammo, charge bar, melee cooldown, hot barrel, hit marker, ExoSuit status), the custom crosshair / hit marker and the blindness overlay.

Notes

- Targets Minecraft 1.21.1, NeoForge 21.1.x and Java 21.
- Requires GeckoLib, Framework and Curios.
- Legacy infinite piercing (`legacyCollateralPiercing=true`) and the special pierce budgets of OsborneSlug, BlazeRod and BearPackShell do not use the 10% falloff.
- Beams still ignore shields; FireRound's 40% shield-knockoff effect is unchanged.
