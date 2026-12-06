Changes in 1.1.7.1

This release fixes one display problem.

Fixed

- Fixed the light stock showing as a purple/black block on krauser and soul_drummer in third person. Their stocks are
  not bones of the gun model but a separate model drawn by each gun's override model (KrauserModel, SoulDrummerModel),
  and that model referenced a texture, scguns:item/krauser_stocks, which never shipped - so it resolved to the
  missing-texture checkerboard. The stock model has been rebuilt against the gun's own UV layout and a dedicated sheet,
  scguns:item/krauser_stocks, now ships with it; one face UV on the krauser model was also one pixel off and is
  corrected. The stock now looks the same in first person, in the inventory and in third person.

Notes

- Target: Minecraft 1.21.1, NeoForge 21.1.x, Java 21.
- Requires GeckoLib, Framework and Curios.
- Compared with 1.1.7 this is a resource-only change (models and a texture); no code changed.
