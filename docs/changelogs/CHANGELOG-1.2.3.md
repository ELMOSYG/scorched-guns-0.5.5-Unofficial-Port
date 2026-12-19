1.2.3 更新

新增
- 创造模式枪械页支持 Fancy Tab Sections（可选客户端前置，`fancytabsections` ≥ 6.2.1）：安装后，Scorched Guns 的 140 把枪按 12 个蓝图流派分为可折叠分类——古典、边疆、锈岭、联邦、巨鲸、扫荡、阿斯加里安、COG、猪灵、深暗、末地、赤焦；每把枪仍带满弹匣。未安装时保持原来的平铺列表。
- Viventrum 指南新增“获取与驯服”页，并给 Viventrum Package 加了说明：包裹放出的是已驯服随从；野生 Viventrum 不会自然生成，只来自刷怪蛋或指令，可用钻石驯服（每次 1/3 概率）。

修复
- 研磨机与动力研磨机现在可以处理多组/堆叠输入，不再因为多放原料而停工；加工时只消耗配方需要的数量，多余原料会保留。
- 修复 GeckoLib 4.9.6 下 Ridgetop 等 GeckoLib 护甲报 “without using GeoRenderProvider” 且无法正常显示模型的问题；Viventrum 与 Cog Minion 的 GeckoLib 头盔渲染同步兼容。
- 补齐缺失的模型、结构池与音效：`vicious_acid_block` 方块模型，`sulfur`、`phosphor_layer`、`bat_guano_layer` 物品模型，`scguns:special` 结构池，Sulfurhead 死亡音效；修正 `pyroclastic_flow`、`temporary_light` 的粒子贴图引用。
- 修复 `advanced_composter` 的无效 blockstate 变体、`lightning_in_a_bottle` 动画多余帧；移除未使用的重复模型 `callwell_warmonger.geo.json`（与战斗霰弹枪模型完全相同）；统一 Scorched Guns 中 4 个 GeckoLib 模型的 `format_version`，消除启动日志里的相关警告。

说明
- Fancy Tab Sections 是可选客户端依赖；服务器不需要。未安装时枪械页保持原样。
