# Scorched Guns 0.5.5 — 1.21.1 / NeoForge port

Unofficial port of [Scorched Guns](https://www.curseforge.com/minecraft/mc-mods/scorched-guns) (1.20.1 / Forge) to 1.21.1 / NeoForge, made from the 0.5.5 release. Original mod by ribs.

## Requires

Minecraft 1.21.1, NeoForge 21.1.150+, Framework 0.13.11+, GeckoLib 4.9.3+, Curios API 9.5.1+. Put all of them in `mods` next to this jar; the game will not start without the last three.

Optional, only used when installed: JEI, Create and addons, Immersive Engineering, Mekanism, Sable, Prometheus, Cobweb, Farmer's Delight, Touhou Little Maid.

## Not quite upstream

A few numbers and one mob were changed on purpose; the rest is 0.5.5 as released. Details are in the repository, not repeated here.

## Known

Sights are translucent geometry, and Minecraft's translucent pass does not write depth, so a sight can show the world through it - most likely a vanilla rendering issue. Set `sightsUseCutout = true` in `config/scguns-client.toml` as a workaround.

EMF / Fresh Animations compatibility is partial. When an extra arm or a wrong pose shows up, drop EMF or the resource pack.

## License

GPL-3.0, inherited from the original mod. Port by ELMO_SYG; not affiliated with the original author.

## 中文

Scorched Guns（原作者 ribs，1.20.1 / Forge）移植到 1.21.1 / NeoForge，内容取自 0.5.5 发布版。

**前置**：Minecraft 1.21.1、NeoForge 21.1.150+、Framework 0.13.11+、GeckoLib 4.9.3+、Curios API 9.5.1+，和本模组一起放进 `mods`，后三个缺一个就启动不了。

可选联动（装了才生效）：JEI、Create 及其附属、Immersive Engineering、Mekanism、Sable、Prometheus、Cobweb、Farmer's Delight、东方小女仆。

**与原版不同**：少数数值和一个生物的机制改过，其余沿用 0.5.5，细节写在仓库里，这里不展开。

**已知情况**：瞄具是半透明几何体，原版半透明阶段不写深度，所以会透出后面的世界——多半是原版渲染的问题。绕开的办法是在 `config/scguns-client.toml` 里把 `sightsUseCutout` 改成 `true`。EMF / Fresh Animations 的兼容只做了一部分，出现多余手臂时关掉 EMF 或资源包。

**授权**：GPL-3.0，沿用原模组。移植 ELMO_SYG，与原作者没有隶属关系。
