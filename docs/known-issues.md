# 已知问题与已评估方案

这份文件记录**已知但尚未修**的问题，以及每个问题评估过的方案与取舍。
修掉一条就删一条，别让它变成第二个 HANDOFF。

**来源标记**：每条标题前的方括号说明问题从哪来——
`[原作]` 上游 0.5.5 就有的行为；`[移植]` 1.21.1/NeoForge 迁移或本移植引入；
`[兼容]` 第三方模组联动；`[未确认]` 玩家报告、本地未复现、等待信息；`[提案]` 未排期的设计提案。

---

## [原作] 1. 枪械在铁砧修复会越修越贵，而砂轮虽然能重置却会洗掉附魔

**影响**：高。这是"装备会一步步失去维护能力"的问题，而且原版那个解法有代价。

### 机制

原版铁砧每次操作（修复 / 合并 / 改名）都会给物品的 `REPAIR_COST` 组件 +2，
花费按 2^n 量级上涨，超过 39 级就显示 "Too Expensive!"。枪械只有铁砧这一条修复路径
（`GunItem.isValidRepairItem`），所以会稳定累积到修不了。

### 砂轮能重置惩罚，但会清掉枪械附魔（已实测确认）

原版 `GrindstoneMenu` 生成输出时会把 `REPAIR_COST` 清掉，所以"过一遍砂轮"确实能重置修理成本。

**但同一趟操作也会剥掉附魔，而本 mod 的附魔就存在原版 `ENCHANTMENTS` 组件里**：

```java
// ScEnchants
ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
```

所以砂轮**不是**免费解法：重置换来的是"把这把枪的附魔全部洗掉"，而枪械附魔本身很贵
（附魔台、附魔书、经验）。这一条修正了早期文档里"砂轮安全"的错误说法。

### 现在的候选方案

| 方案 | 做法 | 代价 | 评价 |
|---|---|---|---|
| **① 专属维修途径**（推荐） | 走 mod 自己的机器（枪械台 / 维修套件配方）修复，不动 `REPAIR_COST` | 低～中，需加一条配方 | **不牺牲附魔，也不改原版逻辑 ✓** |
| **② 周期性清 `REPAIR_COST`** | 每 40 tick 扫背包清理 | 每 tick 约 40 ns（0.0001%） | 有效，但等于取消铁砧惩罚这一步玩法 |
| **③ tooltip 提示** | 提醒"修太贵可以过砂轮，但会洗掉附魔" | 低 | 只能当应急说明，不算解决 |
| **④ 改砂轮行为** | 让砂轮只清惩罚不清 mod 附魔 | 中，要 mixin 原版菜单 | 改动原版逻辑，风险高于收益 |

### 结论

优先 **①（专属维修途径）**：既保住附魔，又不抹掉原版铁砧的经济约束。
② 保留为配置可选项。③ 作为兜底说明。**不要再用砂轮当解法**——代价是附魔。

---

## [移植] 2. 机瞄相机骨骼会有固定偏移

**影响**：中（只影响用了相机骨骼的枪；原版 141 把不受影响）。

1.20.1 的 `GUN_DEFAULT_ORIGIN` 与移植版不同（字节码里能看到 `8.0` 常量），
而 `getCameraBone` 用的是写死的常量，加上骨骼分支绕过了原路径的补偿
（`+0.6059` 等），叠加起来表现为"相机比机瞄低约 2 格"。

**方案**：把骨骼分支**降级为兜底**（有 `ironSight.camera` 数据时优先用数据），
这样已发布行为完全不变；自定义枪改用数据键定位。

---

## [移植] 3. Create 动力合成与枪械工作台的材料不一致

**影响**：中（有 Create 的整合包里能绕过蓝图与部分材料）。

实测：137 把枪两套配方都有，其中 **90 把不一致**——22 把缺蓝图（古典/边疆可接受），
87 把材料不同，其中 78 把是"动力合成少料"（缺枪管、框架、木板、等级金属）。

**状态**：**暂不修**。用户判断"AI 生成配方布局精确度不够"，应由人工改。
需要时用只读脚本输出"哪把枪少了什么"的清单即可。

---

## [移植] 4. 1.20.1 优化 mod 未收尾

`E:\mod\scguns-optimizer`，5 个 mixin 全部生效（实测约 10% 提升），
但还留着反射打印日志，没有 README。


## [兼容] Bullet holes on a rotated physics structure face the wrong way

A hole fired at a **Sable** sub-level that is tilted or rotated lands on the wrong plane. On an ordinary block it is
correct, which is why this only shows up with physics mods installed.

The decal's orientation is stored as a `Direction`, i.e. one of six axes:

```java
public class BulletHoleData implements ParticleOptions {
   private final Direction direction;   // east / west / north / south / up / down, nothing else
   private final BlockPos pos;
}
```

A rotated structure's hit face is not axis-aligned, so the hole is snapped to the nearest axis and ends up on a
different surface than the one that was shot. The impact **impulse** had the same kind of fault and is already fixed:
the direction was being pushed through `normalToWorld` even though it was already in world space, so a rotated
structure was pushed in the wrong direction (`6255e199`).

### What it would take

Five steps, in this order, building after each one:

1. `BulletHoleData`: add `nx`/`ny`/`nz` next to the existing fields and keep the old two-argument constructor, so
   nothing else has to change yet.
2. `ModParticleTypes`: stop letting `BULLET_HOLE_CODEC` list its own fields. **There are two copies of this codec** -
   one here and one in `BulletHoleData.CODEC` - and they drift apart the moment only one is updated. Reuse the one in
   `BulletHoleData` instead of restating the fields.
3. `S2CMessageProjectileHitBlock`: carry the flight direction as an optional `Vec3`, keep the five-argument
   constructor so the seven existing call sites keep working, and pass the direction from
   `ProjectileEntity` where it is available.
4. `ClientPlayHandler`: build the normal as the inverted flight direction (falling back to the hit face), offset the
   decal along that normal instead of along a face step, and hand it to the particle.
5. `BulletHoleParticle#render`: replace `direction.getRotation()` with
   `new Quaternionf().rotationTo(0, 0, 1 -> normal)`.

The reason this was not done in the 1.0.8 cycle: the four edits touch a network message, a particle codec and a
constructor ordering (`super()` must be the first statement, so the normal has to be assigned after it). Getting it
wrong does not fail loudly at runtime - it silently draws holes on the wrong plane - so it needs a client to look at.

## [兼容] Maid compat: the particle option is in the TOML but not on the in-game screen (RESOLVED 1.2.1)

`hide_gun_hit_particles` (section `[shield]` of `config/scg2_maid_compat-common.toml`) exists and works, but it is
not offered by the in-game Cloth Config screens, so a player can only change it by editing the file.

Fixed by adding the toggle to the Combat subcategory in `SCG2TLMClothConfig.addEntries` (it applies to every
bullet hit, so it does not belong under Shield), which both screens (the `IConfigScreenFactory` screen and the
block `SCG2TLMClothConfigListener` adds to TLM's screen) share, with English and Chinese labels and tooltips in
the maid compat's lang files.
Reported 2026-11-20; fixed in 1.2.1.

## [移植] Beams: first-person and third-person are two different drawings

The client beam code has two entry points and they are not interchangeable:

- `BeamHandler#renderBeam` (and the muzzle-blocking/first-person bookkeeping around it) draws the player's own
  beam from the camera: it assumes the camera *is* the shooter, applies view bob and hand offsets, and anchors the
  line to eye height.
- the third-person path draws a beam belonging to *another* entity: it looks the shooter up by UUID, anchors at
  that entity's eye height, and must not apply any camera-space transform.

An earlier maid-compat attempt routed a maid's beam through the first-person path, which is why the beam appeared in
the wrong place and followed the camera. Any future mob beam rendering has to go through the third-person path.

Mob beams now use the real rendering: `AIGunEvent#performBeamAttack` sends `S2CMessageBeamUpdate` keyed on the
shooter's UUID, and `BeamHandler` resolves that UUID to any entity and draws it with
`calculateOtherEntityBeamOrigin`, which is third-person geometry anchored on the shooter's own eye position. Nothing
about a mob beam ever goes through the first-person path.

A beam also has to be ended: the player's client stops its beam from `C2SMessageStopBeam`, and a mob has no such
packet, so the first version left every beam permanently active - one endless line that kept following the shooter,
which read as the mining laser on guns that were semi-automatic beams. The server now schedules
`S2CMessageStopBeam` two ticks after each shot.

## [兼容] IronsLib 长矛移植：`canSprint = true` 会让所有物品的右键打断疾跑

有玩家报告的「vanilla backport」长矛 mod 存在这个问题：它给长矛加了 `canSprint = true`，结果右键使用任意物品
都会打断疾跑。按 IronsLib 2.4.0 的实现（`UseEffects`）：

```java
public static final UseEffects DEFAULT = new UseEffects(false, 0.2f);

public boolean unrestricting() {
    return canSprint && speedMultiplier >= 1.0f;   // 两个条件都要满足
}

public static boolean useIsUnrestricted(LivingEntity entity) {
    return UseEffects.of(entity.getUseItem()).unrestricting();   // 只看“正在使用的物品”
}
```

`LocalPlayerMixin` 用 `@ModifyExpressionValue`（`irons_lib$chargeIsNotASlowUse` /
`irons_lib$chargeDoesNotRefuseSprint`）把原版「使用物品时不能疾跑 / 会中断疾跑」的判定替换成
`useIsUnrestricted(...)`。所以豁免是按「当前正在使用的物品」查 `USE_EFFECTS` 组件生效的：只要 `canSprint = true`
被挂到别处（作为全局默认、或给所有物品都塞一份 `USE_EFFECTS`），原版判定就被整段绕开，表现就是右键使用任何物品
都不再打断疾跑。

**建议**：不要给非 kinetic 物品写 `USE_EFFECTS`（缺失时 `UseEffects.of` 返回 `DEFAULT = (false, 0.2)`，完全
不影响原版行为）；需要「使用时可以疾跑」时再单独给自家 kinetic 物品加，且 `speedMultiplier` 必须 ≥ 1.0，并在
游戏内实测。

完整机制与移植笔记见 [`spear-and-kinetic-weapons.md`](spear-and-kinetic-weapons.md)。

## [原作] 射弹命中判定比看到的碰撞箱宽 0.3 格

现象：子弹明显擦着实体边缘飞过也算命中，实测大约多出 0.3 格。

原因不是我们加的代码，而是上游 0.5.5 的配置默认值：

```java
.defineInRange("growBoundingBoxAmount", 0.3, 0.0, 1.0);
```

这个值会先把目标碰撞箱放大，再做线段裁剪（`grownHitPos` 回退和爆头盒都用它）。0.5.5 的默认值就是 0.3，所以
上游同样偏宽。

本移植把默认值改成 **0.0**（配置项仍在，范围 0.0~1.0，想要宽松判定可以调回去）。另外子弹自身的半径还会按
`projectile size` 对碰撞箱做一次膨胀（`getBbWidth() * 0.5`），这是「大子弹更容易打中」的刻意设计，不是这次的
0.3 格来源；如果还觉得偏宽，下一步可以把这一项也做成配置或按尺寸缩放。

## [兼容] Modular Golems（傀儡装配）

人形傀儡可以持枪射击，但节奏按它自己的远程攻击走（自动武器打几发会停一下）。当前状态可用，优先级低，细节见 `docs/modular-golems.md`。

## [移植] 吉布斯弹 / 贝奥武夫弹的抢夺奖励：待重新设计

**原版 0.5.5**：这两种弹丸（以及炮塔火力）在击杀时通过 Forge 的 `LootingLevelEvent` 临时提高抢夺等级——贝奥武夫 +3、
吉布斯 +4，再由战利品表自己的 `enchanted_count_increase` 决定多掉多少。枪和盾不会变多，因为它们的表没挂这个函数。

**当前移植**：NeoForge 21.1 没有 `LootingLevelEvent`，`LivingDropsEvent` 也改不了抢夺等级。现在的实现分两条
（`util/ProjectileLootingHelper`）：

- `applyProjectileLootingBonus` 是纯函数，供 `tepox_scguns_enchantments` 这类附属 mixin 进原版抢夺等级计算时调用；
- 没有该附属时，用 `onLivingDrops` 逐物品栈补量：`nextInt(等级 + 1)`，只补可堆叠且没到上限的栈。

**问题**：第二条只是"近似抢夺"，不是真的提高等级。稀有掉落（`random_chance_with_looting`）、`apply_bonus` 的
公式、以及其它按等级算概率的掉落都不会跟着变；玩家看到的则更像"多掉/翻倍"，与原版手感不一致。之前也出过枪和
盾被补成 3 个的问题，现在虽然用 `max <= 1` 拦住了，但根因仍是"补数量"而不是"提等级"。

**可能的方向**（待定，先记录）：

1. mixin `LivingEntity#dropFromLootTable`（或 `LootContext` 构建处）把击杀弹丸的 +3/+4 真正加到 `Looting` 等级上，
   让战利品表按原版规则自己算——最贴近 0.5.5，也能救回稀有掉落；
2. 若坚持现方案，至少把补量换成与 `enchanted_count_increase` 一致的公式（每级 0~1 个、上限受堆叠限制），并在
   文档里说明稀有掉落不受影响；
3. 附属 `tepox_scguns_enchantments` 在时继续走它的等级修补，本模组不要再重复补量。

### 隐藏附魔方案的可行性

查过 1.21.1 的两处实现：`EnchantedCountIncreaseFunction`（普通掉落数量）和
`LootItemRandomChanceWithEnchantedBonusCondition`（稀有掉落概率）都只做两件事——取
`LootContextParams.ATTACKING_ENTITY`，再调 `EnchantmentHelper.getEnchantmentLevel(LOOTING, 那个实体)`。
而 `LivingEntity#dropFromLootTable` 里 `ATTACKING_ENTITY` 就是 `damageSource.getEntity()`，我们的
`BulletDamageSource` 的 causing entity 是开枪者；`EnchantmentHelper` 这个重载读的是
`LivingEntity#getWeaponItem()`（默认主手）。所以给枪挂一个隐藏的 `minecraft:enchantments`（`looting: 3/4`,
`show_in_tooltip:false`）确实能让这两处按真实等级算。

但语义对不上，四条硬伤：

1. 附魔在**枪**上，不在**弹**上：枪本身会一直带 3/4 级抢夺，打普通弹也吃加成；原版只有吉布斯/贝奥武夫的击杀才有。
2. 结算时看的是**击杀那一刻的主手**：发射后切物品/换枪，加成消失；反过来说，手上换成真带抢夺的剑，等级也会混进来。
3. 只对“活着且手里拿着枪的击杀者”有效：炮塔火力没有 living attacker，原版炮塔那 +4 拿不到。
4. 附魔会让枪出现附魔光效，`show_in_tooltip:false` 只藏 tooltip，不藏 foil；要藏得改枪的 `isFoil`。

如果走这条路，得在开火时动态给枪挂上、弹丸落地/移除时还原 `ItemEnchantments`，还要处理切物品、读档、物品复制。
相比之下，直接 mixin 上面两个战利品类、在 `DIRECT_ATTACKING_ENTITY` 是该弹丸时把等级 +3/+4，最接近 0.5.5 的
`LootingLevelEvent`，也不受主手切换和炮塔影响。

### 已实现：mixin 提等级（2026-12-10）

`LivingDropsEvent` 里“补数量”的兜底已删除（它会强行把可堆叠物品补到超过上限，堆叠在拾取时拆分成多个，
是刷物品的来源）。改为在战利品计算期间临时给抢夺等级加值：

- `mixin/common/LivingEntityLootBonusMixin`：在 `LivingEntity#dropFromLootTable` 头尾记下/还原“本次击杀的弹丸”；
- `mixin/common/EnchantedCountIncreaseFunctionMixin`：redirect 数量函数里的
  `EnchantmentHelper.getEnchantmentLevel(LOOTING, attacker)`，加 +3/+4；
- `mixin/common/LootItemRandomChanceWithEnchantedBonusConditionMixin`：同样的重定向，让
  `random_chance_with_looting` 这类稀有掉率也吃到加成。

加成按 `DIRECT_ATTACKING_ENTITY` 的类型判断（贝奥武夫 +3、吉布斯 +4、炮塔弹丸 +4），与 0.5.5 的
`LootingLevelEvent` 等价；稀有掉率、`apply_bonus` 公式都会跟着等级走，也不再受主手切换影响。附属
`tepox_scguns_enchantments` 存在时本模组不再加值（避免叠加），它调用的
`ProjectileLootingHelper.applyProjectileLootingBonus` 仍然保留。

数量变多是正常的：1.21.1 的 `minecraft:enchanted_count_increase` 公式是
`stack.grow(round(抢夺等级 × count))`，而战利品表里写的是 `count: uniform(1..4)`。所以贝奥武夫（+3 级）击杀
`cog_minion` 的晶碳粒是 `0~1 + round(3 × U(1..4))` = **3~13 个**，吉布斯（+4 级）= **4~17 个**；空手只有 0~1。
换句话说这不是额外刷出来的，而是这张表本来就按抢夺等级设计，原版拿抢夺 III 的剑也一样（+3 级）。

## [提案] 待做提案

警卫换弹时后撤、试炼大厅战利品注入、贯穿弹附魔调整这几条还没实现，方案与注意事项记在 `docs/proposals.md`。持枪敌人与整体难度相关（持枪僵尸概率减半与增援不带枪、非玩家不暴击不爆头、困难双重缩放去除、射弹护甲耐久限频）已在 1.2.2 正式版中实现，记录见 `docs/proposals.md` 第 5 节。

## [原作] 持枪生物换装会覆盖生物原本持有的武器

**机制**：`config/GunnerMobSpawner` 在 `FinalizeSpawnEvent` 里给命中 `data/scguns/entity/gunner_mobs.json` 的生物
（或没配数据的怪物，走等级随玩家进度的分支）打上 `MobGunner`/`ThematicGunner`（或 `ProgressionGunner`）标签；
实体 tick 前两刻，只要主手拿的不是本模组的枪，就调用 `equipThematicGun` / `equipProgressionGun`，直接
`mob.setItemSlot(MAINHAND, gun)`。

- 只判断“主手是不是枪”，不判断“手里原本的东西值不值得保留”；
- 也不走 `Mob#canReplaceCurrentItem`，所以任何 mod 给结构怪/特殊怪配的近战武器、法器、任务物品都可能被枪顶掉；
- 守卫村民的代码换装路径已在 1.2.1 整条删除：枪械只来自 Guard Villagers 的装备战利品表，不再有从代码发枪或换枪的开关。

**已知例子**：铁魔法（Iron's Spells 'n Spellbooks）唤魔者法师塔里，持有狩魔者之剑的卫道士被替换成考威尔霰弹枪，
玩家看到的是原本守卫塔的卫道士变成了持枪掠夺者，且原武器直接消失。

**可能的方向**（未排期）：

1. 换装前先问 `mob.canReplaceCurrentItem(gunStack, heldItem)`，并给“结构出生”的生物加白名单/黑名单标签；
2. 只替换原版武器（剑、斧、弓、弩）或 `#c:tools` 里明确可替换的物品，其它 mod 的武器保留；
3. 加一个通用配置（类似守卫那条），默认“只给空手或原版武器的生物发枪”；
4. 结构生成器（如 Iron's Spells 的 spawner）可以在自己的怪上打标签，让本模组跳过。

**现状（2026-12-21 更新）**：已撤销「结构 / 命令生成的生物不做枪手判定」的豁免（删除 `armStructureSpawns`）。
结构的灾厄村民等现在也会正常掷枪手，不会再因为整片结构全是原版武器而让难度过低。
能否换枪仍由 `replaceVanillaWeapons` / `replaceExistingWeapons` 决定：默认只替换原版命名空间的武器（空手
也可以），其他 mod 的武器、法器和任务物品仍保留；护甲默认只填空槽。守卫村民的代码换装路径仍已删除。
剩下唯一的缺口是某些怪出生时主手为空但带着别的重要装备逻辑（比如靠 NBT 记录的武器），没有逐生物白名单；
只能从 `gunner_mobs.json` 移出该生物类型，或让整合包关闭替换。

## [原作] 贯穿弹的穿透在飞行途中接近无限

**机制**：`collateral`（⇒ 贯穿弹）等级大于 0 时，`ProjectileEntity.tick` 走 `findEntitiesOnPath`
（⇒ `ProjectileEntity:534-541` ✓）收集这一 tick 线段上的**全部**实体并逐个调用 `onHit`；
`onHit` 的删除条件（⇒ `ProjectileEntity:958-962` ✓）在贯穿等级 > 0 时不删除射弹，⇒ 射弹继续飞行，
下一 tick 再扫一遍路径上的实体。⇒ 结果：只要没撞到方块，⇒ 射弹在整段飞行过程中对路径上的每个实体都生效，
⇒ 等于“⇒ 飞行途中无限穿透” ✓

- 每次命中还会把目标 `invulnerableTime` 置 0（⇒ `ProjectileEntity:964` ✓），⇒ 同一目标可在连续 tick 被多次命中 ✓
- 部分特殊弹种另有自己的预算（⇒ `OsborneSlugProjectileEntity` 的 `remainingPenetrations = 3 + collateralLevel` ✓；
  ⇒ `BlazeRodProjectileEntity` 的 `remainingPenetrations = 2` ✓），⇒ 但普通枪械的贯穿弹没有这个上限 ✓
- 击退、⇒ 伤害均按原值结算，⇒ 没有按穿透次数衰减 ✓（⇒ 少数弹种自带 0.2~0.75 的穿透伤害系数 ✓）

**影响**：⇒ 贯穿弹在怪群/⇒ 狭窄走廊里远强于其它弹种，⇒ 一枪可以清掉一条直线；⇒ 玩家反馈“⇒ 可能过于超模” ✓

**可能的方向**（⇒ 未排期 ✓）：

1. 给普通射弹加穿透预算：⇒ `1 + level` 次，⇒ 用完即删除；⇒ 与 `OsborneSlug` / `BlazeRod` 对齐 ✓
2. 每穿透一个实体按比例衰减伤害（⇒ 例如 ×0.6 ✓），⇒ 保留“⇒ 打穿一排 ✓”的手感但削弱滚雪球 ✓
3. 同一实体只命中一次（⇒ 记录已命中 UUID ✓），⇒ 避免连续 tick 重复结算 ✓
4. 加配置开关（⇒ 次数 / → 衰减 / → 是否允许贯穿 ✓），⇒ 交给整合包调整 ✓

**状态**：⇒ 2026-12-12 已实现原版式穿透：⇒ 附魔最高等级由 1 提升到 4（⇒ `collateral.json` ✓），⇒ 穿透上限 1 + 等级
（⇒ I 级穿 2 个、⇒ IV 级穿 5 个 ✓）、⇒ 同一实体只结算一次（⇒ 记录实体 id ✓）、⇒ 命中按距离由近到远结算（⇒ 修掉“⇒ 只打前 4 个再打第 9 个 ✓”的列表乱序问题 ✓）；
⇒ 旧行为保留在 `compat` 段之外的 `gameplay.legacyCollateralPiercing`（⇒ 默认 false ✓），⇒ 打开即回到旧系统 ✓。
⇒ 特殊弹种（⇒ `OsborneSlugProjectileEntity`、⇒ `BlazeRodProjectileEntity` ✓）本来就有自己的预算，⇒ 不走这条开关 ✓

⇒ 2026-12-16 按 `proposals.md` 第 4 节调整：⇒ 最高等级 4 → **3**，⇒ 穿透预算 `1 + level` → **`2 + level`**
（⇒ I 级总 3 个 / II 级总 4 个 / III 级总 5 个，⇒ 即额外 2/3/4）；⇒ 旧版无限穿透开关不变 ✓
⇒ 同时追加穿透伤害衰减：⇒ 每穿过一个目标，⇒ 下一目标伤害 −10% 原始伤害（⇒ 线性 100%/90%/80%/70%/60%）✓

## [移植] 贯穿弹附魔的改动属于变相增强

**背景**：0.5.5 的贯穿弹（`collateral`）在射弹飞行途中不因命中实体而消失，等价于“路径上每个目标都吃一次”；
1.2.1 改成原版穿透式的确定性规则：最多穿透 `1 + 附魔等级` 个目标、同一目标只结算一次、由近到远。

**问题**：改动后单发收益从“看站位/看路径的随机上限”变成“稳定 N 个目标”，玩家只要把怪排成直线就能稳定多打，
主观上等于增强，而不是削弱。

| 场景 | 旧（0.5.5 式） | 新（1.2.1） |
|---|---|---|
| 仅 I 级贯穿弹 | 路径上不限数量 | 最多 2 个 |
| 一排 10 个目标 | 理论上 10 个 | I 级 2 个 / IV 级 5 个 |
| 每个目标伤害 | 全伤害 | 全伤害（无递减） |
| 命中顺序/数量 | 不稳定（看站位与飞行） | 固定、由近到远 |

**已考虑但不采用的方案**：

1. 每次穿透后对后续目标伤害递减（例如 ×0.75 每层）。
2. 收紧次数：`level` 而不是 `1 + level`（I 级 1 个、IV 级 4 个）。
3. 重新引入随机穿透概率（例如每个目标 50% 才继续）。
4. 把附魔最高等级退回 I（配合 1 + 等级仍然是 2 个）。

**状态**：⇒ 2026-12-12 记录，⇒ 按玩家要求**暂不修改**；⇒ 如果后续觉得超模，再从上面前三个方案里挑一个实现。

⇒ 2026-12-16 已将 2026-12-14 提案落地：⇒ 初始额外穿透 2 个、⇒ 最高 3 级，⇒ 详见 `proposals.md` 第 4 节 ✓

## [未确认] 客户端视觉问题（2026-12-13 玩家反馈）

三个玩家报告（本地无法复现），初步判断多数属于客户端渲染/优化模组冲突，先记录取证要求：

1. **Rocket 抖动、朝向不对**：`RocketRenderer` 与 0.5.5 字节码一致，同样直接用 `getXRot()` 旋转，未做 pitch 插值；
   1.20.1 原版也不是插值版本。**2026-12-13 已确认真实存在、0.5.5 原作同样有**：所有会渲染 3D 射弹模型的实体都会出现，
   原因是客户端对射弹做了本地位置预测、与服务器同步包互相拉扯（`/tick rate 5` 可放大成碰撞箱抖动）。已修复：射弹只由服务器推进，
   客户端跟随同步；同时拖尾朝向/长度改为 tick 间插值，Rocket/Grenade 实体俯仰也补了插值；
   仍需报告者提供模组列表（重点 Sodium/Embeddium/Iris、ImmediatelyFast、
   Entity Culling、First Person Model 类）与是否开光影，以及在只装 scguns + 前置时是否复现。
2. **Truant 同时出现榴弹与子弹曳光**：不是双发。Truant 的四种榴弹弹种 `visible = true`、
   `trailLengthMultiplier = 2.0`，与 0.5.5 原文件一致；曳光是 `S2CMessageBulletTrail` 打的视觉拖尾，
   不是第二颗子弹。嫌碍眼可以调低客户端 `bulletTrailLengthMultiplier`（0.1 最小）或把该枪弹种改成
   `visible: false`（会关掉拖尾消息）。
3. **手枪左手盾牌不显示**：第一人称里手枪走 `ONE_HANDED`，本模组不取消副手渲染，只在举盾时平移枪身；
   需要报告者确认是否装了 First Person Model / Better Combat / Epic Fight 等改手部渲染的模组，
   以及是否是“只按右键举盾时看不到”还是“平时也看不到”。

**需要的取证信息**：完整模组列表、`latest.log`、是否光影、单机/服务器、只装 scguns（+GeckoLib、Framework、
Curios）时是否复现、相关视频或截图。**状态**：⇒ 第 1 条已定位并修复：客户端预测与服务器同步互相拉扯（/tick rate 5 可放大成碰撞箱抖动），
射弹客户端预测默认关闭；第 2、3 条等待报告者信息。

## [原作] 双手枪隐藏副手盾牌是设计行为（不是 bug）

玩家报告“手枪时左手盾牌看不见”。核对后：

- `IHeldAnimation.canRenderOffhandItem()` 默认 false；`TwoHandedPose` 不覆盖它 → 双手武器隐藏副手。
- `OneHandedPose` 覆盖为 true → 单手枪（手枪/左轮等）正常显示副手盾牌。
- 第一人称 `GunRenderingHandler.onRenderOverlay` 对 `OFF_HAND` 有同样的判断：`gripType != ONE_HANDED && !canRenderOffhandItem()` 时直接 `return`，不渲染副手。

因此：双手武器（步枪、霰弹枪、机枪、火箭筒等）隐藏盾牌是**有意为之**——双手都占用了，右手右键用于瞄准，本来也举不起盾。
**状态**：⇒ 按设计保留；单手枪显示盾牌正常，无需修改。

## [原作] F1 隐藏 GUI 时不隐藏本模组 HUD

`HUDRenderHandler`（弹药条、准星、伤害数字等）和 `CrosshairHandler` 在绘制前**没有检查 `Minecraft.options.hideGui`**；
全工程只有 `SulfurHeartsEventHandler` 检查了它。0.5.5 原版同样如此，所以按 F1 截图时弹药条和准星仍然显示。

**状态**：⇒ 2026-12-16 已修复（`1.2.2` 正式版）：`HUDRenderHandler`、`CrosshairHandler`、`BlindnessOverlay` 的渲染入口
都加了 `if (mc.options.hideGui) return;`；F1 现在会隐藏弹药条、准星、命中标记与失明覆盖层。

## [未确认] 单手枪第一人称不显示盾牌（疑似外部模组）

- 双手武器隐藏副手盾牌是**设计行为**（`TwoHandedPose` 不实现 `canRenderOffhandItem()`）。
- 单手武器（`OneHandedPose.canRenderOffhandItem()` 返回 true）本应正常显示盾牌；本地无法复现“单手枪时盾牌不可见”。
- 报告者环境可能装了接管第一人称手部渲染的模组（First Person Model / Better Combat / Epic Fight 等）。

**需要的取证**：模组列表、`latest.log`、是否只在举盾时不可见、单机/服务器、只装 scguns + 前置时是否复现。

**状态**：⇒ 已记录，等待报告者信息；暂不改代码。

## [未确认] COG 小兵 tick 占用偏高（疑似数量堆积）

**来源**：2026-12-21 玩家 Spark 截图（`scguns 1.1.5+1.2.3`，取样里 Server thread 2.48%）。

**截图里的占用**（占总样本）：

- `CogMinionEntity.tick` **0.69%**，约是该样本 Server thread 的 28%
- 其下主要是 `Monster.aiStep` 0.58%、`LivingEntity.aiStep` 0.55%、`LivingEntity.travel` 0.36%、
  `handleRelativeFrictionAndCalculateMovement` 0.32%、`Entity.move` 0.29%，还有 `serverAiStep` 0.19%
- 同一张图另有 `ProjectileEntity.tick` 0.41%、`BatGlowberryGoal.canUse` 0.36%、`MobGunFire.fire` 0.20%、
  `SulfurheadEntity.tick` 0.15%、`TraumaUnitEntity.tick` 0.12%

**已核对**：`CogMinionEntity.tick` 服务端额外逻辑只有攻击倒计时（攻击时递减，到 6 时命中一次）；
动画只在客户端。它没有自定义 travel/寻路/大范围搜索；截图的大头是原版 `LivingEntity.travel` → `Entity.move`
物理移动。也就是说目前没有看到像 Goety 厨师那样的一条“每 tick 扫全配方表”的固定昂贵路径；
更像 Cog 小兵同时存活数量多，把普通的逐实体移动成本放大了。

可能的数量来源：自然生成 `cog_minion_biome_modifier.json`（`#c:is_general`，weight **34**，每组 1）
、`treated_brass_raid` 的 henchman（weight 5）、结构里的 cog_minion spawner。尚未统计世界中实体数，
也没有确认是哪一种来源。

另：`BatGlowberryGoal.canUse` 0.36% 是独立热点——它每 20 次随机检查触发一次 17×17×17 的
`findNearbyGlowBerry` 方块扫描，蝙蝠多时也要留意，但和 COG 小兵无关。

**待取证 / 下一步**：用 Spark 看 `scguns:cog_minion` 实体数量；比较清掉/不刷小兵时是否消失；
若是数量问题，再评估自然生成权重/结构刷怪笼/袭击增援的上限，不要先改 tick 逻辑。

**状态**：⇒ 仅记录，未改代码、未复现。
