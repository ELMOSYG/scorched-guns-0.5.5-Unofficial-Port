# Scorched Guns 0.5.5 — 1.21.1 / NeoForge port

Unofficial port of [Scorched Guns](https://www.curseforge.com/minecraft/mc-mods/scorched-guns) (1.20.1 / Forge) to 1.21.1 / NeoForge, made from the 0.5.5 release. Original mod by ribs — the original page is the place for the full feature list and gameplay notes.

## What it is

A pack featuring a variety of guns, mobs, dungeons and more - the 0.5.5 content of Scorched Guns, running on 1.21.1 / NeoForge.

## Features

- 141 guns: pistols, rifles, shotguns, launchers and energy weapons, with attachments that change how each one handles.
- Ammo types, grenades and turrets, plus the machines that keep them fed.
- Exo-suits, the last tier of gear.
- Raids and the COG faction, with gunner mobs that carry Scorched Guns weapons.
- Blueprint and gun bench progression, from scrap-built pistols to the late-game arsenal.
- No dependency on Create. If it is installed, the mod ships recipes that slot guns and ammo into Create's production lines (sequenced assembly, mixing, crushing, mechanical crafting, recycling); without it, everything still works through the mod's own bench and machines.

## Gun progression

The gun system runs through the whole vanilla game rather than sitting beside it. You start with scrap-built pistols on the first nights, move to standard rounds once iron is available, pick up better frames and calibers alongside diamonds, and end with the late-game arsenal (diamond steel, plasma, energy weapons) that keeps up with netherite-tier content. Blueprints gate each tier and come from the normal progression: loot, structures, raids and the COG faction. By the time you are fighting raids you are building the same guns the gunners use.

## Sable integration

Sable support is the feature most players ask for, and it is the biggest difference from the original. Sable adds physical structures - airships, vehicles, moving platforms - and the port makes gunplay work on them:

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

**内容简介**：一个包含多种枪械、怪物、地牢内容的整合向模组——Scorched Guns 0.5.5 的内容，跑在 1.21.1 / NeoForge 上。

**内容**

- 141 把枪：手枪、步枪、霰弹、发射器、能量武器，配件会改变手感。
- 弹药、手雷与炮塔，以及给它们供料的机器。
- 外骨骼，末期装备。
- 袭击内容与 COG 阵营，枪手怪物会带 Scorched Guns 的武器。
- 蓝图与枪械工作台进度，从废料手枪一路做到后期那一套。
- 不依赖 Create。装了的话，本模组带了把枪和弹药接进 Create 产线的配方（序列组装、搅拌、粉碎、机械合成、回收）；不装也照常靠自己的工作台和机器运转。

**枪械进度贯穿原版流程**：枪械系统不是另开一条线，而是跟着原版游戏从头走到尾。开局靠废料手枪撑过第一晚，有铁之后换标准弹，和钻石一起解锁更好的枪身与口径，末期是钻石钢、等离子、能量武器那一套，跟得上下界合金级内容。蓝图按阶段解锁，来源就是正常流程里的战利品、结构、袭击和 COG 阵营；打袭击的时候，你造的枪和枪手手里的是同一批。

**Sable 联动**（很多玩家就是冲这个来的，也是本移植和原版差别最大的部分）：Sable 提供飞艇、载具、移动平台这类物理结构，本移植让枪战在结构上成立。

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
