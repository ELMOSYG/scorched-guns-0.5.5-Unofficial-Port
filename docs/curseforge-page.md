# Scorched Guns 0.5.5 — 1.21.1 / NeoForge port

Unofficial port of [Scorched Guns](https://www.curseforge.com/minecraft/mc-mods/scorched-guns) (1.20.1 / Forge) to 1.21.1 / NeoForge, made from the 0.5.5 release. Original mod by ribs — the original page is the place for the full feature list and gameplay notes.

## What it is

A gun mod built the Create way: guns and ammunition are part of a production line instead of being handed to you. Blueprints lead to the gun bench, rounds are assembled on Create machinery, and the late game adds machines, exo-suits and raids.

## Features

- 141 guns: pistols, rifles, shotguns, launchers and energy weapons, with attachments that change how each one handles.
- Deep Create integration: rounds go through sequenced assembly, mixing, crushing and deploying recipes, guns have mechanical crafting recipes, and old gear can be recycled.
- Ammo types, grenades and turrets, plus the machines that keep them fed.
- Exo-suits, the last tier of gear.
- Raids and the COG faction, with gunner mobs that carry Scorched Guns weapons.
- Blueprint and gun bench progression, from scrap-built pistols to the late-game arsenal.

## Sable integration

This is where the port differs most from the original. Sable adds physical structures - airships, vehicles, moving platforms - and the port makes gunplay work on them:

- Stand on or ride a structure and fire normally.
- Projectiles hit mobs that live inside a structure, including mobs sitting on its seats.
- Hit points, headshots and bullet impact effects are worked out in the structure's own frame, so they stay on the target while the structure moves and rotates.
- Firing from a structure does not push you backwards. Recoil on structures is visual only for now; it may get a physical version later.

Explosive rounds are the exception: they use their own explosion logic and Sable only handles vanilla explosions, so they don't break structure blocks.

## Requires

Minecraft 1.21.1, NeoForge 21.1.150+, Framework 0.13.11+, GeckoLib 4.9.3+, Curios API 9.5.1+. Put all of them in `mods` next to this jar; the game will not start without the last three.

Optional, only used when installed: JEI, Create and addons, Immersive Engineering, Mekanism, Sable, Prometheus, Cobweb, Farmer's Delight, Touhou Little Maid.

## Not quite upstream

A few numbers and one mob were changed on purpose; the rest is 0.5.5 as released.

## Known

Sights are translucent geometry and Minecraft's translucent pass does not write depth, so a sight can show the world through it - most likely a vanilla rendering issue. `sightsUseCutout = true` in `config/scguns-client.toml` is a workaround.

EMF / Fresh Animations compatibility is partial. When an extra arm or a wrong pose shows up, drop EMF or the resource pack.

## License

GPL-3.0, inherited from the original mod. Port by ELMO_SYG; not affiliated with the original author.

## 中文

Scorched Guns（原作者 ribs，1.20.1 / Forge）移植到 1.21.1 / NeoForge，内容取自 0.5.5 发布版。完整功能与玩法说明以[原版页面](https://www.curseforge.com/minecraft/mc-mods/scorched-guns)为准。

**定位**：Create 风格、与 Create 深度集成的枪械模组。枪和弹药是生产线的一部分，不是发到你手上就完事：蓝图接枪械工作台，子弹用 Create 的机器组装，后期再上机器、外骨骼和袭击。

**内容**

- 141 把枪：手枪、步枪、霰弹、发射器、能量武器，配件会改变手感。
- 深度 Create 联动：弹药的序列组装、搅拌、粉碎、压印配方，枪本体的机械合成配方，旧装备还能回收。
- 弹药、手雷与炮塔，以及给它们供料的机器。
- 外骨骼，末期装备。
- 袭击内容与 COG 阵营，枪手怪物会带 Scorched Guns 的武器。
- 蓝图与枪械工作台进度，从废料手枪一路做到后期那一套。

**Sable 联动**（当前移植版最重要的部分）：Sable 提供飞艇、载具、移动平台这类物理结构，本移植让枪战在结构上成立。

- 站在结构上或骑着结构开枪，操作和地面一致。
- 射弹能命中结构内部的生物，包括坐在结构座椅上的生物。
- 命中点、爆头与命中特效都按结构自己的坐标系计算，结构移动、旋转时依然贴在目标身上。
- 从结构上开枪不会把人往后推。结构上的后坐力目前只有镜头反馈，以后可能补物理版本。

爆炸射弹是例外：它走自己的爆炸逻辑，而 Sable 只接管原版爆炸，所以炸不掉结构方块。

**前置**：Minecraft 1.21.1、NeoForge 21.1.150+、Framework 0.13.11+、GeckoLib 4.9.3+、Curios API 9.5.1+，和本模组一起放进 `mods`，后三个缺一个就启动不了。

可选联动（装了才生效）：JEI、Create 及其附属、Immersive Engineering、Mekanism、Sable、Prometheus、Cobweb、Farmer's Delight、东方小女仆。

**与原版不同**：少数数值和一个生物的机制改过，其余沿用 0.5.5。

**已知情况**：瞄具是半透明几何体，原版半透明阶段不写深度，所以会透出后面的世界——多半是原版渲染的问题，绕开的办法是在 `config/scguns-client.toml` 里把 `sightsUseCutout` 改成 `true`。EMF / Fresh Animations 的兼容只做了一部分，出现多余手臂时关掉 EMF 或资源包。

**授权**：GPL-3.0，沿用原模组。移植 ELMO_SYG，与原作者没有隶属关系。
