1.1.7.1 变更

本版只修一个显示问题。

修复

- 修复 krauser 与 soul_drummer 在第三人称下轻型枪托显示为紫黑块的问题。这两把枪的枪托不是枪械模型上的骨骼，而是
  由各自的覆盖模型（`KrauserModel`、`SoulDrummerModel`）绘制的一张独立模型，而那张模型引用的贴图
  `scguns:item/krauser_stocks` 从未随资源发布，于是采样失败、显示为紫黑缺图块。这一次把枪托模型按枪械自身贴图的
  UV 重做，并单独导出一张贴图 `scguns:item/krauser_stocks` 给它使用；顺带修正了 krauser 模型一个面的 UV 偏移。
  现在这两把枪在第一人称、物品栏与第三人称下的枪托表现一致。

说明

- 目标是 Minecraft 1.21.1、NeoForge 21.1.x、Java 21。
- 依赖 GeckoLib、Framework、Curios。
- 与 1.1.7 相比只有资源改动（模型与贴图），没有代码改动。
