1.2.5 changes

Fixed
- Fancy Tab Sections blueprint grouping: moved `kiln_gun` from the Deep Dark section to the Frontier section. The Frontier blueprint page lists `kiln_gun` as a lore-only entry (`BlueprintScreen.LORE_ONLY_ITEMS`) even though it has no gun-bench recipe; it was wrongly grouped by its sculk-raid drop origin.
  - Frontier: 10 -> 11 guns (now includes kiln_gun).
  - Deep Dark: 5 -> 4 guns (whispers, echoes_2, sculk_resonator, forlorn_hope).
- Re-audited all 140 guns in the Scorched Guns creative tab against the gun-bench recipes' `blueprint` ingredients plus the lore-only blueprint page entries: 0 mismatches remain. The other five guns without a normal advancement mapping (scrapper -> Rust Ridge, iron_javelin -> Federal, raygun -> End, blasphemy / super_shotgun -> Piglin) already matched their blueprint pages and are unchanged.
