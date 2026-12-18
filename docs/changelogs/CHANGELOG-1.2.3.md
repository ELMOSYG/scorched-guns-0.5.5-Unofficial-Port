1.2.3 更新（当前版本；版本号固定，不再递增）

版本号说明
- 本 mod 当前版本固定为 1.2.3（`mod_version=1.5.0+1.2.3`，jar 为 `scguns-1.2.3.jar`）。以后不再随意递增，除非玩家明确要求。
- 1.2.4–1.2.8 是此前误用的临时构建编号，已作废；它们的内容全部并入本 1.2.3 构建，对应的临时 changelog 文件已合并删除。

新增
- 可选客户端联动：安装 Fancy Tab Sections（`fancytabsections` ≥ 6.2.1）后，Scorched Guns 创造模式枪械页的 140 把枪会按蓝图流派分为 12 个可折叠分类：古典 12、边疆 11、锈岭 11、联邦 18、巨鲸 7、扫荡 12、阿斯加里安 21、COG 21、猪灵 7、深暗 4、末地 6、赤焦 10。每把枪仍保留满弹匣 NBT，与原平铺列表一致。
  - 分类标题直接复用现有蓝图物品名，并显示对应蓝图图标；FTS 自带的索引跳转/折叠功能可用。
  - 分类顺序沿用原标签页中各蓝图流派的先后；分类内枪械保持原有顺序。
  - 归类以蓝图页面为准：`kiln_gun` 在边疆（Frontier）分类（蓝图页面 lore-only 条目，无枪械台配方），不在深暗。已按枪械台配方的 `blueprint` 原料 + `BlueprintScreen.LORE_ONLY_ITEMS` 核对全部 140 把枪，0 处不一致。
- Viventrum 指南新增第 6 页 “获取与驯服”：Viventrum Package 放出的是已驯服随从；野生个体不会自然生成，只来自刷怪蛋（创造）或指令，可用钻石驯服（1/3）。package tooltip 加 “Releases an already-tamed Viventrum.”。

修复
- 两种研磨机（研磨机与动力研磨机）现在都能处理多组输入，不再因此卡住。以前每个非空输入槽都必须各自匹配一个独立配方原料，所以把多个黄铜面具放进不同输入槽时配方匹配失败、机器直接停工。现在机器会继续工作：每次处理第一个匹配槽里的一个物品，只消耗一个面具，其余面具留给后续周期。这个行为与冲压机一致（冲压机本来就容忍多余的输入组）。
  - 配方匹配改为按物品数量计算并容忍剩余输入：原料可以从一个堆叠的数量里扣；多出来的输入组也不会再让本来有效的配方失效。
  - 完成一次加工时，只消耗配方要求的那几个原料（每个原料各 1 个），其他槽里的物品保留。
  - 多个配方同时匹配时，优先需要原料最多的那个，避免单原料配方抢走多原料配方。
  - 验证：4 个黄铜面具 → 消耗 1、剩 3、产出 2 个处理过的黄铜混合物；硫磺块+燧石+木炭+硝石粉 → 6 个火药；2 硝酸盐火药粉+2 铅弹 → 3 个 Nitro Buckshot；2 Nitro Powder+2 Vehement Coal → 11 个 Nitro Powder Dust，各剩 1。
- Viventrum 随从修复（这些缺陷在官方 1.20.1 0.5.5 里同样存在，属于上游继承）：
  - 读档/重启不再回满血：只在真正驯服（`applyTamingSideEffects=true`）时 `setHealth(40)`；读档保留存档血量（超过 40 夹到 40，未驯服夹到 24）。
  - 只有主人能操作：服务端+客户端加 `isOwnedBy(player)`；其他玩家右键 PASS，不能拆走枪/头盔/装甲板、治疗或切模式。
  - 目标 goal 不再重复累积：`setTame` 与换枪/卸枪重建 goal 时同时清空 `goalSelector` 和 `targetSelector`。
  - 友伤：`ProjectileEntity.onHitEntity` 的盟友/同类过滤扩展到 `TamableAnimal`，并让同一主人的驯服宠物互为盟友；直击弹丸不再打主人/同队/同主宠物（爆炸类 AoE 走 Explosion，未单独过滤）。
  - 主动索敌从“只打僵尸”改为全部敌对生物（`Mob` + `Enemy` 谓词）；主人仍被 `TamableAnimal.canAttack` 排除；`OwnerHurt*`/`HurtByTargetGoal` 保留。
  - 巡逻时不再启用 `WaterAvoidingRandomStrollGoal`，避免随机漫步抢走巡逻导航。
  - 原版头盔不再渲染两次：`ViventrumRenderer.renderVanillaHelmet` 改为只画一次外层 `PLAYER_OUTER_ARMOR`（含 hat），与 Vanilla `HumanoidArmorLayer` 对 HEAD 的处理一致；GeoLib 头盔/方块头颅不变。
  - 验证：测试服 `/summon scguns:viventrum 0 100 0 {Owner:[I;1,2,3,4],Health:5.0f}` 后 `data get entity ... Health` 为 `5.0f`（旧版会重置为 40.0f）。
- 指南第 3 页右键模式顺序改为实际代码顺序：Sitting → Following → Patrolling / 坐下 → 跟随 → 巡逻。

说明 / 保持原样（不是 bug）
- Fancy Tab Sections 是可选前置，声明为客户端可选依赖。没装 FTS 时保持原来的平铺列表不变；服务端不需要 FTS。
- ExoSuit 蓝图解锁的是护甲而不是枪，因此没有 ExoSuit 枪械分类。
- Viventrum：任意非护甲物品仍可被装备；坐下仍会攻击；钻石驯服 1/3 概率且失败也扣钻石；枪打空自动补满、不耗备弹；枪伤/命中/连发按难度与 `mobGunDamageMultiplier` 缩放；包裹仍直接放出已驯服个体；不新增自然生成，也不删除钻石驯服分支。均按玩家确认保持原样。
