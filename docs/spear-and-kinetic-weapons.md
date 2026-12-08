# 刺刀 / 长矛：IronsLib 的 KineticWeapon 机制与移植笔记

参考对象是 **Iron's Artifice 1.2.0**（`irons_artifice`）与它的依赖库 **IronsLib 2.4.0**（`irons_lib`）。
结论先说：IAA 的刺刀并不是写死的近战逻辑，而是把「原版长矛」做成了一组数据组件，交给 IronsLib 的通用
`KineticWeapon` 系统驱动。这套机制可以直接拿来做一个独立的长矛 mod。

## 1. 机制总览

`BayonetAttachmentModifier`（`io.redspace.irons_artifice.modifier.modifiers`）实现 `GunModifier`，装上后
`getPatch()` 返回一整套 `DataComponentPatch`，打进枪的 `ItemStack`：

| 组件 | 值（反编译得到） | 作用 |
|---|---|---|
| `KINETIC_WEAPON` | `createVanillaSpear(1f, 0.5f, 2.5f, 11f, 6.75f, 5.1f, 11.25f, 4.6f).withAnimation(irons_artifice:bayonet)` | 长矛本体机制 |
| `ATTACK_RANGE` | `AttackRange(2, 4.5, 2, 6.5, 0.125, 0.5)` | min/max reach、创造模式 reach、命中盒外扩、生物系数 |
| `USE_EFFECTS` | `UseEffects(canSprint = true, speedMultiplier = 1.0f)` | 使用时的疾跑/减速规则 |
| `ATTACHMENT` | `{ attachment_bayonet → iron_bayonet }` | 模型上把刺刀挂出来 |

`createVanillaSpear` 的 8 个参数与记录字段的对应关系（`javap -c` 可复现）：

| 字段 | 由参数得出 | IAA 取值 |
|---|---|---|
| `contactCooldownTicks` | 常量 | 10 tick |
| `delayTicks` | `(int)(b * 20)` | 0.5×20 = 10 tick 蓄力 |
| `dismountConditions` | `Condition.ofAttackerSpeed((int)(c*20), d)` | 50 tick 内自身速度 ≥ 11.0（骑马冲锋把骑手挑下马） |
| `knockbackConditions` | `Condition.ofAttackerSpeed((int)(e*20), f)` | 135 tick 内速度 ≥ 5.1（强化击退） |
| `damageConditions` | `Condition.ofRelativeSpeed((int)(g*20), h)` | 225 tick 内相对接近速度 ≥ 4.6 |
| `forwardMovement` | 常量 | 0.38（突刺前冲） |
| `damageMultiplier` | 第 1 个参数 | 1.0 |
| `sound` / `hitSound` | 常量 | `BAYONET_USE` / `BAYONET_HIT` |
| `animation` | `withAnimation(...)` | `irons_artifice:bayonet` |

`Condition#test(int elapsed, double speed, double relativeSpeed, double mobFactor)` 的判定是：

```java
elapsedTicks <= maxDurationTicks
    && speed         >= minSpeed * mobFactor
    && relativeSpeed >= minRelativeSpeed * mobFactor
```

## 2. 运行时流程（服务端）

`KineticWeaponHandler` 全部挂在 `LivingEntityUseItemEvent` 上，**没有任何左键/攻击钩子**：

| 事件 | 行为 |
|---|---|
| `Tick` | `level.isClientSide()` 或 `!KineticWeapon.has(stack)` 直接 return；否则 `tickCharge` |
| `Stop` / `Finish` | `endCharge`，只清 `RECENT_KINETIC_ENEMIES` 缓存，**不补伤害** |

`tickCharge` 的流程：

1. `elapsed = getUseDuration - getUseItemRemainingTicks`，小于 `delayTicks` 时按蓄力处理；
2. `getMotion(entity)` = 自身（或其坐骑）的已知位移 ×20，与视线方向点乘得到「沿视线速度」；
3. `AttackRange.of(entity, stack)` 取 reach；`getAttributeBaseValue(ATTACK_DAMAGE)` 取基础攻击力；
4. `entitiesAlongReach` 沿视线在 reach 区间扫目标；每个目标：
   - `wasRecentlyStabbed(..., contactCooldownTicks)` 防重复，命中后 `rememberStabbedEntity`；
   - 用 `elapsed` + 速度判定 dismount / knockback / damage 三个条件；
   - `stabAttack(...)` 造成 `floor(基础攻击力 × damageMultiplier)` 伤害；
   - `PacketDistributor.sendToPlayersTrackingEntityAndSelf` 发 `ClientboundKineticHitPacket`（客户端音效/命中反馈）。

也就是说：**按住右键举枪蓄力，蓄力期间靠移动/接触命中**——没有「左键刺击」这一半（原版长矛的 jab 没有实现）。

## 3. 客户端

| 组件 | 用途 |
|---|---|
| `KineticAnimations.register(ResourceLocation, KineticAnimation)` | 注册自定义第一/第三人称动画，`KineticWeapon#animation` 中的 id 用来查表 |
| `KineticAnimation` | `firstPersonUse` / `thirdPersonArmPose` / `thirdPersonItem` |
| `SpearAnimations.INSTANCE` | 现成的长矛动画，可直接复用 |
| IronsLib 自带 mixin（`ItemInHandRendererMixin`、`PlayerRendererMixin`、`ItemMixin` 等） | 动画/使用状态挂载，第三方 mod 不需要自己写 mixin |

## 4. 做一个独立长矛 mod 的最小实现

只要三块，战斗逻辑全部由 IronsLib 提供：

1. **物品类**：`use()` 里 `player.startUsingItem(hand)`；`getUseDuration` 返回 `KineticWeapon.USE_DURATION`；
   通过 `ItemAttributeModifiers` 给出攻击力（伤害公式读的是 `ATTACK_DAMAGE` 基础值）。
2. **注册时挂组件**：`KINETIC_WEAPON` / `ATTACK_RANGE` / `USE_EFFECTS`（`IronsLibRegistries.ComponentRegistry`
   三个 `DeferredHolder` 均为 public，`.value()` 拿到 `DataComponentType`）。
3. **客户端注册动画**：`KineticAnimations.register(自己的 id, SpearAnimations.INSTANCE 或自定义实现)`，
   并让 `KineticWeapon#animation` 指向同一个 id。

需要注意：

- `irons_lib` 必须声明为**必需依赖**（版本对齐 2.4.0 的 API）；
- 不给攻击属性就没有伤害（基础 1.0）；
- 判定只在服务端，客户端只负责动画与命中反馈；
- 生物也能用（`mobFactor = 0.5` 会放低生物触发的速度阈值）。

## 5. 已知 bug：`canSprint = true` 会让**所有物品**的右键打断疾跑

这是有玩家报告的「vanilla backport」长矛 mod 的问题：它给长矛加了 `canSprint = true`，结果**右键使用任意物品
都会打断疾跑**。按 IronsLib 2.4.0 的实现，机制是这样的：

```java
// UseEffects
public static final UseEffects DEFAULT = new UseEffects(false, 0.2f);

public boolean unrestricting() {
    return canSprint && speedMultiplier >= 1.0f;   // 两个条件都必须满足
}

public static boolean useIsUnrestricted(LivingEntity entity) {
    return UseEffects.of(entity.getUseItem()).unrestricting();   // 只看“正在使用的物品”
}
```

`LocalPlayerMixin` 用 `@ModifyExpressionValue`（`irons_lib$chargeIsNotASlowUse` /
`irons_lib$chargeDoesNotRefuseSprint`）把原版「使用物品时不能疾跑 / 会中断疾跑」的判定替换成
`useIsUnrestricted(...)`。也就是说：**这套豁免是按“当前正在使用的物品”查 `USE_EFFECTS` 组件生效的**。

- `canSprint = true` 只应该出现在自家 kinetic 武器上，且 `speedMultiplier` 必须 ≥ 1.0 才会生效；
- 一旦把 `canSprint = true` 挂到别处（例如作为全局默认、或给所有物品都塞一份 `USE_EFFECTS`），
  原版「使用物品不能疾跑」的判定就被整段绕开，表现就是**任何物品右键使用都不再打断疾跑、疾跑状态异常**；
- 更稳妥的写法是干脆不写 `USE_EFFECTS`（缺失组件时 `UseEffects.of` 返回 `DEFAULT = (false, 0.2)`，
  完全不影响原版行为），需要「使用时可以疾跑」时再单独给自家物品加，并在游戏内实测。

参考：

- `docs/sable-aeronautics.md`：同类「第三方 mod 机制笔记」的写法；
- 反编译命令：`javap -p -c -classpath <jar> io.redspace.ironslib.kinetic_weapon.KineticWeaponHandler`，
  其余类同理（`KineticWeapon`、`AttackRange`、`UseEffects`、`BayonetAttachmentModifier`）。
