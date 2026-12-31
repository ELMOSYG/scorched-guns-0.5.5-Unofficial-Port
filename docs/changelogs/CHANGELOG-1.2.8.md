1.2.8 更新

修复
- 生物持枪渲染优化改为对所有非玩家生物生效（不再仅 Guard Villagers）：有静态覆盖模型的枪械改用静态第三人称模型，配置项改为 mobGunUseOverrideModels（默认开启；旧的 guardGunUseOverrideModels 移除）。
- 蝙蝠粪方块现在会随时间自然衰减：随机 tick 逐层减少，最后一层消失。新增配置 guanoDecayChance，默认 0.25，设为 0 可关闭。
- 修复创造模式弹药盒导致后台日志刷屏：不再把数量为 Integer.MAX_VALUE 的虚拟弹药编码进箱子 NBT，换弹时也跳过创造模式弹药盒。
- 减少日志刷屏：CAMERA BONE MISS 等瞄准相机提示每个枪种每会话只记录一次；SCGUNS-HIT 等命中诊断改由 hitDebugLog 控制（默认 false）。
