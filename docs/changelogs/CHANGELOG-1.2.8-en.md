1.2.8 changes

- Fixed vanilla (non-GeoLib) helmets rendering twice on Viventrum: `ViventrumRenderer.renderVanillaHelmet` drew both `PLAYER_OUTER_ARMOR.head` and `PLAYER_INNER_ARMOR.head` (both with the `_layer_1` texture), so the outer shell and inner shell were stacked on top of each other. It now renders the outer helmet model once via `helmetOuterModel.renderToBuffer(...)` (including the `hat` part), matching vanilla `HumanoidArmorLayer`, which uses the outer model for HEAD (only LEGS uses `PLAYER_INNER_ARMOR`).
- The GeoLib helmet path (`renderGeoHelmet`) and the `BlockItem` head path are unchanged; helmet texture/scale/offset parameters (`scale 1.05`, `translate(0, 0.1, 0)`) are unchanged.
- Origin: upstream 0.5.5's ViventrumRenderer drew only `PLAYER_INNER_ARMOR` once; the port added the outer shell to fix the "hollow helmet" look but kept the inner one. It now draws only the outer shell once.
