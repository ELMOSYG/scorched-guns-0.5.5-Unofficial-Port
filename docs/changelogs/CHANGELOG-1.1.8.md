1.1.8 变更

新增

- 斯巴达盾牌（非官方版）兼容：盾牌被枪械打断概率按材质区分，木、金这类低阶盾最容易被击落，黑曜石、精炼黑曜石这类几乎扛得住。开关在 `compat.spartan_shield_material_break_chance`，默认开启。

调整

- 默认不再放大命中箱。`gameplay.growBoundingBoxAmount` 默认值改为 0，需要宽松判定的整合包可以自己调回去。
- 警卫村民持枪后撤改成和持弩猪灵一样的走法：5 格内倒着退，身体始终朝目标，后退时照常开枪。
- 射弹的命中点统一取射线与碰撞箱的交点，血粒子等命中特效从交点生成。
- 位于 Sable 结构里的实体按它所在结构的坐标系判定命中，爆头改成按射线距离比较。

说明

- 目标 Minecraft 1.21.1、NeoForge 21.1.x、Java 21。
- 依赖 GeckoLib、Framework、Curios。
