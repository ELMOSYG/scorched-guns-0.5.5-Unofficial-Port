# WW1 附属：固定炮塔在 Sable 物理结构上的坐标系问题

给 AsYasya's WW1 Weaponry（`scgunsww1`）作者的补丁说明。

- 英文发送版：`docs/report-ww1-sable-en.md`
- Discord 复制粘贴草稿（1621 字符，<2000）：`docs/report-ww1-sable-discord.md`
- 测试环境：Minecraft 1.21.1 / NeoForge 21.1.x、**Sable 2.0.6**、**scguns 1.2.4**（本 1.21.1 移植版；helper 自 1.0.9.1 起未变）、**scgunsww1 1.1.1-r**。

> 2026-12-18 复核修订：修正了旧稿里两处不准确的地方 ——
> 1) 不能把世界方向 `look` 先加进局部点再 `toWorld`（旋转后的 pose 会把 reach 也一起转）；
>    应先把枪口基点 `toWorld`，再加世界空间的 `look * muzzleReach`。
> 2) `TurretBlockRenderer` 不需要手动做坐标换算；Sable 2.0.6 已把 BER 绘制包在子层 pose 里
>    （`LevelRendererMixin` → `VanillaSubLevelBlockEntityRenderer.renderSingleBE`），GeoBlockRenderer
>    自身也不含 blockPos 运算。看到的“模型偏移”更可能是 `clientTurretAim()` 头朝向错误带来的观感。

## 现象

玩家手操的固定机枪放在 Sable 子层（Create: Aeronautics 结构）上、且**结构旋转/移动**时：

- 炮塔顶部不指向玩家瞄准的方向（看起来像模型相对方块偏了）
- 开火时弹着点固定朝某个方向飞，不跟随准星

普通地面上一切正常。

## 原因

Sable 把子层的方块与方块实体保存在**子层自己的 plot/局部坐标系**里：`BlockEntity#getBlockPos()` /
`worldPosition`、方块状态 `FACING` 都是局部坐标；而玩家的 `getEyePosition()` / `getLookAngle()` /
`getViewVector()` 是**世界坐标**。两者相减就是混坐标系。

`TurretBlockEntity#fire(ServerPlayer, BlockPos)`（1.1.1-r）：

```java
Vec3 look = this.clampToArc(player.getLookAngle());                 // 世界方向
Vec3 muzzle = new Vec3(pos.getX() + 0.5, pos.getY() + this.muzzleHeight, pos.getZ() + 0.5)
        .add(look.scale(this.muzzleReach));                         // 局部点 + 世界向量
Vec3 aimPoint = player.getEyePosition()
        .add(player.getLookAngle().scale(this.convergenceRange));   // 世界点
Vec3 aim = this.clampToArc(aimPoint.subtract(muzzle).normalize());  // 世界 - 局部 = 混了
```

`muzzle` 是 plot 坐标（`pos` 与玩家相隔百万格），`aimPoint` 是世界坐标，所以 `aimPoint - muzzle`
几乎是常量，跟准星方向无关 → 弹道固定朝一个方向。

`clientTurretAim()` 也有同样的帧问题：

```java
float baseYaw = this.getBlockState().getValue(TurretBlock.FACING).toYRot(); // 局部朝向
float[] yawPitch = TurretAim.clampYawPitch(player.getViewVector(1.0f), baseYaw); // 世界视线
return new float[]{TurretAim.relativeYawRadians(yawPitch[0], baseYaw), ...};
```

`relativeYawRadians` 拿世界视线的 yaw 去减局部 `baseYaw`；`TurretBlockModel` 用这个转
`turret_top` 骨头，所以旋转结构上的炮塔头朝向错误。

### 渲染器

`TurretBlockRenderer` **不需要**做坐标变换：它没有任何 blockPos 运算（GeckoLib `GeoBlockRenderer`
只做 `(0.5, 0, 0.5)` 平移 + 按方块状态 facing 旋转）；Sable 2.0.6 已把 BER 调用包进子层 pose
（`LevelRendererMixin` → `VanillaSubLevelBlockEntityRenderer.renderSingleBE`）。如果修完
`clientTurretAim()` 后仍有真正的平移偏移，再单独查 GeckoLib/Sable 的渲染变换，不要先在渲染器里做坐标换算。

## 修法（可选兼容，没装 Sable 时保持原行为）

scguns（本 1.21.1 移植版）公开了 `top.ribs.scguns.util.PhysicsStructureHelper`：

```java
public static Vec3 toWorld(Level level, BlockPos localPos, Vec3 localPoint)
public static Vec3 toLocal(Level level, BlockPos localPos, Vec3 worldPoint)
public static Vec3 normalToWorld(Level level, BlockPos localPos, Vec3 localDirection)
```

没装 Sable（或方块不在子层里）时返回 `null`，所以加一个 null 回退即可，addon 不需要直接依赖 Sable；
addon 现有的 `scguns` 依赖范围 `[0.5.5.3,)` 已经包含带这个 helper 的移植版本。

### 1. `TurretBlockEntity#fire`：枪口基点只 `toWorld` 一次，再加世界空间的 reach

```java
Vec3 look = this.clampToArc(player.getLookAngle());
// pos 是 Sable 子层的 plot 坐标；玩家的 eye/look 是世界坐标。
// 先把枪口基点换算到世界空间，再加世界空间的 reach。
Vec3 muzzleLocal = new Vec3(
        (double)pos.getX() + 0.5,
        (double)pos.getY() + this.muzzleHeight,
        (double)pos.getZ() + 0.5);
Vec3 muzzleWorld = PhysicsStructureHelper.toWorld(this.level, pos, muzzleLocal);
Vec3 muzzle = (muzzleWorld != null ? muzzleWorld : muzzleLocal).add(look.scale(this.muzzleReach));
```

注意：**不要**先把 `look.scale(muzzleReach)` 加进局部点再 `toWorld` —— 结构旋转后，reach 也会被 pose
一起旋转。`aimPoint` / `aim` 保持原样（本来就是世界空间）；这样 projectile、音效、弹壳用的都是世界坐标枪口。

### 2. `TurretBlockEntity#clientTurretAim`：先把玩家视线转进炮塔自身坐标系

```java
public float[] clientTurretAim() {
    if (this.level == null) {
        return null;
    }
    Player player = this.findManningPlayer();
    if (player == null) {
        return null;
    }
    float baseYaw = this.getBlockState().getValue(TurretBlock.FACING).toYRot();

    // 玩家 eye/view 是世界坐标；先转到炮塔局部帧，再减 baseYaw。
    // 没装 Sable 时两个 toLocal 都返回 null，回退到原来的世界视线。
    Vec3 view = player.getViewVector(1.0f);
    Vec3 eye = player.getEyePosition();
    Vec3 localEye = PhysicsStructureHelper.toLocal(this.level, this.worldPosition, eye);
    Vec3 localAim = PhysicsStructureHelper.toLocal(this.level, this.worldPosition, eye.add(view));
    Vec3 localLook = localEye != null && localAim != null ? localAim.subtract(localEye) : view;

    float[] yawPitch = TurretAim.clampYawPitch(localLook, baseYaw);
    return new float[]{
            TurretAim.relativeYawRadians(yawPitch[0], baseYaw),
            TurretAim.pitchRadians(yawPitch[1])
    };
}
```

两个点用同一个 `worldPosition`/pose 做逆变换，相减即局部方向（无平移项）。非 Sable 世界下与旧代码完全一致。

### 可选：骑手身体朝向

`TurretSeatEntity#tick` 也用 `entity.getViewVector(1.0f)` + 局部 `baseYaw` 设置 `entity.yBodyRot`，
旋转结构上骑手身体可能朝向不对（纯视觉）。这部分未实测；如果在意，可在那里套用同样的局部视线转换。

## 我们这边试过什么（为什么只能在附属里修）

在 scguns 侧用 mixin `@Redirect` 拦 `Level.addFreshEntity`，在子弹生成后改位置与速度 —— **无效**：
方向在更早的 `fire()` 减法里就已经算错，生成后再改无法还原玩家原本的准星意图。炮塔头朝向又是由
附属自己的 `clientTurretAim()` 驱动的，scguns 也没法替它修正。所以这两处都需要附属自己改。

## 验证说明

- 没有附属源码/构建，无法由我们重建 `scgunsww1` 打补丁；上面代码是照着 1.1.1-r 反编译的
  `TurretBlockEntity` 写的。两处混帧计算在字节码里是直接可见的；scguns 自己的 `TurretBlockEntity`
  就是同一套模式（`getMuzzlePosition` 局部 → `toWorld` 一次；目标/瞄准点用 `toLocal` 进局部帧）。
