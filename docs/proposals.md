# 待做提案（未实现）

## 1. 警卫换弹时也能后撤（已实现 2026-12-10）

“已实现”的说明：`tick()` 换弹分支里补了 `position(...)`；举盾分支在“换弹 + 贴脸”时改成保持举盾倒走；
`reload()` 不再每 tick `navigation.stop()`，否则位置逻辑会被反复清路径。下面保留原始分析与注意点。


**现状**：`compat/guardvillagers/GuardGunAttackGoal#tick` 里换弹分支是**提前 return** 的：

```java
if (this.isMagazineEmpty(heldItem, gun)) {
   this.reload(gun);
   this.updateAimPose(false);
   return;                    // position() 根本没被调用
}
this.updateAimPose(canSee && distanceSqr <= this.fireRangeSqr);
this.position(target, distanceSqr, canSee);
```

所以换弹期间（装填计时 4~600 tick）警卫既不后退也不靠近，站在近战距离里换完才重新走位。

**改法**：在换弹分支里、`return` 之前补一次 `this.position(target, distanceSqr, canSee)`。`position()` 已经是
“贴脸就倒走、射程内站定、太远就接近”的统一入口，换弹时调用它不会开火（开火在 `tryToFire`，本分支没走那儿），
`updateAimPose(false)` 的蹲姿也可以换成“换弹时蹲”的语义保持。

**注意**：

- `position()` 开头的“举盾时让位”分支（`guard.isUsingItem()`）会直接 return，Guard Villagers 的举盾目标仍优先；
- 后撤是 `MoveControl.strafe` + 对齐身体朝向，换弹时视觉上是“倒着走换弹”，需要实测是否穿模；
- 如果以后把 `tryToFire` 的门控改成“换弹中不开火”而不是 `return`，位置调用放到 `tryToFire` 之前即可。

## 2. 试炼大厅战利品里加入 Scorched Guns 的物品

**现状**：`scguns` 的战利品只加在自己的表和部分原版箱子里。1.21.1 的试炼大厅表一共有 13 张：

```
minecraft:chests/trial_chambers/corridor
minecraft:chests/trial_chambers/entrance
minecraft:chests/trial_chambers/intersection
minecraft:chests/trial_chambers/intersection_barrel
minecraft:chests/trial_chambers/reward
minecraft:chests/trial_chambers/reward_common
minecraft:chests/trial_chambers/reward_ominous
minecraft:chests/trial_chambers/reward_ominous_common
minecraft:chests/trial_chambers/reward_ominous_rare
minecraft:chests/trial_chambers/reward_ominous_unique
minecraft:chests/trial_chambers/reward_rare
minecraft:chests/trial_chambers/reward_unique
minecraft:chests/trial_chambers/supply
```

**推荐做法**：用 NeoForge 的 **Global Loot Modifier**（数据驱动，不写代码）：

```json
{
  "type": "neoforge:add_table",
  "conditions": [
    { "condition": "neoforge:loot_table_id", "loot_table_id": "minecraft:chests/trial_chambers/reward_rare" }
  ],
  "table": "scguns:inject/trial_chambers_rare"
}
```

- `scguns:inject/trial_chambers_*` 是自己写的物品表，控制“哪些枪、几把、权重”；
- 需要覆盖多张表就写多个 modifier，或者在注入表里用 `minecraft:loot_table` 嵌套；
- 和别的整合包共存时不会覆盖原版表（GLM 是合并，不是替换）。

**分级建议**（对齐试炼大厅本身的分档）：

| 目标表 | 放什么 |
|---|---|
| `supply` / `corridor` / `entrance` | 弹药、弹壳、火药、低级枪（`musket`、`longarm`） |
| `reward_common` / `intersection` | 中级枪（`saketini`、`winnie`、`fencer_carabine`、`repeating_musket`） |
| `reward_rare` | 高级枪与配件 |
| `reward_unique` / `reward_ominous_unique` | 稀有枪、蓝图、外骨骼部件 |

**注意**：`reward_ominous*` 只在“不祥试炼”里出现，权重给太低会看不到；枪械权重建议参考现有
`chests/cog_chamber_*` 表（权重 1~8）。

**替代方案**：`LootTableLoadEvent` 里给这些表加 pool。能写得比 GLM 更灵活，但需要代码，而且和别的整合包对
这些表的修改会打架；在没有明确需求前不推荐。

## 3. 刺刀冲锋改成“高版本长矛”式机制（2026-12-12 记录）

**现状**：`bayonet_charge` 是一套“冲刺中持续伤害”的机制——玩家按住近战（默认带刺刀）并处于冲刺时进入冲锋；
冲锋期间每 `damage_interval_ticks` 对 `hitRadius` 内的目标做一次范围伤害，撞墙会反弹并中断，`single_target_stab`
开关可切成“只戳最近的一个目标”。参数全在 `Config.BayonetCharge` 里（约 20 个选项），实现主要在
`client/handler/MeleeAttackHandler`。

**参考对象：高版本长矛（Mounts of Mayhem 之后新增的长矛）**：
- 左键突刺：短冷却、触及约 4.5 格，可越过草丛/蛛网。
- 右键蓄力：按住蓄力，蓄力几秒后手臂发酸、矛身抖动、命中变差；松开后做一次冲刺刺击。
- 伤害：基础倍率随材质提高（约 0.7x 到 1.2x），并随**玩家与目标的速度**继续放大，骑马/鞘翅时能到极高伤害。
- 附魔 Lunge I~III：突刺时向目标贴近，额外消耗饥饿与耐久。

**改造方向（2026-12-12 定稿方向：战地风云式按住近战）**：
1. **触发**：**按住近战键**（不需要先冲刺），角色自动向前加速冲锋；松开近战键即结束冲锋（平滑减速）。
2. **移动**：冲锋中自动前进，只能小角度修正方向（不能急转、不能后退），速度和冲锋距离可配置。
3. **命中**：撞到的第一个目标受到一次高额伤害（战地式的“一击”手感），命中后冲锋结束；是否秒杀做成配置。
4. **打断**：撞墙/被方块挡住立即结束（可选短硬直）；受到伤害是否打断、是否消耗饥饿、冲锋冷却都做成配置。
5. **旧机制**：旧的“冲刺范围伤害”保留为开关（默认关），避免整合包直接失去旧手感。
6. **配置**：冲锋速度、最大距离/时长、转向限制、命中伤害/是否秒杀、冷却、饥饿代价、打断规则、是否要求持刺刀，
   全部进 `bayonet_charge` 段。

**伤害公式（暂定）**：基础值 = 刺刀等级/材质倍率 × 速度系数；战地式默认“命中一次即结束”，
不再按 tick 做范围伤害。速度系数保留长矛式加成，但上限压低，避免骑马/鞘翼一冲清场。

**待定**：
- 冲锋中能否被举盾/装填/开火打断，还是完全锁操作（战地式基本锁操作）。
- 命中是“只打第一个”还是“穿透一排但每个只结算一次”。
- 是否需要给女仆/警卫也加同类机制（目前只有玩家）。
- 动画：起跑、持续冲锋、命中三套姿势，先确认能否复用现有刺刀动画。
- 音效：起跑怒吼/持续脚步/命中音效，是否随材质变化。

**当前实现建议顺序**：先做“按住近战 → 自动冲刺 → 命中一次 → 撞墙结束”的最小闭环，配置齐全后再调手感与动画。


**参考实现（2026-12-12 核对，IronsLib / Iron's Artifice）**：

- 已读 `irons_lib-1.21.1-2.4.0.jar` 与 `irons_artifice-1.21.1-1.2.0.jar`，刺刀/长矛机制就是**把高版本的
  kinetic weapon（长矛冲锋）向下移植**，而不是自己写的一套：
  - `io.redspace.ironslib.kinetic_weapon.KineticWeapon`：挂在物品上的数据组件，字段有
    `contactCooldownTicks`、`delayTicks`、`dismountConditions`、`knockbackConditions`、`damageConditions`、
    `forwardMovement`、`damageMultiplier`、`sound`、`hitSound`、`animation`，并有 `get/set/has(ItemStack)`。
  - `io.redspace.ironslib.kinetic_weapon.KineticWeaponHandler`：监听
    `LivingEntityUseItemEvent.Tick/Stop/Finish`，`tickCharge` / `endCharge`；用 `entitiesAlongReach` 找路径上目标、
    `RECENT_STABBED` 做接触冷却、`stabAttack` 结算伤害与额外击退；速度取自 `getMotion`。
  - `AttackRange`（min/max reach、hitboxMargin、mobFactor）、`UseEffects`（canSprint、speedMultiplier）。
  - 客户端 `client/SpearAnimations`、`client/KineticHitFeedback`；网络 `ClientboundKineticHitPacket`。
  - Iron's Artifice 侧：`BayonetAttachmentModifier` 通过 `createVanillaSpear(...)` 给带刺刀的枪打上
    `KineticWeapon` 组件，`BayonetAnimations` 提供第一人称动画；也就是说刺刀 = 原版长矛数据 + 枪械外观。
- 结论：如果接受“**按住右键（使用键）**”的长矛式操作，最省事的路径是**软兼容**：检测到 IronsLib 时，给带刺刀的枪
  套用同款 `KineticWeapon` 组件（不复制其代码，只调用其公开 API 或反射），动画直接用 `SpearAnimations`。
- 但本方案定的是“**按住近战键**”的战地式操作，这与长矛的“使用键”不同：原版近战没有持续按住状态，因此仍需要
  自己的客户端按键轮询 + 自定义包（类似现有 `BANZAI` 同步键），不能直接套用 IronsLib 的 use-tick 事件。

**两条可选实现路线**：

| 路线 | 操作 | 成本 | 依赖 |
|---|---|---|---|
| A. 长矛式软兼容 | 按住使用键（右键） | 低；复用 IronsLib 数据/动画/结算 | 需要安装 IronsLib，未安装时回退 |
| B. 战地式按住近战 | 按住近战键 | 中；需客户端输入通道 + 自己实现冲刺/命中/打断 | 无硬依赖，最贴合本方案 |

**状态**：仅记录，未实现；方向已定，排在 1.2.x 稳定之后。

## 4. 贯穿弹附魔：初始额外穿透 2 个、最高 3 级（2026-12-16，已实现）

**背景**：1.2.1 已把贯穿弹改成原版穿透式：`1 + 附魔等级` 个目标、最高 IV 级（I 级总 2 个、IV 级总 5 个）。
作者认为：

1. 初始穿透偏弱——I 级只多穿 1 个敌人；
2. 最高 IV 级与其他伤害类附魔（多数 3 级）不一致。

**最终方案（已实现）**：

- 初始额外穿透 **2 个敌人**（不含最初命中的那一个）；
- 附魔最高等级改为 **3 级**，与其他伤害类附魔一致；
- 等级间递增暂按“每级 +1 个额外目标”理解：I 级额外 2 个、II 级额外 3 个、III 级额外 4 个
  （总命中 = 1 + 额外；若本意不是每级 +1，实施前需再确认）。

**改动**：

- `data/scguns/enchantment/collateral.json`：`max_level` 4 → **3**（附魔台 / JEI / EMI 等级上限自动跟随数据）；
- `ProjectileEntity.tick` 的贯穿预算：`level + 1` → **`level + 2`**（总命中 = 额外 + 1）；
  即 I 级总 3 个（额外 2）、II 级总 4 个（额外 3）、III 级总 5 个（额外 4）；
- `Config` 的 `legacyCollateralPiercing` 说明同步改为 `2 + level`；旧版无限穿透开关本身不变。
- `BearPackShell` / `OsborneSlug` / `BlazeRod` 自己的特殊穿透预算未动（`3 + level` / `2` 等）。
- 旧世界里已有的 IV 级贯穿弹物品：读取等级时 `Math.min(3, level)` 封顶（`ProjectileEntity`、`BearPackShell`、
  `OsborneSlug`），按 III 级结算，不会因新公式反而变成 6 个目标。
- **穿透伤害衰减（2026-12-16 追加，线性）**：`ProjectileEntity.getDamage()` 按已穿透数量 `piercedEntityIds.size()`
  乘 `max(0, 1 − 0.1 × n)`：第一个目标 100%、第二个 90%、第三个 80%、第四个 70%、第五个 60%
  （I 级 100/90/80，II 级 +70，III 级 +60）；每颗弹丸独立计算，只作用于原版式预算路径；
  `legacyCollateralPiercing=true` 的旧无限穿透，以及 `OsborneSlug` / `BlazeRod` / `BearPackShell` 自带的
  特殊穿透预算不走这条衰减。

**状态**：⇒ 2026-12-16 已实现（含每次穿透 −10% 线性衰减；`1.2.2` 正式版）。

## 5. 持枪敌人与整体难度（2026-12-16，仅记录）

**背景**：Scorched Guns 玩的人少，一个主要原因是**难度偏高**。2026-12-16 逐条核实了“持枪敌人”的三类问题。
以下数值/机制在 0.5.5 原作里就存在（我们曾额外加过“结构/命令生成不判枪手”，2026-12-21 已撤销，见 HANDOFF §101），
**不是移植回归**。本节只记录，未改代码或数据。

### 5.1 僵尸类持枪 + 增援滚雪球（设定问题 + 机制问题）

**现状（代码核实）**：

- `GunnerMobSpawner.onSpecialSpawn` 监听 `FinalizeSpawnEvent`：只跳过 `MobSpawnType.STRUCTURE` / `COMMAND`
  （且仅在 `armStructureSpawns=false` 时），**没有排除 `MobSpawnType.REINFORCEMENT`**。
  > 2026-12-21：`armStructureSpawns` 和 STRUCTURE/COMMAND 豁免已删除，结构也会正常参与枪手判定。
- `#scguns:gunner` 标签包含：`zombie`、`zombie_villager`、`husk`、`drowned`、`skeleton`、`stray`、
  `wither_skeleton`、`vindicator`、`pillager`、`piglin`、`piglin_brute`、`zombified_piglin`、
  `scguns:hornlin`、`scguns:zombified_hornlin`。
- 僵尸类（zombie/husk/drowned/zombie_villager）**不在** `gunner_mobs.json` 里 → 走 `ProgressionGunner`：
  `gunnerSpawnChance=0.3`（NORMAL），`scaleToDifficulty=true` 时 HARD ×1.5 → **0.45**；`replaceVanillaWeapons=true`
  时也可以顶掉原版武器。
- 原版僵尸/尸壳/溺尸受击会 `summonReinforcements`，增援实体以 `MobSpawnType.REINFORCEMENT` 生成，
  又走一遍 `FinalizeSpawnEvent` → 再次掷 30%/45% 枪手 → 新枪手还能继续召增援 → **越打越多**。

**设定结论变化（作者，2026-12-16 晚）**：原先考虑“僵尸类持枪不合理 → 从 `#scguns:gunner` 移除 4 个僵尸类”，
后来改为：**持枪僵尸保留**，但

1. 4 个原版僵尸类（`zombie`、`zombie_villager`、`husk`、`drowned`）的枪手刷新概率**减半**；
2. **增援机制生成的生物不能带枪**：`MobSpawnType.REINFORCEMENT` 的实体不再参与枪手判定。

**已实现（2026-12-16，`1.2.2` 正式版）**：

- 原来的“移除 4 个僵尸标签”提案**作废**；`data/scguns/tags/entity_type/gunner.json` 不改，四个僵尸仍在名单里；
- `GunnerMobSpawner.onSpecialSpawn` 开头：`if (event.getSpawnType() == MobSpawnType.REINFORCEMENT) return;`
  → 僵尸受击召唤的增援仍是普通僵尸，不再掷枪手、不再带枪（普通增援僵尸仍会生成）；
- 在 `ProgressionGunner` 掷骰处：对 `{minecraft:zombie, zombie_villager, husk, drowned}` 把
  `GunMobValues.getGunnerSpawnChance(difficulty)` 再 `× 0.5`：
  NORMAL `0.3 → 0.15`、HARD `0.45 → 0.225`、EASY `0.225 → 0.1125`；
- 其他 progression 类型（骷髅/流浪者等）和主题枪手不变：`zombified_piglin`（25%，固定武器）与
  `zombified_hornlin`（100%）保持原样；精英率不变（仍是 0.2，本就不随难度缩放）；
- 验证点：自然生成的 zombie/husk/drowned 仍可能带枪但概率减半；`REINFORCEMENT` 生成的僵尸一定不带枪；
  骷髅等其它类型不受影响。

### 5.2 敌人“锁头” + 爆头 1.25× + 暴击

**现状（代码核实）**：

- `GunAttackGoal.updateSmoothRotation` 的瞄准点 = `target.position + eyeHeight × 0.8`
  （玩家 1.8 眼高 → 脚上 **1.44**，落在头/上胸之间）；瞄准误差 base 5°，难度系数
  PEACEFUL 3.0 / EASY 2.0 / NORMAL 1.5 / HARD 1.0 → 误差 **HARD 5°、NORMAL 7.5°、EASY 10°**（再除 accuracyModifier），
  再加枪械散布；HARD 对移动目标还会加 30% 提前量。
- 玩家爆头区（`BoundingBoxManager` 静态注册）约 y = **1.5 ~ 1.97**，0.5×0.47 宽；潜行/游泳另有偏移。
- `ProjectileEntity.onHitEntity`：`if (headshot) damage *= headShotDamageMultiplier`（默认 **1.25**），
  **不判断射手是不是玩家**。
- `getCriticalDamage()` 对所有弹丸（含 AI）无条件调用；暴击率 = `GunModifierHelper.getCriticalChance(weapon)`。
  141 把枪全部 `criticalChance > 0`（常见 0.05~0.1），默认 `critDamageMultiplier = 1.5`，另有 2.0× 与 25× 的枪；
  AI 的枪是新建 stack，没有配件/附魔，但枪本身的 base 暴击率仍在。
- 暴击 × 爆头叠乘：1.5 × 1.25 = **1.875×**（2.0× 暴击枪则 2.5×）。

**可选修正方向**：

- `getCriticalDamage` / 爆头只在 shooter 是玩家时生效，或加配置 `mobBulletsCanCrit`、`mobBulletsCanHeadshot`；
- 或把 AI 瞄准点降到躯干（如 `eyeHeight × 0.55`，而不是 0.8）；
- 或只让 `headShotDamageMultiplier` 在“玩家打怪”时生效（怪打玩家按 1.0）；
- 注意 `enableHeadShots=false` 会把玩家打怪的爆头一起关掉。

**已实现（2026-12-16，`1.2.2` 正式版）**：按作者要求，**非玩家射手的弹丸不再暴击、也不再爆头**
（与 Minecraft 的整体环境一致）。改动只在 `ProjectileEntity`：

- `getCriticalDamage(...)` 开头：`if (!(this.shooter instanceof Player)) return damage;`
  （所有弹丸子类都调用它，AI 弹丸不再掷枪械暴击率）；
- `getHitResult(...)` 的爆头判定增加 `this.shooter instanceof Player` 条件
  （所有命中路径的 `EntityResult.headshot` 都出自这里，子类的 `if (headshot)` 乘区也随之不再触发）。

玩家射手的暴击/爆头行为不变；炮塔/掠夺者等非玩家射手自然也不再有暴击与爆头。
5.3 的困难双重缩放在同日另行修复（见 5.3）；5.1 的僵尸枪手标签仍未改（待决定）。
构建：`gradle build`（发布时 `port_version=1.2.2`；实现阶段曾用 `1.2.2-dev`）；已装入当前客户端 `mods/`
（替换 `scguns-1.2.1-coldfix.jar`，旧 jar 备份在 `E:\mod\backups\scguns-1.2.1-coldfix-before-nonplayer-critfix.jar`）
与 `E:\Server\mods`；服务端临时启动冒烟测试 `Done (10.952s)`。已随 `1.2.2` 正式版发布。

> **2026-12-20 更新**：玩家要求恢复非玩家爆头/暴击，同时保留可关闭配置。`ProjectileEntity` 的硬编码玩家限定已改为
> `mobGunCrits` / `mobGunHeadshots` 两个默认 `true` 的 `[gameplay]` 配置项（详见 `HANDOFF.md` §89）。

### 5.3 困难难度：实际约 1.95× 普通，不是 1.5×

**现状（代码核实）**：

- `AIGunEvent.getDifficultyDamageMultiplier`：PEACEFUL 0.05 / EASY 0.35 / NORMAL 0.5 / HARD 0.65
  → HARD/NORMAL = **1.3×**。
- `data/scguns/damage_type/bullet.json` 的 `"scaling": "when_caused_by_living_non_player"`（0.5.5 相同）。
  NeoForge 默认 `IScalingFunction` 在 `Player.hurt` 里还会按难度缩放：EASY `min(amount/2+1, amount)`、
  NORMAL ×1、HARD **×1.5**、PEACEFUL 0。mob 打出的 bullet 的 causingEntity 是 mob → 困难再 ×1.5。
- 合计：NORMAL `0.5 × 1.0 = 0.5`；HARD `0.65 × 1.5 = 0.975` → **1.95× 普通**（尚未算暴击/爆头，
  也未算 HARD 更准、连发更快、刷枪手更多）。
- HARD 额外：瞄准误差 5° vs 7.5°；`GunAttackGoal` 的 burst delay ×0.6；移动目标提前量；
  `ProgressionGunner` 刷新率 ×1.5（0.3 → 0.45）。
  补充：`GunMobValues.getEliteChance` 没被调用，精英率实际不随难度缩放（仍 0.2）；
  `enemyBulletDamage`（4.5）是无人读取的死配置。

**实测验证（2026-12-16）**：HARD 下尸壳用 `scguns:drill` 命中玩家约 **16 点**。`drill.json` 的
`projectile.damage = 13.5`，按公式：`13.5 × 0.65（AI HARD）× 1.5（原版 HARD 玩家受击）= 13.16`（躯干），
再 ×1.25 爆头 = **16.45**，与实测吻合。对照：NORMAL 躯干 `6.75` / 爆头 `8.44`；HARD 爆头约为 NORMAL 躯干的
2.44 倍、约为枪面值 13.5 的 1.22 倍。若再暴击（drill 5%，默认 ×1.5）：HARD 躯干 19.74、暴击爆头 24.68。
这正是 5.3 双重缩放的实测证据。

**已实现（2026-12-16，`1.2.2` 正式版）**：按作者决定采用方案 B —— 保留原版玩家侧难度缩放
（HARD ×1.5），把 `AIGunEvent.getDifficultyDamageMultiplier` 的 **HARD 0.65 → 0.5**。
现在 NORMAL = `0.5 × 1.0 = 0.5×`，HARD = `0.5 × 1.5 = 0.75×`，**正好是 NORMAL 的 1.5 倍**；
不再是 `0.65 × 1.5 = 0.975×`（1.95× NORMAL）。EASY / PEACEFUL 的 AI 系数（0.35 / 0.05）和原版
玩家侧 EASY 公式未动；HARD 的瞄准误差、burst delay、预判与刷枪手率也未动（它们不是伤害缩放）。
结合 5.2，HARD 的 `scguns:drill` 躯干现在为 `13.5 × 0.75 = 10.125`（NORMAL 6.75，HARD = 1.5× NORMAL），
不再出现 16 点的爆头值。已装入当前客户端与 `E:\Server\mods`（jar 名 `scguns-1.2.2.jar`）；
已随 `1.2.2` 正式版发布。

**可选修正方向**：

- A. `bullet.json` 的 scaling 改 `never`，只保留 AI 系数；此时 HARD 0.65 只有 1.3×，要再调 hard ≈ 0.75 才是 1.5× normal；
- B. 保留原版缩放，把 AI 的 HARD 系数 0.65 改成 **0.5**（0.5 × 1.5 = 0.75 = 1.5× normal）；
- C. 配置面先缓解：`mobGunDamageMultiplier = 0.5`、`headShotDamageMultiplier = 1.0`（会同时影响普通难度）；
  `scaleToDifficulty=false` 可去掉刷枪手率的 1.5×，但去不掉伤害 ×1.5。

**建议优先级**：先做 5.1 的标签（改动最小、同时解决设定与增援滚雪球）；5.2 / 5.3 涉及玩家→怪的爆头/暴击与
全体玩家伤害，需要单独确认后再动。

## 5.4 射弹极快消耗护甲耐久（2026-12-16，已实现）

**机制（代码核实）**：

- 每个霰弹弹丸、每 tick 的 beam 都是独立 `hurt()`：`ProjectileEntity.onHit` 命中后把目标
  `invulnerableTime` 清回 0（约 line 1000）；`AIGunEvent.performBeamAttack` 每 tick 同样清
  `invulnerableTime`（line 92/95 附近），好让多弹丸/持续光束的伤害全部生效。
- 原版 `LivingEntity.doHurtEquipment` 每次 hurt 按 `max(1, damage / 4)` 扣**每件**护甲耐久；
  而弹丸的 `damage` 是“枪面值 / 弹丸数”（`ProjectileEntity.getaFloat()` line 407）：
  例如 Boomstick `22.0 / 26 ≈ 0.85` → 仍然按**最少 1 点**扣。
- 结果：Boomstick 一枪 26 弹丸 = 每件护甲 **26 点**耐久（不是 26 点总量）；beam 约 **20 点/秒**。
  Armor Damage Limit 的 5%/次上限没有用——每次扣的已经是原版最低的 1 点。0.5.5 同样如此（继承机制）。

**修复（已实现，`1.2.2` 正式版）**：

- 新增 `event/GunArmorDurabilityHandler`，监听 NeoForge `ArmorHurtEvent`；
- 对 Scorched Guns 来源的伤害（`damage_type` 为 `scguns:bullet` / `scguns:melee`、`directEntity` 是
  `ProjectileEntity`、或持 `GunItem` 的 shooter 打出的 AI beam `mob_attack`）：**同一受害者的每个护甲槽位
  每 10 ticks 最多扣一次护甲耐久**，窗口内该槽位的事件条目从 `getArmorMap()` 移除；窗口外重新允许。
  10 ticks 即原版 hurt-immunity 窗口，只是这里只用于护甲耐久；
- **2026-12-16 修复“只有靴子掉耐久”**：`Armor Damage Limit` 的 mixin 会按 `FEET → LEGS → CHEST → HEAD`
  逐槽调用 `doHurtEquipment`，每个槽位各发一个 `ArmorHurtEvent`；最初按受害者单一时间戳 + `setCanceled(true)`
  导致只有第一个槽（靴子）通过、其余三件被当成“同 tick 的后续命中”取消。现在计时改为
  `WeakHashMap<LivingEntity, EnumMap<EquipmentSlot, Long>>`，**每个护甲槽独立计时**，一次伤害的四件护甲都正常扣耐久；
  同一 10-tick 窗口内后续弹丸的四件护甲才被全部跳过；
- **生命伤害不变**（仍能吃满所有弹丸）；首击的护甲扣点仍按原版 / Armor Damage Limit 的公式；
- 对所有 `LivingEntity` 生效（玩家与穿甲怪物一致）：霰弹多弹丸 → 每 10 ticks 至多约 1 点/件（首颗），
  beam → 由约 20 点/秒降至约 2 点/秒；高单发仍正常按 `damage / 4` 扣。

## 5.5 射弹击穿盾牌、霰弹无法被盾完全挡下（2026-12-16，已实现）

**现状（代码核实）**：

- `handleShieldHit` 在“成功格挡”后仍执行 `living.hurt(generic(), 0.5F)` → 每颗弹丸仍漏 0.5 点生命伤害；
  霰弹 26 颗 = 13 点；`0.5` 上游 0.5.5 就有（`docs/scguns-mechanics.md` 原写作“0.5 反伤”）。
- 8 种特殊弹在 `blocked` 分支仍按比例结算 `penetratingDamage`：
  BearPackShell 40%、Beowulf 30%、Krahg 40%、MicroJet 20%、OsborneSlug 75%、Plasma 25%、Ramrod 35%、SculkCell 70%；
- 破盾按**每颗弹丸**独立掷：默认 `shieldDisableChance = 0.3`（特殊弹 0.4~0.9）；26 颗霰弹几乎必然在头两颗内破盾，
  且破盾那一发返回 `false`、直接吃满伤害；盾耐久还是每颗弹丸固定扣 12。
- **作者口径（2026-12-16，最终）**：按枪械本身的弹丸伤害来算；霰弹这种小型弹丸穿透盾牌不合理；
  **特殊弹的穿透伤害保留**；**3 点以下的射弹没有 0.5 最小伤害**。

**已实现（`1.2.2` 正式版，最终版）**：

- 按弹丸**自身单颗伤害**（`ProjectileEntity.getDamage()`，未计暴击/目标护甲/弹射物保护）判定，不使用传入的已减伤 `damage`：
  - 自身伤害 `< 3.0F`（原版盾牌阈值）→ 普通小弹丸：**0 伤害、无 0.5 最小伤害、不扣盾耐久、不掷破盾**；
    普通霰弹每颗 ~0.7~2.9（BasicBullet 等非特殊弹）完全挡住，盾耐久也完全不掉；
  - 自身伤害 `>= 3.0F` → **保留 0.5 最小伤害**（`living.hurt(generic(), 0.5F)`）；**主伤害 0**；
    **盾牌固定扣 12 点耐久（原版规则，已回退；不再 `1 + floor(damage)`）**；
    若盾没碎，再按原有 `shieldDisableChance`（斯巴达材质倍率保留）掷破盾：成功只让**后续**射击不再被挡
    （玩家 100 tick 冷却 / 非玩家把盾打落）；破盾判定这一发的主伤害仍被挡下；
  - **8 种特殊弹的穿透伤害保留**：BearPackShell 40%、Beowulf 30%、Krahg 40%、MicroJet 20%、
    OsborneSlug 75%、Plasma 25%、Ramrod 35%、SculkCell 70%，随附的减益也保留；
- **特殊弹穿透不受 3 点门槛限制（2026-12-16 晚修正）**：8 种子类的 `blocked` 分支恢复为无条件
  `if (blocked)`（此前加了 `damage >= 3.0F` 门槛，导致 BearPackShell 霰弹枪——brawler 1.72/颗、
  inertial 1.78/颗、kiln_gun 1.65/颗、newborn_cyst 2.25/颗、ribs_glory 3.0/颗——完全 0 穿透）。
  现在即使单颗 `<3` 也按原比例穿透（如 BearPackShell 40%、echoes_2 的 SculkCell 70%/颗），
  但 `<3` 时仍**无 0.5 最小伤害、不扣盾耐久、不掷破盾**；
- `AdvancedRound` / `GibbsRound` / 基础弹 / Shotball：格挡后没有穿透伤害（`>=3` 时仍有 0.5 最小伤害）；
- **阈值口径修正（2026-12-16 发布后）**：原先把“已减伤后的 `damage`”当 `<3` 门槛，13.5 伤害的弹丸被
  弹射物保护 IV（-80%）减到 2.7 就会被误判成小弹丸，丢掉 0.5 / 扣耐久 / 破盾判定；现在 `handleShieldHit`
  用 `projectile.getDamage()`（受击前枪械侧单颗伤害）判断，高伤弹丸面对护甲/附魔仍保留 0.5 最小伤害；
- **耐久机制（2026-12-16 晚，最终）**：`>=3` 的真实命中保持原始固定 `shield.hurtAndBreak(12, ...)`
  （不再 `1 + floor(damage)`）；`<3` 的小弹丸（霰弹每颗 ~0.7~2.9）**不再扣盾耐久**——此前一度把 `<3`
  也按固定 12 扣，结果霰弹 26 颗 ×12 = 312 点/枪，盾瞬间见底，故按“3 点以下无最小伤害”的口径一并豁免；
  其余伤害侧规则（`<3` 无 0.5 / 无破盾掷骰；破盾这一发的主伤害仍被挡下）不变；
- 未动：`FireRound` 格挡分支里 40% 几率把盾打落的火焰效果；**光束（beam / hitscan）不走 `handleShieldHit`，仍不检查盾牌**（另行讨论）。

## 5.6 微型火箭爆炸击退过强（2026-12-16，已实现）

**现状（代码核实）**：

- `MicroJetEntity.createMiniExplosion(entity, 1.0F)` → `CustomExplosion` 构造把半径 `+1.0F`，实际
  `radius = 2.0F`、`f2 = radius * 2 = 4.0`。
- `CustomExplosion.explode()` 的击退沿用原版公式：`d10 = (1 − distance / 4) × seenPercent`（0~1），
  经爆炸保护减伤后直接 `setDeltaMovement(原速度 + 归一化方向 × d11)` → **近处最大 ≈1.0 格/tick**，
  且垂直方向分量直接来自 `getEyeY() - y`，所以会把 mob 抛飞。
- 对比 `RocketExplosion`：`knockbackStrength = max(0, (1 − distance / (2r)) × 0.5)` → 最大 **0.5**。
  微型火箭爆炸的击退是普通火箭的 **约 2 倍（近距离）**，但伤害/半径更小 → 不符合微型火箭设定（0.5.5 也如此，继承机制）。
  注：`CustomExplosion` 的自定义击退分支只有 MicroJet 的 `NONE` 路径会走；HE 手雷用 `DESTROY` → `super.explode()`（原版分支）。

**修复（已实现，`1.2.2` 正式版）**：

- `CustomExplosion` 增加 `float knockbackMultiplier` 构造参数（旧构造保持 1.0，兼容现有子类），
  自定义击退计算后 `d11 *= knockbackMultiplier`；
- `MicroJetEntity` 的 mini explosion 传 `EXPLOSION_KNOCKBACK_MULTIPLIER = 0.35F`：
  近距离为 `0.35 × (1 − d/4) × seen`，普通火箭为 `0.5 × (1 − d/8)` → **任何距离都弱于火箭**
  （贴脸约 0.7× 火箭，3 格外约 0.28×）；爆炸伤害与半径不变。
- 效果：直接命中的 hurt 击退 + 爆炸击退叠加后的总量大幅下降，不再把生物“击飞”。

## 5.7 模组盾牌（斯巴达 / 沉浸工程）举盾仍可开火（2026-12-16，已实现）

**现象（代码核实）**：单手持枪的“举盾禁用开火”及其他盾牌判定只认 `Items.SHIELD`（或 `instanceof ShieldItem`）：

- 斯巴达盾牌 `ShieldBaseItem extends ShieldItem`，但 `== Items.SHIELD` 仍为 false → 客户端 `GunEventBus` /
  `ShootingHandler` 不拦，服务端 `ServerPlayHandler` 也放行 → **能边举盾边开枪**；
- 沉浸工程 `IEShieldItem extends UpgradeableToolItem`（不是 `ShieldItem`），通过
  `canPerformAction(ItemAbilities.SHIELD_BLOCK)` 提供盾功能 → 开火不拦，且旧 `instanceof ShieldItem` 的格挡 /
  火箭/手雷盾检测对它也全部失效。

**修复**：

- 新增 `util/ShieldHelper`：`isShield(stack)` = `!stack.isEmpty() && stack.canPerformAction(ItemAbilities.SHIELD_BLOCK)`；
  `isUsingShield(entity)` = `isUsingItem() && isShield(getUseItem())`。原版 `isBlocking()` 本身就检查该 ability，
  所以原版 / 斯巴达 / 沉浸工程 / 其他模组盾统一识别；
- 替换所有旧盾判定：
  - 开火锁：`event/GunEventBus`、`client/handler/ShootingHandler`、`common/network/ServerPlayHandler`；
  - 表现：`client/handler/CrosshairHandler`、`client/handler/GunRenderingHandler`、`OneHandedPose`、`OneHanded2Pose`；
  - 弹丸格挡：`ProjectileEntity.handleShieldHit` 以及 `RocketEntity`、`HeGrenadeRoundEntity`、`GasGrenadeRoundEntity`、
    `FireGrenadeRoundEntity`、`BouncyGrenadeRoundEntity`、`FireRoundEntity` 的持盾判定；
- 效果：斯巴达 / 沉浸工程盾举盾时单手枪不能开火（客户端取消 + 服务端拦截），其格挡/耐久/破盾/穿透规则与其他盾一致。

## 5.8 F1 隐藏 GUI 时本模组 HUD 仍显示（2026-12-16，已实现）

**现状**：`HUDRenderHandler`（弹药条 / 充能条 / 近战冷却 / 热管 / 命中标记 / ExoSuit 状态）与
`CrosshairHandler`（自定义准星 / 命中标记）绘制前没有检查 `Minecraft.options.hideGui`；全工程只有
`SulfurHeartsEventHandler` 检查了它 → 按 F1 截图时弹药条、准星等仍然显示（0.5.5 原作继承问题）。

**修复**：

- `HUDRenderHandler.onRenderGuiOverlay` 入口：`if (mc.options.hideGui) return;`（覆盖全部枪械 HUD 子项）；
- `CrosshairHandler.onRenderOverlay` 入口：同样检查，隐藏自定义准星与命中标记；
- `BlindnessOverlay.render`（`scguns:blindness_overlay` 全屏层）也补上同一检查；
- `SulfurHeartsEventHandler` 原本已有该检查；`AimingHandler` 的 Post 回调只更新 ADS 进度、不绘制，未改。

## 5.9 Banzai（刺刀冲锋）速度伤害公式：起跳冲刺高于迅捷 II 奔跑（2026-12-16，已实现）

**现象（代码核实）**：

- 原区域冲锋伤害 = 基础近战伤害 × `(1 + speed × 3.0/5.5/7.0)`；`MeleeAttackHandler.relativeForwardSpeed`
  取玩家 `deltaMovement` 的水平前向分量（再减目标同轴速度）作为 speed。
- 原版冲刺跳会在起跳 tick 额外加 **+0.2 blocks/tick** 前向冲量：普通冲刺 ~0.28 → 起跳 ~0.48；
  迅捷 II 冲刺 ~0.39 → 迅捷 II 起跳 ~0.59 → 起跳瞬间按更高速度结算（L3：奔跑 3.73×，起跳 4.36×；
  迅捷 II + 起跳约 5.1×）。0.5.5 原式用 `deltaMovement.length()`（把垂直 0.42 也算进去），跳跃更高；
  本移植已改成水平相对速度，但没有去掉起跳冲量尖峰。

**修复**：

- 玩家速度项改用**移动速度属性**封顶：`Attributes.MOVEMENT_SPEED × (疾跑 ? 1.3 : 1) × 2.16`，
  即 0.1 行走 → ~0.216、0.13 冲刺 → ~0.281、迅捷 II 冲刺（0.182）→ ~0.393 blocks/tick，
  与稳定奔跑的实测速度一致；迅捷/缓慢效果本来就会改该属性，而跳跃冲量不改属性。
- `relativeForwardSpeed`：玩家项取 `min(实际水平前向速度, 属性上限)`；目标相对速度项保留
  （迎头跑来的目标仍加伤害、逃跑的仍减）；俯仰接近垂直的 fallback 同样用水平速度并封顶。
- 结果：普通奔跑数值不变（L1 1.84× / L2 2.54× / L3 2.96×）；迅捷 II 奔跑约 2.18× / 3.16× / 3.75×；
  普通起跳 = 普通奔跑、迅捷 II 起跳 = 迅捷 II 奔跑，**起跳不再高于迅捷 II 奔跑**。
- `damageScalingLevel1/2/3` 默认仍 3.0/5.5/7.0；`singleTargetStab` 模式按设计不乘速度。

**状态**：⇒ 2026-12-16 **4 与 5.1~5.9 均已实现**（`1.2.2` 正式版）；5.1 按作者后续决定改为“保留持枪僵尸 + 僵尸类概率减半 + 增援僵尸不带枪”。


## 6. 枪声恐惧反馈：给受影响的附近生物加“流汗”粒子（2026-12-23，仅记录，未实现）

**来源**：2026-12-23 CurseForge 评论 —— “mob take a knockback from shot, nearby mobs take it too without damage”，
先怀疑是 bug，后确认开枪本身带“枪声恐惧/惊退”效果。玩家反馈这种“无声被推开但不掉血”看起来有点奇怪。

**已确认的行为（不是 bug）**：
- 未消音开枪时 `GunEffectsHandler.handleGunEffects`（由 `ServerPlayHandler` 开火后调用）对**射手周围**（`unsilencedRange = 20.0`）
  最近的 25 个 `LivingEntity` 逐一判断 `shouldEntityFlee`：`Animal`、`scguns:fleeing_from_guns` 标签
  （`minecraft:bee`、`scguns:supply_scamp`）、配置 `fleeingEntities`（默认 `minecraft:villager`）；
  排除已驯服动物（`TamableAnimal.isTame()` / 已驯服马）和带乘客的实体。
- 命中后只调 `entity.knockback(strength, -dx, -dz)`，**没有 hurt / 伤害**：普通 0.8、`scguns:heavy` 0.4、
  `scguns:very_heavy` 0.2。250 ms 冷却；`fireRate < 6` 的枪隔一枪触发；消音枪不触发（`if (!isSilenced)`）。
- 因此“附近生物被无伤推开”属于设计内的恐惧效果；只有**敌对怪**被无伤击退才不是这条路径（那需要另查）。

**想法（待评估，尚未写代码）**：给被枪声恐惧影响的生物加“流汗”粒子（sweat particles），让玩家一眼看出
“这是被枪声吓退了，不是伤害技能 / 不同步”；可考虑在 `applyKnockbackEffect` 成功时发一次粒子。
- 目前没有现成的 sweat 粒子类型，需决定用已有粒子（如 `DRIPPING_WATER` / `FALLING_DRIPSTONE_WATER` 等）还是自定义粒子；
  注意客户端/服务端同步与性能（每次触发最多 25 个实体、250ms 冷却）。
- 先只做**视觉反馈**，不要顺手改击退强度/范围；如果要做“恐惧提示”图标/音效另开条目。
- 另记边界：`shouldEntityFlee` 只排除已驯服动物/带乘客实体，**没有排除 `isPlayersAlly`**；
  Goety/Iron's 的动物类召唤物可能被主人自己的枪声击退；`isPlayersAlly` 目前只用于敌对仇恨路径。后续可评估是否一并修。
- 本轮只记录，不改代码。
