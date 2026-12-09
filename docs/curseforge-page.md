# Scorched Guns 0.5.5 — 1.21.1 / NeoForge port

Unofficial port of [Scorched Guns](https://www.curseforge.com/minecraft/mc-mods/scorched-guns) (1.20.1 / Forge) to 1.21.1 / NeoForge, made from the 0.5.5 release. Original mod by ribs — the original page is the place for the full feature list and gameplay notes.

## Features

- 141 guns: pistols, rifles, shotguns, launchers and energy weapons, with attachments that change how each one handles.
- Ammo types, grenades and turrets, plus the machines that keep them fed.
- Exo-suits, the last tier of gear.
- Raids and the COG faction, with gunner mobs that carry Scorched Guns weapons.
- Blueprint and gun bench progression, from scrap-built pistols to the late-game arsenal.
- No dependency on Create. If it is installed, the mod ships recipes that slot guns and ammo into Create's production lines (sequenced assembly, mixing, crushing, mechanical crafting, recycling); without it, everything still works through the mod's own bench and machines.

## Sable compat

Sable support is the feature most players ask for, and it is the biggest difference from the original. Sable adds physical structures - airships, vehicles, moving platforms - and the port makes gunplay work on them:

- Stand on or ride a structure and fire normally.
- Projectiles hit mobs that live inside a structure, including mobs sitting on its seats.
- Hit points, headshots and bullet impact effects are worked out in the structure's own frame, so they stay on the target while the structure moves and rotates.
- Firing from a structure does not push you backwards. Recoil on structures is visual only for now; it may get a physical version later.

Explosive rounds are the exception: they use their own explosion logic and Sable only handles vanilla explosions, so they don't break structure blocks.

The original mod hooked Valkyrien Skies for this; the port replaced that hook with Sable, so the structure support exists for Sable instead of VS.

## Addons

Most addons work, including ones built for other ports of the mod: they add guns, ammo, attachments or mobs, and those go through the same gun and blueprint systems, so they usually load and play without extra work.

If an addon does not behave, open an issue on GitHub: https://github.com/ELMOSYG/scorched-guns-0.5.5-Unofficial-Port/issues - include the addon name and version, this mod's version and the log line if there is one.

## Requires

Minecraft 1.21.1, NeoForge 21.1.150+, Framework 0.13.11+, GeckoLib 4.9.3+, Curios API 9.5.1+. Put all of them in `mods` next to this jar; the game will not start without the last three.

Optional, only used when installed: JEI, Create and addons, Immersive Engineering, Mekanism, Sable, Soul fire'd,Farmer's Delight, Better combat,punchy,polymorph,Touhou Little Maid.

## Known

Sights are translucent geometry and Minecraft's translucent pass does not write depth, so a sight can show the world through it - most likely a vanilla rendering issue. `sightsUseCutout = true` in `config/scguns-client.toml` is a workaround.

EMF / Fresh Animations compatibility is partial. When an extra arm or a wrong pose shows up, drop EMF or the resource pack.

## License

GPL-3.0, inherited from the original mod. Port by ELMO_SYG; not affiliated with the original author.
