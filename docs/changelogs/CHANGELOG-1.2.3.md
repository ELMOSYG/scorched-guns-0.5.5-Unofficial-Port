1.2.3 更新

新增
- 创造模式枪械页支持 Fancy Tab Sections（可选客户端前置，fancytabsections ≥ 6.2.1）：安装后，Scorched Guns 的 140 把枪按 12 个蓝图流派分为可折叠分类——古典、边疆、锈岭、联邦、巨鲸、扫荡、阿斯加里安、COG、猪灵、深暗、末地、赤焦；每把枪仍带满弹匣。未安装时保持原来的平铺列表。
- 女仆兼容更新至 1.3.0：新增独立的枪械伤害倍率（默认 0.75）；配置界面说明支持多行显示。
- 新增客户端枪械音量配置 gunSoundVolume（默认 0.7，位于 scguns-client.toml）。
- 通用点射机制：女仆与警卫村民的枪手 AI 会按枪械类型短点射后停顿，自动武器不再持续连射；女仆的点射开关、每轮发数与停顿可在 scg2_maid_compat-common.toml 中配置。
- 原生枪手 AI 重做改为按实体类型白名单启用：**原版 GunAttackGoal（含 SCguns 本体怪物、Raid、SCExtra RRC 的动画/走位接口）默认保留**；三档走位（僵尸近距离站定、骷髅侧移、猪灵近身后撤）、2–3 发点射与 20–30 tick 轮间停顿只用于 `#scguns:new_gunner_ai` 标签中的生物（默认：僵尸/尸壳/溺尸/僵尸村民、骷髅/流浪者/凋灵骷髅、猪灵/猪灵蛮兵/僵尸猪灵）。持枪/装填弩姿态与左右手镜像、换弹朝向等动画层改进保留。可用数据包标签增删启用新 AI 的生物；SCguns 原版枪手、SCExtra RRC、灾厄村民等仍走原来的 AI。
- 枪手 AI 反馈修正：MANUAL 逐发装填枪械现在每轮只装入 reloadAmount 发并重新等待 reloadTimer，中间未满轮次播放一次 mag_in 音效，最终上膛保留原 cock 音效；MAG_FED 和 SINGLE_ITEM 不变。删除旧 COWARD/失明逃跑分支；低伤害弹丸命中盾牌也会播放格挡音效并消耗 1 耐久。
- 恢复生物爆头与暴击，可分别通过 mobGunHeadshots、mobGunCrits 关闭；撕裂与硫中毒伤害现在受保护附魔和抗性影响。

修复
- 研磨机与动力研磨机现在可以处理多组/堆叠输入，不再因为多放原料而停工；加工时只消耗配方需要的数量，多余原料会保留。
- 修复 GeckoLib 4.9.6 下 Ridgetop 等 GeckoLib 护甲报 “without using GeoRenderProvider” 且无法正常显示模型的问题；Viventrum 与 Cog Minion 的 GeckoLib 头盔渲染同步兼容。
- 女仆切换工作模式时会整理枪手战斗状态；枪手与弓弩任务各自保持原有走位逻辑。
- 结构或命令生成的生物重新参与枪手判定；换装仍只替换原版武器，其他模组武器保持原样。
- 补齐缺失的模型、结构池与音效：vicious_acid_block 方块模型，sulfur、phosphor_layer、bat_guano_layer 物品模型，scguns:special 结构池，Sulfurhead 死亡音效；修正 pyroclastic_flow、temporary_light 的粒子贴图引用。
- 修复 advanced_composter 的无效 blockstate 变体、lightning_in_a_bottle 动画多余帧；移除未使用的重复模型 callwell_warmonger.geo.json（与战斗霰弹枪模型完全相同）；统一 Scorched Guns 中 4 个 GeckoLib 模型的 format_version，消除启动日志里的相关警告。

说明
- Fancy Tab Sections 是可选客户端依赖；服务器不需要。未安装时枪械页保持原样。
