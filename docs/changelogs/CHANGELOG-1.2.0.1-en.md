1.2.0.1 changes

A configuration screen tidy-up; no content changes.

Changed

- The maid compat's "hide gun hit particles" option is now on the config screens, both the mod's own screen and the
  one Touhou Little Maid builds. Editing the TOML by hand is no longer needed, and the option has English and
  Chinese labels and tooltips.
- The maid compat's config screen was regrouped: reload, target handling and shield entries were folded into the
  Combat category and no longer get their own sections, and the hit particle option sits there too. Search radius,
  integrations and the native AI keep their own categories.

Notes

- Targets Minecraft 1.21.1, NeoForge 21.1.x and Java 21.
- Requires GeckoLib, Framework and Curios; the maid compat still needs Touhou Little Maid and Cloth Config.
- Config keys did not move in the files, so existing configs carry over unchanged.
