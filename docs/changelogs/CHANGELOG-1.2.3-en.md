1.2.3 changes

Added
- Optional client-side integration with Fancy Tab Sections (fancytabsections >= 6.2.1): the Scorched Guns creative tab (140 guns) is grouped into 12 collapsible blueprint sections: Antique 12, Frontier 10, Rust Ridge 11, Federal 18, Whaler 7, Wrecker 12, Asgharian 21, COG 21, Piglin 7, Deep Dark 5, End 6, Scorched 10. Every gun still comes with a full magazine, exactly like the original flat tab.
- The section headers use the existing blueprint item names as titles and the blueprint item as the section icon; the FTS index panel/jump list and collapse toggles work as built into the library.
- Section order follows the original tab order of the blueprint families, with the guns inside each section kept in their original order.

Notes
- Fancy Tab Sections is optional and declared as a client-side optional dependency. Without it the old flat tab is unchanged; servers do not need FTS (registration is guarded by `isLoaded("fancytabsections") && Dist.CLIENT`).
- FTS replaces the whole display-items generator of a tab when sections are registered for it, so all 140 gun stacks are re-registered by `FancyTabSectionsCompat`. In addition to the 134 guns whose gun-bench advancement files name a blueprint, six guns without such an advancement were mapped from their recipes/tags/raid data: scrapper -> Rust Ridge, iron_javelin -> Federal, raygun -> End, super_shotgun -> Piglin, blasphemy -> Piglin, kiln_gun -> Deep Dark (a sculk-raid drop with no blueprint recipe).
  - Correction (1.2.5): kiln_gun belongs to Frontier, not Deep Dark. The Frontier blueprint page lists it as a lore-only entry; see CHANGELOG-1.2.5. Frontier 11 / Deep Dark 4.
- The ExoSuit blueprint unlocks armor rather than guns, so there is no ExoSuit gun section.
