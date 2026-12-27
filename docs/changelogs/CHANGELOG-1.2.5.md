1.2.5 更新

修复
- 修复光束命中 Sable 物理结构内坐垫上的掠夺者（Pillager）后触发极远区块生成 / 服务器卡死：掠夺者受伤后立刻获得玩家目标，原版 `RangedCrossbowAttackGoal` 调用 `PathNavigation.moveTo → createPath` 在 Sable plot 局部坐标（~20,480,000）周围创建 `PathNavigationRegion` 寻路；`RandomStrollGoal` 也会在局部坐标采样候选方块，导致主世界在世界生成器里生成极远处区块（`lithostitched` 结构等）。新增 `SablePassengerPathGuardMixin`（Sable frame 内/乘坐 Sable 载具的乘客 `PathNavigation.createPath` 返回 null）与 `SablePassengerStrollGuardMixin`（跳过其 `RandomStrollGoal.canUse`）；非乘客、主世界生物不变。
- 修复光束从 Sable 物理结构外命中结构内坐在 Create 坐垫上的 Shulker（如 Ambush 末地船的坐垫炮手）时触发极远处区块生成/服务器卡死：光束没有直接实体（`directEntity=null`），`Shulker.hurt` 会在低血量时调用 `teleportSomewhere()`，而 Sable 中的 Shulker 位于 plot 局部坐标（~20,480,000），传送搜索 `isEmptyBlock/noCollision/findAttachableSurface` 用局部坐标加载并生成主世界区块、触发 `lithostitched` 结构生成。新增 `ShulkerSableTeleportGuardMixin`：位于 Sable frame 或乘坐在 Sable 载具上的 Shulker 不再执行 `teleportSomewhere`（返回 false），主世界中的 Shulker 行为不变；光束可正常伤害坐垫上的 Shulker，不再触发远区块加载。
- 修复光束武器命中 Sable 物理结构时触发 `Sable: Aborting entity get for abnormally large AABB` 的兼容问题：Sable 的 `BlockGetter#clip` 返回的是 sub-level 局部坐标（plot 约 2048 万格）的 `BlockHitResult`，`BeamMiningManager.getBeamHitResult` 把它直接与世界坐标的 beam 起点拼成 AABB 去做实体查询。现在先把 Sable 局部命中点投影回世界坐标再做 beam 实体射线检测；实体命中与爆头盒计算也按目标实体所在的 Sable frame 转换射线，返回的命中点统一为世界坐标，光束对 Sable 结构 / 实体与特效位置恢复正确，不再刷 20M 格 AABB 错误。
- 修复读取旧数据 / 结构模板中显式 `minecraft:air`（或 count=0）物品槽时，`scguns-nbt` 每个空槽都报 `Could not decode an item stack: Item must not be minecraft:air` 的问题：此前误以为 `ItemStack.OPTIONAL_CODEC` 会接受显式 air，实际上它只把空的 map 当作 optional；现在 `NbtHelper.itemFromTag` 在解码前先识别显式 air / 零数量槽，静默按空槽处理，真实解析错误仍会记录。
- 修复炮塔在客户端也模拟开火导致的问题：炮塔瞄准显示仍由客户端计算，但开火、消耗弹药与生成子弹现在只在服务端执行；同时补齐客户端 FTB Teams 队伍读取、Goety/宠物 owner UUID 解析和炮塔 owner 同步。此前服务端已正确把 FTB 队友的随从判为友方而不开火，但客户端仍朝它瞄准并消耗自己那份弹药，出现无开火音效、无伤害、幽灵弹药/幽灵子弹。
- 光束武器爆头与命中反馈：玩家光束现在与弹丸使用同一套头部判定，命中头部时正确触发爆头伤害倍率（headShotDamageMultiplier，默认 1.25）并显示对应爆头音效/hitmarker；命中反馈不再只在暴击时发送，普通命中也会收到反馈包；暴击只判定一次，暴击/爆头伤害与客户端反馈保持一致。非玩家光束爆头受 mobGunHeadshots 与 enableHeadShots 控制。
- 非玩家枪声音效：怪物、守卫、女仆与持枪随从的枪声改走与玩家枪声相同的 GunShotSound 距离衰减曲线（默认 gunShotMaxDistance 100 格），远处枪声不再和近处一样响；mobGunfireVolume 现在表示响度倍率（默认 8 = 1.0x），声音分类保留为 HOSTILE，消音器等配件仍可缩短可听范围。
- Osborne 弹（big_bore / ultra_knight_hawk / whizzbanger）不再交给非玩家枪手（怪物、女仆、警卫、掠夺者等）使用，玩家仍可正常使用，避免随从/警卫用高伤 Osborne 弹一梭子清场。
- 非玩家光束伤害倍率统一：女仆光束使用独立的 maidGunDamageMultiplier（默认 0.75）；其它非玩家枪手（怪物/警卫/掠夺者等）按难度 × mobGunDamageMultiplier 计算，与同枪弹丸规则一致；修复警卫/掠夺者光束长期按玩家全额伤害、明显高于子弹的问题。
- 连锁闪电不再连锁或伤害到射手自己、同主人的宠物/Goety 随从、同队队友或同类怪物（沿用普通弹丸的友军规则；FTB Teams 同队目标同样不会中链）。
- Goety 人形随从持枪时不再叠加 SCguns 的通用持枪摆臂，持枪姿势交给 Goety 兼容模组处理，避免手臂重叠/错位。
- 移除 Viventrum 指南中错误的“获取与驯服”页与包裹提示，恢复“坐下 → 巡逻 → 跟随”的原有说明。
- 炮塔索敌：敌对目标模块不再把任何玩家拥有的 Goety 随从当作目标；通用/敌对目标模块也不再锁定炮台主人或同队盟友（原版记分板队伍与同队玩家）本人及其 Goety 随从与其他可归属宠物。ShockCoil 的默认/敌对模式同样排除玩家拥有的随从；已锁定的目标在变为友方后会失效。
- FTB Teams 同队兼容：同一 FTB Teams 队伍（party）的玩家视为队友，炮塔不再把同队玩家及其 Goety 随从当作目标。FTB 队伍数据独立于原版 scoreboard，本次单独接入；只认同一队伍，不包含同盟队伍。
- 枪械射弹与光束同步 FTB Teams 同队规则：同一 FTB 队伍的玩家之间，子弹/特殊弹会穿过队友及其 Goety 随从，不造成伤害、不消耗穿透；光束武器命中同队玩家或其随从时不造成伤害；连锁闪电不会跳到同队目标。
- 爆炸射弹同步 FTB Teams 同队规则：火箭、HE、燃烧弹、普通榴弹、等离子、Shatter 破片、炮塔弹及其破片等爆炸/溅射伤害不再伤到同队玩家及其 Goety 随从，也不对其产生爆炸击退；炮塔弹补上 owner 归属，炮塔主人站在弹道上也不会再被新发射的炮塔弹误伤。
- 说明：FTB Teams 为可选兼容，未安装时炮塔与枪械照常运行，仅启用原版队伍保护；毒气弹气云以及其它 mod 产生的爆炸不在本次过滤范围；TeamLog / EnemyLog 仍可使用。

- 修复“未安装 Sable 就崩溃”在电击线圈（ShockCoil）上复发：早期修复（8c481efa）已把 Sable API 调用收进 `SablePhysicsBridge`，由 `PhysicsStructureHelper` 的嵌套 `Sable` 持有类在 `ScorchedGuns.physicsStructuresLoaded` 守卫后访问，炮塔不再因缺少 Sable 崩溃。但后来 ShockCoil 的世界坐标修复（46d45bc1、1437e473）在 `ShockCoilBlockEntity` 中**直接调用** `top.ribs.scguns.compat.SablePhysicsBridge.toWorld(...)` 且没有守卫；未装 Sable 时，通电线圈第一次 serverTick 就会加载 SablePhysicsBridge，因缺少 `dev.ryanhcode.sable.*` 类型抛 `NoClassDefFoundError`。现在 4 处转换全部改回 `PhysicsStructureHelper.toWorld`。另外修复了 `tools/audit_optional_api_refs.py`：它检查 bridge 引用时错误地搜索 `"SablePhysicsBridge.java"` 而不是类名，导致从未发现任何调用者、一直报 0 problems；现在改用类名 stem、跳过注释/import、仅放行嵌套持有类的那一行字段，并加入“无守卫直连 bridge 必须被检测到”的 selftest。

- 修复电击子弹（`LightningProjectileEntity` / Shock Cell）命中 Sable 结构上的敌人时加载远处区块并冻结服务器的问题（与电击线圈、光束的 plot 坐标问题同类）。该类重写的 `findEntityOnPath`、`findEntitiesOnPath`、`findCustomEntitiesOnPath` 仍用旧的裸 `getBoundingBox()` 做实体查询，没有跟基类使用 Sable 安全的 `entitySearchBox()`（子弹进入结构 frame 后 bbox 是 plot 局部坐标 ~20,480,000）；`findNextTarget` 直接用 `currentTarget.getBoundingBox().inflate(10)` 查询，若目标是 sub-level 居民则在其 plot 局部坐标周围触发生成区块；电弧/粒子仍用局部坐标发送（客户端加载远处区块）；弹跳的方向/定位也混用了 frame。现在三处路径查询统一 `entitySearchBox()`；下一目标搜索框先用 `PhysicsStructureHelper.frameBoxToWorld` 投影到世界坐标；电弧与粒子位置（含苦力怕/非实体命中/过期和射手距离判断）转世界坐标；弹跳移动把下一目标转到子弹当前 frame，特效和命中点使用世界坐标中心。
