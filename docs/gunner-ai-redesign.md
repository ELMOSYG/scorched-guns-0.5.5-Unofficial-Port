# 原生枪手 AI 重做（2026-12-21；**2026-12-22 15:16 已放弃并回滚到 AI 改动前 jar A59332F0**）

> **⚠️ 2026-12-22 15:16：玩家反馈 AI 不生效、枪械类敌人实现困难，已决定备份并撤销到 AI 改动前。**
> 运行时与 build/libs 已恢复 `A59332F0ADFB4F91`（12-20 19:19 备份）；备份及源码注意事项见
> `E:\mod\backups\gunner-ai-abandoned-20261222-1515\README.txt`、`docs/HANDOFF.md` #106。
> **以下 §1–§6 仅作历史记录；当前安装的 scguns 不含这些 AI 改动。**

> **2026-12-22 15:00 重要变更：见文末 §6。** 下文 §2/§3 是 12-21 全局替换版的设计记录；当前源码已把
> 新版三档 AI 移到独立类 `ArchetypeGunAttackGoal`，只对 `#scguns:new_gunner_ai` 标签中的生物启用；
> `GunAttackGoal` 已恢复为 12-20 之前的原始 AI（SCguns 本体怪物、Raid、SCExtra RRC 继续用原 AI）。

> 状态：**已实现进 1.2.3 工作树并装入测试 jar；客户端动画尚未实机目视验收**。
> 来自玩家当前的原话大意：
> 「生物的持枪动画可以套用弩的动画，装填动画也用弩的，解决手臂动不了的问题，记得做左撇子差异；
> AI 差异：只到近距离射击且不走位（僵尸类低智商）、走位模仿骷髅（高智商）、原版猪灵（普通）的后撤行为；
> 再加自研的 burst 系统，解决生物只会开几枪就停下来的行为。」
>
> 补充约束：「如果生物有自己的移动和走位逻辑就不要替换了，只替换攻击行为。」

## 1. 持枪 / 装填动画（已实现）

* 新增 `client/util/MobGunAnimation`，直接调用原版 `AnimationUtils.animateCrossbowHold` /
  `animateCrossbowCharge`，不再写死手工角度。左右手按 `LivingEntity.getMainArm()` 交给原版
  `rightHanded` 参数处理（左撇子镜像）。
* `GunAttackGoal` 换弹开始时 `startUsingItem(MAIN_HAND)`，结束/停止时 `stopUsingItem()`。装填期间
  若枪的 `getUseDuration` 先结束（短于 reloadTimer），每 tick 在必要处重新启动 use，保持
  `isUsingItem() && getUseItem() instanceof GunItem` = 弩蓄力姿态；完成换弹回到持枪姿态。
* 装填不会停掉朝向，但不同档的走位不同：`tick` 的 `updateMovement`、`LookControl.setLookAt` 和
  `lookAt` 在 `handleReload` 之前执行，`handleReload` 不再 `navigation.stop()`，也不再清
  `strafingTime`。HIGH 装填中继续骷髅侧移；**NORMAL 装填中不后撤**（超出 idealRange 仍可接近，
  否则站定），正常射击时的后撤速度由 0.75 降为一半 `0.375`。只调用 `lookAt` 只转 body yRot，
  现已补 `getLookControl().setLookAt(...)`，头部 yHeadRot 也会持续转向目标（修正僵尸平时不朝向）。
* `MixinHumanoidModel`（骷髅、普通类）、`MixinAbstractZombieModel`（僵尸系）、`MixinIllagerModel`
  （灾厄村民）和新增的 `MixinPiglinModel`（猪灵/僵尸猪灵在 `super.setupAnim` 后会重写双臂）
  都改为调用同一个 helper。自定义的 `HornlinModel` / `ZombifiedHornlinModel` 持枪分支也改用 helper。
  `MixinPiglinModel` 的 `rightArm`/`leftArm`/`head` 来自父类 `HumanoidModel`，所以该 mixin 类直接
  `extends HumanoidModel<Mob>` 用继承字段；对 `PiglinModel` 用 `@Shadow` 会因字段不在目标类而启动崩溃。
* Goety 命名空间的生物仍跳过 HumanoidModel 的通用持枪姿态，由 Goety 兼容自己的 `ServantGunAttackGoal` 管。
* 现有 `MobGunSwingMixin` 仍防止持枪时挥臂当近战。

## 2. 三档 AI（已实现）

新增 `GunnerArchetype`，**由生物类型决定**，和旧的 5 档 `AIType`（现在只参与准确率）分开：

| 档位 | 生物 | 走位 |
|---|---|---|
| LOW 低智商 | 僵尸系（`Zombie` 及子类，`ZombifiedPiglin` 除外） | 接近到 `min(枪 idealRange, 10 格)` 后停住射击；不随机侧移、不后撤 |
| HIGH 高智商 | `AbstractSkeleton`（骷髅/流浪者/凋灵骷髅等） | 原版 `RangedBowAttackGoal` 的距离/侧移逻辑：超出 0.75 倍半径别浪、低于 0.25 倍会后退，20 tick 随机翻转侧移方向 |
| NORMAL 普通 | 猪灵（`AbstractPiglin` / `ZombifiedPiglin`）及其他默认 | 目标 5 格内停 navigation 用 `moveControl.strafe(-0.375, 0)` 后退（原版 0.75 的一半）；换弹时不后撤；超出 gun idealRange 才接近 |

* `GunAttackGoal` 构造器添加 `EnumSet.of(MOVE, LOOK)` flags：本体的普通枪手现在真正接管移动和朝向，
  不让僵尸近战/弓弩旧 AttackGoal 并行抢 navigation / look。
* **自动回调不强行劫持其他模组的枪手 AI，但保留显式 opt-in**：`reassessWeaponGoal` 本身对所有
  调用者开放（SCExtra 的 `GunnerEntity.finalizeSpawn` 会显式调它，RRC 生物因此恢复原 AI）。
  自动的装备变化 / tick<2 / 进世界回调只对 `#scguns:gunner`、Guard Villagers 或带
  `GunAttackAssigned` 标记的实体调用；一旦某个模组显式调用 reassess，就获得该持久标记，
  下次重载也能续上。没有标记的普通 PathfinderMob 拿起枪不会被自动接管。
* 直接 `new GunAttackGoal(...)` 的 SC2 自己怪物（Viventrum、Raid boss 等）仍照旧显式安装；
  这是本体自己的 AI，不在「不要替换其他模组移动逻辑」范围内。
* 该目标仍不适用于「保留其他模组自己的走位、只换攻击」的通用接口；Goety 使徒/教父见下节。

## 3. 自研 burst 系统（已实现）

* 删掉旧的 `burstAmount / burstTimer / burstResetTimer / burstIntervalTimer` 随机计时。
  新状态机仍沿用 `remainingBursts`（当前轮剩余发数）和 `attackTime`（距下一发冷却）两个字段名，
  以兼容 SCExtra 的 `GunAttackGoalAccessor`（它按字段名读取 `remainingBursts`、`attackTime`、
  `aimingStabilityTimer`、`isReloading`；本轮曾删字段导致 23:39 客户端启动时 Mixin 报
  InvalidAccessorException，恢复字段名即可）。
* 每次满足 `inRange && canSee && seeTime>=5 && aimingStabilityTimer>=10 && attackTime<=0`：
  - `remainingBursts<=0` 时用 `GunBurstPolicy.nextBurstSize(gun, random, 2, 3)` 开新一轮；
  - 开火后 `attackTime = MobGunFire.fireInterval(...)`（走 `mobFireRateMultiplier`）；
  - **这一轮最后一发**的延迟额外加 `GunBurstPolicy.pauseAfterBurst(gun, random, 20, 30)`，
    并乘以本体现有 `Config.COMMON.gameplay.mobBurstDelayMultiplier`（默认 1.0）；
  - 冷却结束且条件满足就开下一轮，目标丢失/换弹/停用 Goal 时重置，所以不会再开几枪就停。
* 原生枪手：非 BURST 枪每轮 **2–3 发**，轮间停顿 **20–30 tick**（再乘 mobBurstDelayMultiplier）。
  BURST / BEAM_BURST 枪：使用枪自身 `burstAmount` / `burstCooldown`，额外仍加 20–30 tick。
  这组数值只通过重载传参用于 `GunAttackGoal`；`GunBurstPolicy` 默认常量仍是 3–8 发 / 10–20 tick，
  Guard Villagers 保持原值，女仆继续用自己的配置。
  `mobFireRateMultiplier` 现在确实通过共享的 `MobGunFire.fireInterval` 生效（旧注释说没 reader 已过时）。
* 自己的 attack goal 设置 MOVE/LOOK 后，旧 `AIType.TACTICAL` 的临时找掩体分支已删除；
  旧 COWARD 恐慌 / 受伤恐慌 / BLINDED 逃跑分支也一并删除（玩家反馈逃跑速度极快、与三档 AI 不符）；
  现在 `AIType` 只剩准确率映射，不再有任何逃跑随机走位。旧 `isPanicked/panickTimer` 字段仅留作 ABI。
* **MANUAL 逐发装填**（玩家澄清：`SINGLE_ITEM` 是光束/喷火那种一个换弹物品就灌满弹匣的枪，不是
  逐发装填）：`GunAttackGoal` 对 `ReloadType.MANUAL` 每轮插入 `reloadAmount` 发（至少 1），
  每轮重新等待 `reloadTimer`；`isReloading` 期间即使用已有弹也必须继续把弹匣装完，不能被
  ammo > 0 分支提前打断。每装入一发但弹匣还没满时调用 `playMagInSound()` 播放
  `ModSounds.MAG_IN`；最后一发装满仍走原来的 `finishReload` -> `ITEM_PISTOL_COCK` 上膛音，
  不播 MAG_IN。`MAG_FED`/`SINGLE_ITEM` 完全不变、不播 MAG_IN。之前的 30 tick 完成延迟
  已按反馈删除：满弹后立即 finishReload（只剩原 MIN_AIM_TIME 10 tick 重新瞄准）。
  `SINGLE_ITEM` 恢复原来的单次 reloadTimer（不再加 30），`MAG_FED` 照旧一次换满。
  player 换弹时间不变。
  低伤害弹丸命中盾牌现在也播放 SHIELD_BLOCK 并消耗 1 耐久
  （不追加 0.5 反伤、不触发击落盾牌概率）；之前 `<3` 伤害的早退没有任何声音/耐久。
* SCExtra 的 `AnimatedGunAttackGoal` / `ScrapGuardAttackGoal` 仍继承本 Goal 并直接读写
  `attackTime`；`GunnerEntity` 通过 accessor 读 `aimingStabilityTimer`。字段名兼容后仍可用；
  `AnimatedGunAttackGoal` 按 `attackTime == startAt` 触发 GeckoLib 动画的逻辑现在跟着新冷却计时走。

## 4. Goety 使徒 / 灾厄教父（仍未实现，不在本轮）

* 使徒的 `ApostleBowGoal`、灾厄教父的 `MinisterRangedGoal` 自己占 MOVE/LOOK，且把走位和攻击绑在一起；
  没有它们的专属 Mixin 就没有「只换攻击」。本轮 **未** 动它们。
* 若以后做：在 `ApostleBowGoal` / `MinisterRangedGoal` 的攻击分支条件识别 `GunItem` 并用
  `MobGunFire.fire`；灾厄教父法杖破碎后已有自然拾取武器入口（`HuntingIllagerEntity` 开启
  `setCanPickUpLoot(true)`），可让捡到的枪走该分支。还要阻止 `reassessWeaponGoal` 再加通用 `GunAttackGoal`。
* Goety 仆从兼容里的 `ServantGunAttackGoal` 是自己重写走位（尽管模仿原 goal），不是原走位保留范例。

## 5. 验证 / 未完成

* `gradlew compileJava` / `build` 通过。实际客户端（PCL `LatestLaunch.bat`，约 230 个模组）再次启动到
  主菜单，最新日志无 `FATAL`、Mixin 失败或 scguns 异常（另有其他模组 Options 亮度越界报错，与本模组无关）。
* 服务端 RCON 实测（`scguns:bruiser` MANUAL 枪：reloadTimer=10, maxAmmo=4, reloadAmount=1；
  骷髅 AmmoCount=1 → 铁傀儡）：ammo 1→0 @0.512 s；此后每 10 tick 加一发：
  @1.126 ammo=1、@1.638=2、@2.201=3、@2.764=4。该次探针时还带 30 tick 完成延迟，第一发 @4.807 s；
  之后已按玩家反馈删除该延迟，满弹后立即 finishReload，只剩 MIN_AIM_TIME 10 tick 瞄准。
  说明不是“一次上弹算满”，而是一发一发装。2–3 发/轮与轮间 20–30 tick 仍由
  `GunBurstPolicy` 重载控制；MANUAL 只有未满的中间轮播 MAG_IN，最终上膛仍是原 COCK 音
  （本次未做音频录制验证）。
* 装填中走位/朝向：上一轮骷髅测试里 reload 窗口内位置 x 2.64→3.80→... 变化，且目标瞬移后
  yRot 从 270°→328°→379°。修复 yHeadRot 的 `LookControl.setLookAt` 未通过 RCON 量化（NBT 不暴露
  yHeadRot）；`NORMAL` 换弹不后撤和 0.375 速度、低伤盾牌 1 耐久/音效也未做真实玩家试玩。
* 没有客户端目视弩姿态/左撇子，未实现 Goety 使徒/灾厄教父的「只换攻击」或通用 accessory attack-only API。
* 仍未做：Goety 使徒/灾厄教父的「只换攻击」、通用 accessory attack-only API、客户端动画实机截图。

## 6. 2026-12-22 回滚与 opt-in 分流（用户反馈后）

玩家反馈：新 AI 直接替换原有枪手 AI，导致
1. **SCExtra 的 RRC 生物动画缺失**：后撤时播放行走动画、不持枪；
2. **SCguns 本体的持枪生物丢失 AI、只会近战**（尤其 Raid / 重载后）；
玩家要求：**保留原来的 AI；新 AI 只替换指定好的生物。**

### 6.1 当前实现（最终）

* **`GunAttackGoal.java` 恢复为 HEAD 原版 AI**（含旧 `burstIntervalTimer`、`shouldStrafe`、
  `strafingClockwise`、`aimingStabilityTimer`、恐慌等）。所有 `new GunAttackGoal(...)` 的
  SCguns 本体怪物（Adjudicator / Blunderer / Finforcer / Subjugator / Viventrum / RaidManager）
  以及 SCextra 的 `AnimatedGunAttackGoal` / `ScrapGuardAttackGoal` 子类立即恢复原走位与动画契约；
  `GunnerEntity.updateAimStates()` 读的 `aimingStabilityTimer`、`GunAttackGoalAccessor` 读的
  `remainingBursts/attackTime/aimingStabilityTimer/isReloading` 也都回到原类字段。
* **新 AI 移到独立类 `entity/ai/ArchetypeGunAttackGoal.java`**：内容就是 12-21/22 的三档 AI
  （不再被其他 mob 使用；不继承旧 `GunAttackGoal`，避免干扰 SCExtra accessor/子类）。
* **新 AI 白名单**：新实体类型标签 `scguns:new_gunner_ai`，文件
  `data/scguns/tags/entity_type/new_gunner_ai.json`。默认值 = 三档 AI 原本针对的三个原版家族：
  - `minecraft:zombie`, `zombie_villager`, `husk`, `drowned`
  - `minecraft:skeleton`, `stray`, `wither_skeleton`
  - `minecraft:piglin`, `piglin_brute`, `zombified_piglin`

  **不包含**：`vindicator` / `pillager`（有自己的原版 AI）、`scguns:*` 本体怪物（hornlin、
  zombified_hornlin、Adjudicator 等）、SCExtra RRC、其他模组枪手。数据包可增删该标签来指定
  新 AI 适用生物；其它一律用旧 `GunAttackGoal`。
* **`GunnerMobSpawner`**：
  - 删除 `hasGunnerAiOptIn` 以及 `onLivingEquipmentChange` / `tick<2` / `onEntityJoinWorld` 上的
    自动回调门槛，并恢复 **所有持枪 PathfinderMob** 在入世界/换装时 `reassessWeaponGoal` 的旧行为
    （这是 SCguns 本体 Raid / 重载后重新挂回 AI 的必要修复；12-21 的 opt-in 门槛让它们重载后丢 AI）。
  - `reassessWeaponGoal()` 与 `equipProgressionGun()` 的 goal 创建改走
    `createGunnerGoal()`：`mob.getType().is(ModTags.Entities.NEW_GUNNER_AI)` → `new
    ArchetypeGunAttackGoal`，否则 → `new GunAttackGoal`（原版）。`GuardGunAttackGoal` 不变。
  - `hasGunAttackGoal` 识别 `GunAttackGoal`、`ArchetypeGunAttackGoal`、`GuardGunAttackGoal`。
  - `GunAttackAssigned` 标签仍照旧添加/清理（兼容其他代码），但不再是自动回调的准入条件。
* **未动**：MobGunAnimation / 弩姿态与左撇子 mixin、GunBurstPolicy、MANUAL 逐发装填、
  GunnerArchetype 类、女仆/Goety 兼容、12-21 的 RaidManager 显式 `new GunAttackGoal`（现在恢复为
  原版 AI；Raid 不套新三档，除非以后单独改）。 

### 6.2 验证 / 产物

* `gradlew build` 成功。新 jar：`build/libs/scguns-1.2.3.jar`，19,637,228 B，SHA-256 前 16 位
  **`A714F1D145A3096A`**（完整 hash 见构建输出/handoff）。已覆盖客户端 mods、`E:\Server\mods`、
  `E:\mod\dist`。
* 启动实测：PCL `LatestLaunch.bat` 启动到主菜单并进入世界（Java PID 2332，15:02–15:04），
  `latest.log` 无 `FATAL` / `InvalidMixin` / `InvalidAccessor` / scguns 异常（其他模组配方/CURIOS
  等既有噪声不算）。**未做真实 RRC/SCguns 战斗目视与旧 AI 行为回归测试**，需用户实际进游戏确认。
* 若还要让某类生物用新三档 AI：编辑数据包标签 `scguns:new_gunner_ai`（或让 KubeJS/数据包追加），
  不要直接改回全局 `new GunAttackGoal`；否则会再次覆盖 RRC/SCguns 原 AI。
