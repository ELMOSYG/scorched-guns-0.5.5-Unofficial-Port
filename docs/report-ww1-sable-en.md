# WW1 Weaponry: fixed turrets on Sable sub-levels mix two coordinate frames

Report for the author of **AsYasya's WW1 Weaponry** (`scgunsww1`, tested with **1.1.1-r**).

This is an optional Sable compatibility issue (no crash): player-manned fixed turrets work on ordinary
ground but misbehave once placed on a Sable sub-level / Create: Aeronautics structure. The 1.21.1
Scorched Guns port's own turrets already handle this and can be used as a reference.

Tested with: Minecraft 1.21.1, NeoForge 21.1.x, **Sable 2.0.6**, **scguns 1.2.4** (the 1.21.1 port;
helper API unchanged since 1.0.9.1).

## Symptoms

On a **rotated or moving Sable structure**:

- the turret head does not point where the player is aiming (it looks "offset" from the block), and
- bullets fly in a roughly fixed direction that does not follow the crosshair.

On normal ground everything is fine.

## Why

Sable keeps the blocks (and block entities) of a sub-level in **that sub-level's plot/local frame**:
`BlockEntity#getBlockPos()` / `worldPosition` and the blockstate `FACING` are local, while the player's
`getEyePosition()` / `getLookAngle()` / `getViewVector()` are **world-space**. Any subtraction between
the two is between different frames.

In `TurretBlockEntity#fire(ServerPlayer, BlockPos)` (1.1.1-r):

```java
Vec3 look = this.clampToArc(player.getLookAngle());                 // world direction
Vec3 muzzle = new Vec3(pos.getX() + 0.5, pos.getY() + this.muzzleHeight, pos.getZ() + 0.5)
        .add(look.scale(this.muzzleReach));                         // local point + world vector
Vec3 aimPoint = player.getEyePosition()
        .add(player.getLookAngle().scale(this.convergenceRange));   // world point
Vec3 aim = this.clampToArc(aimPoint.subtract(muzzle).normalize());  // world - local = mixed
```

`muzzle` is in plot coordinates (where `pos` is ~millions of blocks away from the player), `aimPoint`
is world-space, so `aimPoint - muzzle` is nearly a constant vector regardless of where the player looks.
That is why the shot direction is fixed.

`clientTurretAim()` has the same frame problem for the head rotation:

```java
float baseYaw = this.getBlockState().getValue(TurretBlock.FACING).toYRot(); // local facing
float[] yawPitch = TurretAim.clampYawPitch(player.getViewVector(1.0f), baseYaw); // world view
return new float[]{TurretAim.relativeYawRadians(yawPitch[0], baseYaw), ...};
```

`relativeYawRadians` subtracts the local `baseYaw` from the world-view yaw. `TurretBlockModel` reads
this for the `turret_top` bone, so the head rotates to the wrong angle on a rotated structure.

### About the renderer

I do **not** think `TurretBlockRenderer` needs coordinate changes. It contains no block-position math
(GeckoLib's `GeoBlockRenderer` only translates `(0.5, 0, 0.5)` and rotates by the blockstate facing).
Sable 2.0.6 already wraps BER draws in the sub-level pose (`LevelRendererMixin` ->
`VanillaSubLevelBlockEntityRenderer.renderSingleBE`), so the model follows the structure normally. The
"offset" appearance is most likely the wrong head yaw coming from `clientTurretAim()`; after fixing the
aim, check whether any real translation offset remains before touching the renderer.

## Suggested fix

`scguns` (this 1.21.1 port) exposes a small public helper,
`top.ribs.scguns.util.PhysicsStructureHelper`:

```java
public static Vec3 toWorld(Level level, BlockPos localPos, Vec3 localPoint)
public static Vec3 toLocal(Level level, BlockPos localPos, Vec3 worldPoint)
public static Vec3 normalToWorld(Level level, BlockPos localPos, Vec3 localDirection)
```

They return `null` when Sable is not installed (or the block is not inside a Sable structure), so a
`null` check gives the old behaviour with no hard Sable dependency in the addon. The addon's existing
`scguns` version range `[0.5.5.3,)` already accepts the port builds that contain this helper.

### 1. `TurretBlockEntity#fire` — convert the muzzle base once, then add the world-space reach

```java
Vec3 look = this.clampToArc(player.getLookAngle());
// pos is in the Sable sub-level's plot frame; the player's eye/look are world-space.
// Convert the muzzle base point to world space FIRST, then add the reach in world space.
Vec3 muzzleLocal = new Vec3(
        (double)pos.getX() + 0.5,
        (double)pos.getY() + this.muzzleHeight,
        (double)pos.getZ() + 0.5);
Vec3 muzzleWorld = PhysicsStructureHelper.toWorld(this.level, pos, muzzleLocal);
Vec3 muzzle = (muzzleWorld != null ? muzzleWorld : muzzleLocal).add(look.scale(this.muzzleReach));
```

Important: do **not** add `look.scale(muzzleReach)` to the local point before `toWorld` — with a
rotated pose the reach itself would be rotated by the structure. `aimPoint`/`aim` stay as they are
(they are already world-space). The projectile, sound and casing then all use the world-space muzzle.

### 2. `TurretBlockEntity#clientTurretAim` — convert the player's view into the turret frame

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

    // Player eye/view are world-space; convert them into the turret's own frame before
    // subtracting baseYaw. Without Sable both toLocal calls return null and we keep world view.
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

(Subtracting two transformed points gives a direction without translation; both calls use the same
`worldPosition`/pose. On a non-Sable level this is exactly the old code.)

### Optional: rider body yaw

`TurretSeatEntity#tick` sets `entity.yBodyRot` from `entity.getViewVector(1.0f)` and the local
`baseYaw` too. That may make the rider's body turn to the wrong world yaw on a rotated structure
(cosmetic). I have not verified this part; the same local-view conversion above can be applied there
if it matters.

## What we tried from the scguns side (why the fix belongs in the addon)

We tried a scguns-side mixin `@Redirect` on `Level.addFreshEntity` in `fire()` to correct the
projectile's spawn position/velocity after it is created. It is ineffective: the direction has already
been computed wrongly before the entity is spawned, so there is no way to recover the intended aim
from the spawned entity. The head yaw is also generated in the addon's own `clientTurretAim()`. Both
need the fix inside WW1 Weaponry.

## Environment / verification

- Minecraft 1.21.1, NeoForge 21.1.x
- Sable 2.0.6
- scguns 1.2.4 (1.21.1 port; same helper in 1.0.9.1, where the issue was first observed)
- scgunsww1 1.1.1-r
- We could not rebuild the addon from source; the snippets are written against 1.1.1-r's decompiled
  `TurretBlockEntity`. The two mixed-frame computations are directly visible in its bytecode. The
  same pattern is what scguns' own `TurretBlockEntity` uses (`getMuzzlePosition` -> `toWorld` once;
  targets/aim points brought into the local frame with `toLocal`).
