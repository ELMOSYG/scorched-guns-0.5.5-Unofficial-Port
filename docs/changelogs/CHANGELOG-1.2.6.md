1.2.6 更新

Viventrum 随从修复（这些缺陷在官方 1.20.1 0.5.5 里同样存在，属于上游继承；本次在 1.21.1 移植版里直接修）
- 修复驯服的 Viventrum 读档/重启后回满血：只有真正驯服时（`applyTamingSideEffects = true`）才 `setHealth(40)`；读档走 `setTame(true, false)` 时保留存档血量，只在超过上限时夹到 40（未驯服夹到 24）。
- 只有主人能操作自己的 Viventrum：服务端与客户端都加 `isOwnedBy(player)` 检查；其他玩家右键直接 PASS，不能再拆走枪/头盔/装甲板、不能用修理包治疗、不能切换模式。
- 修复目标选择 goal 重复累积：`setTame` 与换枪/卸枪触发的 goal 重建现在同时清空 `goalSelector` 和 `targetSelector` 再 `registerGoals()`，不再每次读档/驯服/换枪多叠 4 个目标 goal。
- 修复 Viventrum 子弹的友伤保护：`ProjectileEntity.onHitEntity` 的盟友/同类免伤过滤原来只覆盖 `Monster`，Viventrum 是 `TamableAnimal` 被漏掉。现在 `TamableAnimal` 也走保护，并且同一主人的两只驯服宠物互相视为盟友；主人/同队玩家/其他 Viventrum 不会被它的直击弹丸打到。
- 主动索敌从“只打僵尸”改为敌对生物：`NearestAttackableTargetGoal<Mob>` + `target instanceof Enemy` 谓词，会主动攻击僵尸、骷髅、苦力怕、蜘蛛、掠夺者、史莱姆、恶魂等 `Enemy`；主人仍被 `TamableAnimal.canAttack` 排除。`OwnerHurtByTargetGoal` / `OwnerHurtTargetGoal` / `HurtByTargetGoal` 仍保留，所以谁打主人/它，它会追着打。
- 巡逻模式：`WaterAvoidingRandomStrollGoal` 在 `isPatrolling()` 时不再可启用/继续，避免随机漫步抢走巡逻导航；`handlePatrolling` 的路线不再被覆盖。

按玩家确认保持原样（不是 bug）
- 潜行右键仍可把任何非护甲、不在 `viventrum_banned_items` 标签里的物品放到主手（包括钻石、斧头等，原版 0.5.5 行为）。
- 坐下仍然会攻击（`isOrderedToSit` 不阻止攻击/索敌，原版 0.5.5 行为）。
- 钻石驯服 1/3 概率、失败也扣钻石；枪打空自动补满（不耗备弹）；枪伤/命中/连发按难度与 `mobGunDamageMultiplier` 缩放；模式切换顺序仍是“坐下 → 跟随 → 巡逻 → 坐下”；均未改。

验证
- 专用服务器（1.2.6）临时测试：`/summon scguns:viventrum 0 100 0 {Owner:[I;1,2,3,4],Health:5.0f}` 后
  `data get entity ... Health` 输出 `5.0f`（1.2.5 及更早会被 `setTame` 重置到 `40.0f`）。
- 构建 `scguns-1.2.6.jar`（19,640,025 B，SHA-256 前 16 位 `3E0E3E7C9717CA9B`）；客户端与 E:\Server 已替换 1.2.5，旧版备份在 E:\mod\backups\*1.2.5*。
