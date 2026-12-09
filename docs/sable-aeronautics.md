# Sable 与 Create: Aeronautics 兼容说明

Sable 会把方块结构变成**子世界（sub-level）**：结构可以整体平移、旋转，而结构内的方块实体仍然
持有**世界坐标**。所以兼容的关键只有一条规则：

> **世界坐标直接用；方块内部的偏移（枪口、射线起点）必须过 `PhysicsStructureHelper` 转换。**

这条规则弄反，就会出现"在物理结构上炮塔不转、索敌错"这类现象——那是另一个移植版反馈的问题。

---

## 一、我们的实现

| 组件 | 位置 | 作用 |
|---|---|---|
| 静态桥 | `compat/SablePhysicsBridge` | 反射拿到 `SubLevelContainer` / `SubLevel` / `LogicalPose`，提供世界↔局部变换与冲量 |
| 工具层 | `util/PhysicsStructureHelper` | `toWorld` / `toLocal` / `normalToWorld` / `applyShotImpulse` / `applyPunchAt` |
| 加载标志 | `ScorchedGuns.sableLoaded`、`physicsStructuresLoaded` | Sable 或 Valkyrien Skies 加载时置位；其余逻辑据此降级 |

**没有 Sable 专用 mixin。** 全部走静态桥：签名在编译期检查，Sable 没装时 `toWorld` 返回 `null`，
调用方回退到未变换的坐标——不会因为反射字段改名而静默失效。

## 二、支持矩阵

| 功能 | 状态 | 说明 |
|---|---|---|
| 炮塔索敌（搜索框、距离） | ✅ | 用 `worldPosition`（世界坐标），无需变换 |
| 炮塔枪口位置 | ✅ | `toWorld(worldPosition, muzzleLocal)` |
| 炮塔瞄准（pitch/yaw） | ✅ | 目标经 `toLocal` 回到炮塔自身坐标系后再算角度 |
| 炮塔射击方向与弹道 | ✅ | 发射点用世界坐标，弹道本身在世界空间 |
| 敌方炮塔（Enemy Turret） | ✅ | 同上，四类炮塔共用 `TurretBlockEntity` 逻辑 |
| 枪弹推动物理结构 | ✅ | `applyShotImpulse`，力度与自旋上限可配置 |
| 光束武器（激光）落点 | ✅ | 世界坐标直接使用 |
| 结构内机器（压机/粉碎/炮塔模块） | ✅ | 只看方块本地状态，不依赖世界位置 |
| 玩家在结构上开火 | ✅ | 玩家坐标本身就是世界坐标 |
| 结构移动时炮塔朝向更新 | ✅ | 每 tick 用当前 pose 重算 |

## 三、游戏内验证清单

放到一艘飞行器（或 Sable 测试结构）上，逐条打勾：

1. 放一座**普通炮塔**，装玩家索敌模块 → 目标在结构侧后方时枪口能转过去
2. 结构**旋转 90°** → 炮塔仍指向目标（不是指原来方向）
3. 结构**上升/下降** → 俯仰角跟着变
4. 开火 → 子弹从枪口出（不是从结构原点出）
5. 子弹打在**另一个**结构上 → 那个结构被推动、且不会无限自旋
6. 放**敌方炮塔** → 索敌与旋转同样正确
7. 结构移动时打开炮塔 GUI → 配置界面不崩溃
8. 拿掉 Sable 进游戏 → 以上功能全部退回主世界行为，无报错

## 四、已知未覆盖（不影响上述功能）

| 项 | 说明 |
|---|---|
| 结构内的**生物 AI** 寻路 | 由 Sable 负责；我们未额外处理 |
| 结构**跨维度**移动 | 未测试 |
| Valkyrien Skies | 只有加载标志，没有专项适配（1.21.1 上基本用不到） |

## 五、给未来的自己

改炮塔或任何"从方块位置发射东西"的代码时，先问一句：**这个坐标是世界坐标还是方块内偏移？**
- 世界坐标：直接算
- 方块内偏移：`PhysicsStructureHelper.toWorld(...)`
- 世界 → 方块内：`toLocal(...)`

把搜索框、距离比较改成局部坐标会让索敌静默失效——这正是我们在另一个移植版里看到的现象。

## 三、实体命中：结构里的实体也在自己的坐标系

上面那条规则只写了「方块」。**实体同样有自己的坐标系**：Sable 把结构上的实体（包括坐垫乘客）的坐标和
碰撞箱都保存在 sub-level 自己的 frame 里，而不是世界坐标。于是：

- 世界空间的射线去和 `entity.getBoundingBox()` 比较，等于拿世界坐标和 plot 坐标相减——永远不命中；
- Sable 自己是这样修的（反编译 `sable.mixin.entity.entity_interaction.ProjectileUtilMixin`）：
  取射线起点的 frame 与**目标实体**的 frame，若不同就先把射线两端用
  `subLevel.logicalPose().transformPosition / transformPositionInverse` 换到目标 frame，再 `AABB.clip`；
  命中位置按目标 frame 返回，距离比较改用 `distanceSquaredWithSubLevels`。

本项目在 `ProjectileEntity` 里按同一思路实现（`ProjectileEntity#getHitResult`、`#entitySearchBox`）：

| 位置 | 处理 |
|---|---|
| 候选实体查询 | 射弹自身在结构 frame 里时，把查询用的 AABB 用 pose 投影成世界空间 AABB 再 `getEntities` |
| 命中裁剪 | 射线起点 frame ≠ 目标实体 frame 时，射线两端换到目标 frame 再 clip |
| 命中点 | clip 结果在目标 frame，返回前用 pose 换回世界坐标（伤害/粒子在世界空间） |
| 遮挡射线 | 跨 frame 时跳过主世界方块遮挡检查（那条射线不在主世界空间） |

注意 `PhysicsStructureHelper` 里只能出现不依赖 Sable 类型的门面方法，Sable 类型全部留在
`SablePhysicsBridge`——这条规则见该文件的类注释，破坏它会在没有 Sable 的客户端上
`NoClassDefFoundError`。

## 四、后坐力与“在结构上连续开火会起飞”

旧判断用「方块坐标换算是否非零」来测试玩家是否站在结构上：

```java
Vec3 converted = PhysicsStructureHelper.toWorld(player.level(), player.blockPosition(), Vec3.ZERO);
return converted != null && converted.distanceToSqr(Vec3.ZERO) > 1e-4;   // 只对 plot 坐标成立
```

**玩家和普通实体不一样**：Sable 把玩家留在世界坐标里，每 tick 把结构的位移增量重放到玩家身上
（`sable.mixin.entity.entities_stick_sublevels.player.ServerPlayerMixin#tick`，字段
`sable$trackedSubLevelPos`）。所以 `player.blockPosition()` 是世界坐标，`inBounds(pos)` 的 plot 判定失败，
`toWorld` 返回 null——正好在最需要它的场景里返回 false。

返回 false 后，后坐力走「in the air, aiming down」分支（`1.25x` 向上），高速武器连发时一发一发把玩家顶起来，
也就是玩家反馈的「在结构上开火会起飞」。

现在改成问 Sable「这个实体属于哪个 sub-level」：`PhysicsStructureHelper.frameOf(player) != null`，与 Sable
自己的投射物代码用同一个 API。检测通过后后坐力的竖直分量直接置 0（结构上无法「顶」），水平分量保留。

### 命中判定再加两道保险

结构在旋转时，查询时候的 pose 和裁剪时候的 pose 可能已经不同，单靠「把射线换到目标 frame」仍会偶发打空
（表现为子弹穿过实体、打到后面的结构）。所以现在对每个候选实体依次尝试：

1. 射线换到目标 frame（Sable 自己的做法）；
2. **反向投影**：射线保持世界坐标，把目标碰撞箱用 pose 投影到世界空间再裁一次；
3. 仍未命中时回退到 `ProjectileUtil#getEntityHitResult`（Sable 已经改写过的版本）。

候选实体的查询盒在装了物理结构 mod 时再放宽 1 格，用来吸收旋转造成的投影抖动。三者都失败才真正算穿过。

### 最终处理：在结构自己的坐标系里施加后坐力

只把竖直分量置 0 不够：**只要仍然往玩家身上写世界空间速度，连续开火就会被抬起来，朝天开火也一样**——说明抬升不是
「后坐力方向」造成的，而是「往 Sable 托管的玩家上写世界速度」本身造成。同一个现象在别的枪械 mod（IAA）上也复现，
所以这是「后坐力 = 直接改玩家速度」这类实现与 Sable 的通用冲突。

Sable 拥有结构上玩家的运动：`ServerPlayerMixin#tick` 每 tick 按 `lastPose → logicalPose` 的差把玩家位置重放一次，
并且用 `ActiveSableCompanion#getTrackingSubLevel` 判断玩家被哪个结构带着走。所以判断“站在结构上”必须用
**`trackingFrameOf`（`getTrackingSubLevel`）**，而不是 `frameOf`（`getContaining`）：玩家站在甲板上时可能不在任何
结构 frame 的“包含”范围内，但一定在 tracking 里。

施加方式改成 Sable 自己的模式：

```java
SubLevelHelper.pushEntityLocal(subLevel, player);   // 位置/朝向换进结构 frame
try {
    Vec3 localMotion = pose.transformNormalInverse(player.getDeltaMovement());
    Vec3 localRecoil = pose.transformNormalInverse(worldRecoil);
    player.setDeltaMovement(localMotion.add(localRecoil));   // 在结构坐标系里加冲量
} finally {
    SubLevelHelper.popEntityLocal(subLevel, player);         // deltaMovement 用 pose.transformNormal 转回世界
}
```

这样加进去的是和空地上同样的冲量，只是在玩家身体实际被模拟的坐标系里表达，不再与每 tick 的位置重放互相拉扯。
实现位置：`SablePhysicsBridge#applyRecoilOnStructure`（门面 `PhysicsStructureHelper#applyRecoilOnStructure`），
调用点在 `GunEventBus#applyGunKnockback`。

如果以后发现这条路径仍有异常，最保守的降级是把结构上的后坐力改成纯客户端相机后坐力（不写任何速度），
机制解释与原因都记录在上面。

### 命中判定：直接复用箭矢那条路

手工做跨坐标系裁剪仍然会出现「命中但有偏移」。箭矢在 Sable 里的命中断言走的是被 Sable 改写过的
`ProjectileUtil#getEntityHitResult`：它把射线换算到目标实体的 frame、裁剪、再把命中点留在该 frame 里，
下游用 Sable 的 `ProjectileUtilMixin` / `HitResultMixin` 处理坐标系。

所以射弹对每个候选实体**先问这个被改写的帮助函数**，拿到命中点后用 Sable 自己的
`ActiveSableCompanion#projectOutOfSubLevel(Level, Vec3)` 投影回世界空间再生成效果——这也是箭矢把命中点放回
世界的同一个入口（它会用客户端插值后的 pose，而手写 `logicalPose` 换算会差一帧）。只有它返回空时才回退到我们
自己的跨 frame 裁剪。

头爆盒只在我们自己的路径命中时比较：Sable 返回的命中点在目标 frame、头爆盒也在目标 frame，两者可以比；但一旦
命中点已经投影回世界，再和局部头爆盒比距离就会误判。

### 实体的命中还栽在“先被方块截断”上

你观察到的现象是：射弹优先打中坐垫生物**背后的墙体**，而不是生物本身。这不是坐标系问题，而是命中顺序问题：
`tick()` 原来先把这一 tick 的线段**截断到方块命中点**，再用截断后的线段找实体。只要方块的命中距离算出来比实体近
（结构上 pose 抖动、方块面正好卡在生物碰撞箱前方），实体就永远轮不到。

现在两者各自裁剪、按距离取近者：

1. 用完整线段（`segmentEnd`）做方块裁剪，记下 `blockDistance`；
2. 也用完整线段找实体（`findEntityOnPath` / `findEntitiesOnPath`）；
3. 过滤掉 `距离 > blockDistance` 的实体（墙后面的不结算），剩下的才 `onHit`；
4. 没有实体时才走方块命中的分支。

这样“墙前的人”一定比“墙”更近，命中就归人。

### 爆头盒：按“沿射线距离”判，而不是比两个命中点

结构上无法爆头的直接原因是上一版在 Sable 命中路径上把爆头判定整段跳过了。修好这一条后又暴露出第二个问题：
爆头盒比实体碰撞箱小一圈，身体命中点（尤其被子弹半径膨胀过）几乎总在射线更早的位置，拿两个命中点的世界距离
去比就会随机失败——平地上也会。

现在的判据改成在同一帧里沿射线比较：

```java
double headDistance = rayStart.distanceTo(headLocal);
double bodyDistance = localBodyHit == null ? MAX : rayStart.distanceTo(localBodyHit);
boolean headshot = localBodyHit == null || headDistance - bodyDistance < 0.5;
```

- 身体命中点用我们自己裁剪的 `localBodyHit`，与头盒同在目标的 frame 里，不受 Sable 返回点的影响；
- 命中点需要给效果用时才用 `projectOutOfSubLevel` 投回世界（`hitPosWorld` 标记防止二次投影）；
- 没有 frame 转换（平地、普通世界）时退化为原来的世界空间行为。

### 血粒子落在碰撞箱底部：不要在非结构目标上做 frame 投影

命中点从 Sable 的 `ProjectileUtil` 拿到后，之前**无条件**调了 `projectOutOfSubLevel`。对主世界实体来说命中点本来就是
世界坐标，再投一次会被当成某个结构 frame 里的点换算，Y 被压低——表现就是血粒子始终在碰撞箱底部生成。

现在只在目标真的属于结构 frame 时才投影：

```java
Vec3 rawHit = sableHit.getLocation();
sableHitPos = PhysicsStructureHelper.frameOf(entity) == null
   ? rawHit
   : PhysicsStructureHelper.projectHitToWorld(this.level(), rawHit);
```

同时给服务端加了一条受 `bloodDebugLog` 控制的日志（`SCGUNS-BLOOD-SRC`），会打印血粒子的发送坐标与实体碰撞箱
的 y 范围。下次再出现“血的位置不对”，把 `bloodDebugLog` 打开复现一次，就能直接看到是命中点错了还是客户端画错了。

### 命中点改用“我们自己的裁剪点”

Sable 的 `ProjectileUtil` 结果只用来判断“这一发算不算命中”：命中坐标一律取自己的 `collisionBox.clip(rayStart,
rayEnd)`。这样身体命中和头部命中共用同一套几何——头爆点本来就来自后者，所以它是准的；`ProjectileUtil` 返回的
点则会落到实体脚底，血粒子因此贴着碰撞箱底部生成。目标在结构 frame 里时再把这个点用 `projectOutOfSubLevel`
投回世界。

另外加了两条 debug 日志（`SCGUNS-HIT`：实体、本地命中点、Sable 命中点、最终命中点、碰撞箱 y 范围、是否爆头、
是否有 frame；`SCGUNS-BLOOD-SRC`：血包发送坐标与实体 y 范围）。两者都是 `LOGGER.debug`，出现“位置不对”时直接
看日志就能判断是哪一侧的问题。

### 爆炸射弹与 Sable 结构：不可修

枪械的爆炸射弹（榴弹、火箭等）走的是本模组自己的爆炸逻辑，不是 Minecraft 的 `Explosion`；而 Sable 只接管原版爆炸
系统（`Explosion` 对 sub-level 的处理），所以这些射弹的爆炸不会作用到结构上，也炸不掉结构里的方块。这是两套系统
的边界，不是可以调参或打补丁修掉的问题。

对外的统一回复（英文）：

> Explosive rounds run their own explosion logic instead of Minecraft's vanilla explosion system, and Sable only
> supports the vanilla explosion system, so this is a limitation we can't fix on our side.

中文：

> 爆炸射弹的运行逻辑与 Minecraft 本身的爆炸不同，而 Sable 只支持原版爆炸系统，所以这是一个无法修复的特性。
