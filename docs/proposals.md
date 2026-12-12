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

**改造方向**：
1. 蓄力 + 释放：按住触发键进入蓄力，松开后向准星方向做一次短距离冲刺，冲刺途中对碰到的目标结算一次伤害
   （保留小范围判定，避免完全变成单点）。
2. 伤害公式：蓄力时长（分段）+ 速度项（玩家水平速度与目标速度）+ 刺刀等级/材质；蓄力过久进入“抖动期”，
   命中率下降或伤害不再增长。
3. 冲刺距离、蓄力上限、最小蓄力、冷却、判定半径、速度系数都进 `bayonet_charge` 配置段。
4. 旧的“冲刺范围伤害”保留为开关（现有 `single_target_stab` 之外再加一个“旧机制”开关，默认关），避免整合包直接失去旧手感。

**待定**：
- 触发键：长矛是右键，但本模组的右键另有用途（瞄准/交互），需要确认改成“按住近战键”还是“右键 + 潜行”等组合，
  或允许配置。
- 是否需要保留冲刺前置条件（长矛不要求冲刺）。
- 蓄力期间的移动限制、与举盾/装填/刺刀近战的互斥关系。
- 动画：需要新的蓄力与冲刺姿势，先确认能否复用现有刺刀动画。
- 是否给女仆/警卫也加同类机制（目前只有玩家）。

**状态**：仅记录，未实现；排在 1.2.x 稳定之后。
