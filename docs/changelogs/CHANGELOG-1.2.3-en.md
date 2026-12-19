1.2.3 changes

Added
- Fancy Tab Sections support for the creative gun tab (optional client-side dependency, `fancytabsections` >= 6.2.1): with it installed, the 140 Scorched Guns are grouped into 12 collapsible blueprint sections — Antique, Frontier, Rust Ridge, Federal, Whaler, Wrecker, Asgharian, COG, Piglin, Deep Dark, End, Scorched; every gun still comes with a full magazine. Without it, the original flat list is unchanged.
- New Viventrum guide page "Obtaining & Taming", plus a tooltip line on the Viventrum Package: the package releases an already-tamed companion; wild Viventrums do not spawn naturally and only come from the spawn egg or commands, and can be tamed with Diamonds (1 in 3 tries).

Fixed
- Macerator and Powered Macerator now accept multiple or stacked inputs without stalling; a craft consumes only the required ingredient amounts and leaves extra items in place.
- Fixed GeckoLib armors such as Ridgetop logging "without using GeoRenderProvider" and failing to render under GeckoLib 4.9.6; Viventrum and Cog Minion GeoLib helmet rendering was updated to match.
- Restored missing models, a structure pool and a sound: the `vicious_acid_block` block model, `sulfur`, `phosphor_layer` and `bat_guano_layer` item models, the `scguns:special` template pool and the Sulfurhead death sound; fixed the `pyroclastic_flow` and `temporary_light` particle texture references.
- Fixed invalid `advanced_composter` blockstate variants and extra `lightning_in_a_bottle` animation frames; removed the unused duplicate model `callwell_warmonger.geo.json` (identical to the combat shotgun model); normalized the `format_version` of 4 Scorched Guns GeckoLib models to clear the related startup warnings.

Notes
- Fancy Tab Sections is an optional client-side dependency; the server does not need it. Without it the gun tab stays as before.
