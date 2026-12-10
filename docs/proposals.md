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
