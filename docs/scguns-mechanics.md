# Scorched Guns 1.21.1 移植版 —— 机制参考

本文记录这个移植版里**已经核实过**的机制，供做附属、写数据包、或将来调整时参考。
每一条都标了出处（代码位置或数据文件），未经核实的写「待核实」。

---

## 1. 开火模式（FireMode）

`common/FireMode.java` 定义了 8 个模式，但**只有注册过的才能用** —— 未注册的值会被
`FireMode.getType(...)` 静默退回 `SEMI_AUTO`（半自动）。写数据时务必核对：

| id | 是否注册 | 说明 |
|---|---|---|
| `scguns:semi_automatic` | 是 | 半自动 |
| `scguns:automatic` | 是 | 全自动（按住持续射击） |
| `scguns:burst` | 是 | 连发 |
| `scguns:pulse` | 是 | 蓄力 |
| `scguns:beam` | 是 | 持续光束（按 `beamAmmoConsumptionDelay` 持续扣弹） |
| `scguns:semi_beam` | 是 | 半自动光束（每段只扣 1 发） |
| `scguns:automatic_beam` | 是（本移植版补注册） | 全自动光束：按射速反复「开始一段光束」，即 `semi_beam` 的连发版 |
| `scguns:beam_burst` | 是（本移植版补注册） | 连发光束 |

> **历史问题**：`automatic_beam` 与 `beam_burst` 的枚举值一直存在，但从未 `registerType`，
> 所以写进数据也会变成半自动 —— 看上去像「模组只支持半自动光束」，实际是注册遗漏。

### 全自动光束的行为

- 判定上属于**光束家族**（`FireMode.isBeam(...)` = `BEAM` / `SEMI_BEAM` / `AUTOMATIC_BEAM`）。
- 弹药：走 `semi_beam` 那条分支，**每一段只扣 1 发**（不是持续烧弹）。
- 观感：客户端 `BeamHandler.AUTOMATIC_BEAM_GAP_MS`（60 ms）会在两次开火之间把光束判定为
  「本段结束」，于是按住扳机时呈现**脉动**，而不是一条不断的光。
  该值必须**小于射击间隔**（`rate 3` = 150 ms 时可以）；把 `rate` 调到 1（50 ms）就会连成一条。

### 光束枪需要的数据字段（`general` 段）

```
beamColor, secondaryBeamColor, enchantedBeamColor, enchantedSecondaryBeamColor
beamMaxDistance, beamDamageDelay, beamAmmoConsumptionDelay
```

---

## 2. 装填类型（ReloadType）

| id | 真实语义 | 数量 |
|---|---|---|
| `scguns:mag_fed` | 弹匣供弹：一次装填装满 | 90 把 |
| `scguns:manual` | 手动：一次装填装满 | 40 把 |
| `scguns:single_item` | **用「单个物品」装满整个弹匣** | 11 把 |

> **命名陷阱**：`single_item` 的 “single” 指**物品**（一个能量核心），不是发数。
> 实测：消耗 1 个 `scguns:energy_core`，**一次装满整个弹容**（`laser_musket` 7 发、`cr4k` 150 发）。
> 不要理解成「装一次加一发」。

用 `single_item` 的 11 把枪（消耗品一致，是刻意设计，不宜单独改动）：

```
basker, blasphemy, inquisitor, pyroclastic_flow, spitfire      -> scguns:blaze_fuel
cr4k_mining_laser, flayed_god, laser_musket, minksy,
shard_culler, waltz_conversion                                 -> scguns:energy_core
```

---

## 3. 能量核心类武器的平衡模型

这是一套**闭环经济**，不是「弹药免费」：

```
造核心（造价贵 + 需要电力基建）
   -> 装填：消耗 1 个核心，装满一整匣
   -> 打空：抛出「耗尽的核心」（reloadByproduct + byproductChance，laser_musket = 0.6）
   -> 回收再加工 -> 回到第一步
```

- 好处：单发伤害较高 + 核心可回收。
- 代价：核心造价 + 电力基建（本模组自带 `lightning_battery` / `polar_generator` /
  `powered_macerator` 等，构成完整的弹药产业链）。
- 因此 `cr4k_mining_laser` 能有 150 发：它是采集工具，靠 `enableMining` / `miningSpeed`。

---

## 4. 弹丸「优势」（advantage）系统

数据文件：`data/scguns/entity/advantages.json`（内置默认在
`config/ProjectileAdvantageConfig.java#loadDefaults`，文件存在时以文件为准）。

每个优势包含：

```json
{ "multiplier": 1.75, "causes_fire": true, "fire_duration": 2,
  "target_tags": ["minecraft:sensitive_to_smite"] }
```

判定在 `entity/projectile/ProjectileEntity#advantageMultiplier`：

1. 若优势名为 `undead` / `illager` / `water`，**先问实体自报的族群**（见第 5 节）；
2. 再遍历 `target_tags`，按**实体类型标签**匹配；
3. 命中则应用 `multiplier`，并在 `causes_fire` 时点燃 `fire_duration` 秒。

> 第 1 步是本移植版补的：原先只看实体类型标签，于是「戴上僵尸头的试验假人」永远吃不到
> `scguns:undead` 的加成。

---

## 5. 生物族群判定

`util/MobType.java#of(Entity)` 的顺序：

1. `Player` 返回 `UNDEFINED`；
2. **反射调用实体自己的 `getMobType()`**（按类缓存方法，无编译期依赖），非 `UNDEFINED` 就用它；
3. 退回 `EntityTypeTags`（`SENSITIVE_TO_SMITE` / `SENSITIVE_TO_BANE_OF_ARTHROPODS` /
   `SENSITIVE_TO_IMPALING`）与 `AbstractIllager`。

这样任何**在运行时改变自己族群**的实体都能被识别：例如试验假人（`dummmmmmy`）戴上僵尸头后
自报为亡灵，本模组的近战 / 光束 / 附魔加成都会生效。

`getPuncturingDamageReduction` 目前是空实现（`return damage;`），属未启用内容。

---

## 6. 数据包覆盖

数据包放在世界的 `datapacks/<名称>/`，结构照模组内的路径：

```
datapacks/<名称>/pack.mcmeta                     {"pack":{"pack_format":48,...}}
datapacks/<名称>/data/scguns/guns/<枪>.json       整份覆盖（不是合并）
```

仓库 `datapacks/` 下的示例：

- `greaser-smg-900rpm` —— 用 `general.rpm` 覆盖射速（需本移植版的连续射速改造，尚未落地）；
- `waltz-automatic-beam` —— `fireMode: scguns:automatic_beam` + `rate: 3`。

> **提醒**：覆盖是**整份替换**，所以要复制原文件再改，只改需要的字段。

---

## 7. 本会话核实过的「定义了但未启用」清单

（供将来决定是否启用或清理，切勿当作 bug 直接「修」掉）

| 项 | 状态 |
|---|---|
| `scguns:automatic_beam` / `scguns:beam_burst` | 已由本移植版补注册，现在可用 |
| `Gun.Reloads.infiniteAmmo` / `Gun.General.infiniteAmmo` | 字段存在但无人消费（唯一生效的是 NBT `IgnoreAmmo`）；要做「免耗材」枪需要接线 |
| 血月袭击 `blood_moon_raid.json` | 缺少 `raid_level`，按等级索引的 `RaidConfig` 永远不会选中它，因此不会被触发 |
| 末地袭击语言键 | `raid.scguns.end` 等三条只有文本，上游与我们都**没有**对应的袭击数据 |
| 7 组进度文本 | `flint` / `copper` / `iron` / `ancient_brass` / `mk43_rifle` / `nervepinch` / `flayed_god`：语言文件有、没有对应进度 JSON |
| 附魔 `fire_starter` | 语言文件有、`data/scguns/enchantment/` 里没有 |
| `entity.scguns.redcoat` | 死键（另一个移植版有 `RedcoatEntity`，我们没有） |
| 堡垒战利品只挂 `bastion_treasure` + `bastion_bridge` | **有意为之**：让 `super_shotgun` 等顶级武器保持稀有，勿补 `bastion_other` |
| 穿甲（`PUNCTURING`） | 每级 +5% 暴击率 + 5 点穿甲，但「点数穿甲」几乎不生效；射速 -6%/级、后坐力 +10%/级 |
| 高能子弹（`ramrod_round`） | 优势 `scguns:undead`，数据文件里是 1.75 倍 + 2 秒点燃 |
| 枪手 AI（`GunAttackGoal`） | 刻意不接 `baseRate * mobFireRateMultiplier`：有走位、瞄准延迟与点射节奏 |
| 女仆兼容定位 | 视为「可直接用枪的可移动炮塔」；炮塔弹丸的穿甲是**真生效**的，若复用会让女仆强于玩家 |

## 8. 破盾概率与斯巴达盾牌（Spartan Shields Unofficial）

枪械对举盾目标的处理在 `ProjectileEntity.ProjectileHelper.handleShieldHit`：每种射弹带一个固定的
`shieldDisableChance`（如 AdvancedRound 0.45、OsborneSlug 0.9），命中时掷一次；成功则打断举盾（玩家 100 tick
冷却 / 非玩家把盾打落在地），失败则该发被盾完全挡下（只掉盾耐久 + 0.5 反伤）。

**目标方向是让斯巴达盾牌在枪械战斗里更有用**，所以材质倍率全部 ≤ 1，且按该 mod 的真实耐久分档——它的盾耐久
远高于原版盾（336）与工具：

| 耐久 | 代表材质 | 破盾倍率 |
|---|---|---|
| ≤ 120 | 木（104） | 1.00x |
| ≤ 240 | 金（192）、银（216）、石（230） | 0.90x |
| ≤ 360 | 青金石（300）、锡/琥珀金（320） | 0.80x |
| ≤ 480 | 铜（400）、镍（420）、魔力钢/精炼萤石（450）、铅（480） | 0.70x |
| ≤ 600 | 铁（538） | 0.58x |
| ≤ 760 | 康铜（640）、青铜（680）、铝/殷钢（720）、锇（750） | 0.50x |
| ≤ 900 | 钢（800） | 0.42x |
| ≤ 1300 | 元素钢（1080）、流明（1280） | 0.34x |
| ≤ 1800 | 铂（1536）、黑曜石（1600） | 0.27x |
| ≤ 2700 | 信号铁（2048）、钻石（2560） | 0.20x |
| ≤ 3100 | 泰拉钢（2920） | 0.16x |
| ≤ 3400 | 末影（3120） | 0.13x |
| 其它 | 下界合金（3554）、精炼黑曜石（3750）、MEK 能量盾（2M+） | 0.10x |

塔盾（物品 id 含 `tower`）再乘 0.8；最终概率夹紧在 0~1。原版盾牌与其他 mod 的盾不受影响（倍率 1.0）。
配置项：`compat.spartan_shield_material_break_chance`（默认 true），关掉就回到「所有盾同一概率」。

实现刻意不引用斯巴达盾牌的类，只用注册名命名空间判断，因此没装该 mod 时这个文件也能正常加载。

## 9. 警卫村民持枪 AI：后撤参考持弩猪灵

原来警卫进入 6 格内会用 `LandRandomPos.getPosAway` 找一个远处的落点导航过去。问题是这条路会**转身**：后退时
身体朝向落点，枪口随之离开目标，整段后撤都不会开火，而且和“举盾”目标抢导航。

现在照搬原版猪灵的后撤写法（`PiglinAi` 注册 `BackUpIfTooClose.create(5, 0.75F)`，其 tick 是）：

```java
mob.getMoveControl().strafe(-speed, 0.0F);                       // 倒着走
mob.setYRot(Mth.rotateIfNecessary(mob.getYRot(), mob.yHeadRot, 0.0F));   // 身体朝向立刻对齐头部
```

- 触发距离改成 **5 格**（猪灵同值），后撤速度 **0.75**（同值）；
- 后撤前 `getNavigation().stop()`，避免旧路径和 strafe 抢移动；
- 后撤期间**继续开火**（猪灵举弩后退时同样会射击），射击门控只保留视线、`seeTime`、枪的射程与射速；
- 没有视线时仍回退到“找远处的落点走过去”，因为猪灵在这种情况下直接不开火，而警卫需要脱离近战。

实现位置：`compat/guardvillagers/GuardGunAttackGoal#position`（常量 `RETREAT_RANGE` / `RETREAT_STRAFE_SPEED`）。


## 10. 爆头碰撞箱：从模型导出的表

爆头判定在**服务端**，而生物的模型（`RavagerModel` 的 `ModelPart` 树）只在**客户端**存在，所以不能直接按骨骼判定。
现在的机制分三层：

| 层 | 来源 | 适用 |
|---|---|---|
| 手写表 | `BoundingBoxManager` 静态块里的 `registerHeadshotBox(...)` | 已调好的生物（僵尸、村民、猪、马……），永远优先 |
| 模型导出表 | `GeneratedVanillaHeadshotBoxes`（由脚本生成） | 手写表没有的原版生物，例如劫掠兽、监守者、唤魔者系的空缺 |
| 动态兜底 | `DynamicHeadshotBox`（体型 + 眼高，宽体按体宽前移/下移） | 其它 mod 的生物 |

### 模型导出表怎么来的

`tools/gen_headshot_boxes.py` 从 Minecraft 的映射 jar 里反推：

1. `EntityRenderers` 的静态初始化 → `EntityType.X` 对应哪个渲染器（`REF_newInvokeSpecial` 直接构造器引用）；
2. 渲染器构造器 → `new XxxModel(...)`，并读取渲染器 `scale()` 里 `PoseStack.scale` 前的第一个常量（村民 0.9375、幻翼 1.0 这类）；
3. 模型类（含父类链）里所有静态构建方法 → 找 `"head"` 部件，沿 `addOrReplaceChild` 的父子链累加 `PartPose.offset`，再取它的 cube 并集。

坐标换算沿用原版渲染约定：模型 16 像素 = 1 格、Y 轴向下、整体再平移 +24 像素（1.5 格）并 `scale(-1,-1,1)`，所以：

- 盒子底 = `24 - headMaxY`（像素，从脚算）
- 盒高 = `headMaxY - headMinY`
- 前移 = `-(headMinZ + headMaxZ) / 2`（模型 -Z 是正前方），运行时按 `yBodyRot` 旋转
- 再乘渲染器 `scale`，幼体额外 ×0.5

这些值写进 `GeneratedVanillaHeadshotBoxes`（`ModelHeadshotBox`），只需在模型或映射更新后重跑脚本：

```
python tools/gen_headshot_boxes.py
```

脚本只会补手写表没有的类型，所以手调过的条目不会被覆盖。剩余缺口是**没有 `head` 命名部件的模型**（恶魂、末影龙等）和 mod 生物——它们继续走动态兜底；要给某个 mod 生物精修，可以按同一套像素单位手写一条 `registerHeadshotBox`（或在后续版本里加数据包覆盖）。

脚本的解析细节（踩过的坑）：

- 模型代码里的 `texOffs(w, h)` 和 7 参数的 `addBox(..., CubeDeformation)` 都会往栈上压数值，所以解析器现在
  **模拟数值栈**并按调用签名弹出参数，否则 `addBox` 会拿到错位的六个值（悦灵、旋风人当初就是这么偏的）；
- 模型部件的父子关系跟着 `aload N` / `astore N` 走（javap 的 `aload   4` 带多空格，正则要吃 `\s*`），少了父级
  offset 会让海豚、旋风人这类“头挂在 body 下”的模型整体上移；
- 渲染器 `scale()` 取 `PoseStack.scale` 之前的第一个常量：幻翼是 `1 + 0.15 * size`（取 1.0），村民是 0.9375；
- 少数模型的 `head` 部件并不是头：守卫者的 `head` 是“身体 + 一圈尖刺”，并集 30×30 像素，所以它和远古守卫者
  改为手写表（守卫者 8×8、远古守卫者 16×16），脚本会自动跳过手写表已有类型。

补充的解析坑（第二版）：

- 父部件要在**名字常量出现的那一刻**取 `aload` 的变量号：`addBox(..., CubeDeformation)` 的参数 `aload` 会覆盖
  “最后一个 aload”，照抄会让悦灵、美西螈、狼这类“头挂在 body 下”的盒子丢掉父级 offset（狼盒子因此偏高、
  美西螈整体错位）；
- lambda 里 `new` 的类名在 javap 里是注释 `// class .../XxxRenderer`，模型引用也必须带包路径
  （否则会把 `createModel` 这种方法名当成模型）；
- 模型类除了看渲染器构造器，还要看类声明的泛型（`MobRenderer<Entity, XxxModel>`）并回溯父渲染器
  （洞穴蜘蛛在 `SpiderRenderer` 里建模型、凋灵骷髅在 `SkeletonRenderer` 里建模型）。

手动条目：洞穴蜘蛛按蜘蛛盒 ×0.7；僵尸马与马/骷髅马一致；凋灵骷髅按 1.2 倍体型改为 10×29。

幼体：`NoChildRotatedHeadshotBox` 是“幼体直接不给爆头”，但犹猪兽/僵尸犹猪兽的幼体有自己的模型，原来却共用
成年盒，看起来像一整块大碰撞箱。新增 `ChildRotatedHeadshotBox`（旋转盒 + 幼体按 0.5 整体缩放，头大小、离地高度、
前移量一起缩），这两个生物改用它；其它已有 `NoChild*` 条目的生物保持“幼体无爆头”。
