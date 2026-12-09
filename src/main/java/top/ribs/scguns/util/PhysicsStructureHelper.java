package top.ribs.scguns.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.ribs.scguns.ScorchedGuns;
import top.ribs.scguns.compat.SablePhysicsBridge;

/**
 * Frame conversion for blocks that physics mods have moved into a structure.
 *
 * <p>Sable (and Valkyrien Skies before it) does not add blocks to the main level: it moves
 * them into a "sub-level" and renders/physics them through a pose. A block entity inside one
 * therefore reports <b>plot coordinates</b> from {@code getBlockPos()}/{@code worldPosition},
 * while entities still report <b>world coordinates</b>. Any code that subtracts one from the
 * other is mixing two frames; for the turrets that produced a nearly constant aim, which is
 * why a turret mounted on a contraption kept firing in one direction.</p>
 *
 * <p>Both helpers return {@code null} when the position is not inside a structure (or no such
 * mod is installed), so callers can simply fall back to using the coordinates as they are.</p>
 *
 * <p><b>This class must not name a Sable type, not even in a local variable or a return
 * type.</b> It is called unconditionally - a turret ticks in any save that has one - and the
 * JVM verifies a whole class, not one method, when the class is linked. The first version of
 * this file held the Sable calls itself behind {@code ScorchedGuns.physicsStructuresLoaded}
 * checks, and that was not enough: verification resolves the types the bytecode checks
 * assignability between, so the very first call to any method here died with
 * {@code NoClassDefFoundError: dev/ryanhcode/sable/companion/math/Pose3dc} on a machine
 * without Sable, before any guard could run. That is what made entering a save crash.
 * The calls now live in {@link SablePhysicsBridge}, reached only through {@link Sable} below,
 * which is a separate class and is therefore verified separately - and only once the guard has
 * already said yes.</p>
 */
public final class PhysicsStructureHelper {
    private PhysicsStructureHelper() {
    }

    /**
     * Converts a point given in the frame of the block at {@code localPos} into world space,
     * or returns null when that block is not inside a physics structure.
     */
    @Nullable
    public static Vec3 toWorld(Level level, BlockPos localPos, Vec3 localPoint) {
        if (!ScorchedGuns.physicsStructuresLoaded || level == null) {
            return null;
        }

        return Sable.BRIDGE.toWorld(level, localPos, localPoint);
    }

    /**
     * The inverse of {@link #toWorld}: converts a world point into the frame of the block at
     * {@code localPos}, or returns null when that block is not inside a physics structure.
     */
    @Nullable
    public static Vec3 toLocal(Level level, BlockPos localPos, Vec3 worldPoint) {
        if (!ScorchedGuns.physicsStructuresLoaded || level == null) {
            return null;
        }

        return Sable.BRIDGE.toLocal(level, localPos, worldPoint);
    }

    /**
     * Converts a direction (a normal, so translation must not apply) from the frame of the block
     * at {@code localPos} into world space, or null when that block is not inside a structure.
     */
    @Nullable
    public static Vec3 normalToWorld(Level level, BlockPos localPos, Vec3 localDirection) {
        if (!ScorchedGuns.physicsStructuresLoaded || level == null) {
            return null;
        }

        return Sable.BRIDGE.normalToWorld(level, localPos, localDirection);
    }

    /**
     * The structure Sable is moving this entity with, as an opaque handle, or null. A player standing on a
     * structure is tracked by Sable even when no structure frame contains its position, which is why "standing on a
     * structure" has to be asked this way rather than with {@link #frameOf}.
     */
    @Nullable
    public static Object trackingFrameOf(Entity entity) {
        if (!ScorchedGuns.physicsStructuresLoaded || entity == null) {
            return null;
        }

        return Sable.BRIDGE.trackingFrameOf(entity);
    }

    /**
     * The structure whose frame contains {@code point}, as an opaque handle, or null when the point
     * is in the main level's own space. See {@link #betweenFrames} for why callers need it.
     */
    @Nullable
    public static Object frameAt(Level level, Vec3 point) {
        if (!ScorchedGuns.physicsStructuresLoaded || level == null) {
            return null;
        }

        return Sable.BRIDGE.frameAt(level, point);
    }

    /** The structure an entity lives in, as an opaque handle, or null for a main-level entity. */
    @Nullable
    public static Object frameOf(Entity entity) {
        if (!ScorchedGuns.physicsStructuresLoaded || entity == null) {
            return null;
        }

        return Sable.BRIDGE.frameOf(entity);
    }

    /**
     * Sable keeps the blocks <b>and entity hit boxes</b> of a structure in that structure's own
     * frame. A projectile that has entered a structure is in that frame too, while everything in
     * the main level is not, so a ray cast at an entity has to be moved into the entity's frame
     * before the boxes can be compared - which is exactly what Sable does inside its own
     * {@code ProjectileUtil} patch. Null means "main level's space" on either side.
     */
    @Nullable
    public static Vec3 betweenFrames(Vec3 point, @Nullable Object from, @Nullable Object to) {
        if (!ScorchedGuns.physicsStructuresLoaded || point == null) {
            return point;
        }

        return Sable.BRIDGE.betweenFrames(point, from, to);
    }

    /**
     * Projects a hit point computed in a structure's frame back into world space through Sable's own
     * {@code projectOutOfSubLevel}, which also accounts for the client's interpolated pose. Returns the point
     * unchanged when no physics mod is installed.
     */
    @Nullable
    public static Vec3 projectHitToWorld(Level level, Vec3 framePoint) {
        if (!ScorchedGuns.physicsStructuresLoaded || level == null || framePoint == null) {
            return framePoint;
        }

        return Sable.BRIDGE.projectHitToWorld(level, framePoint);
    }

    /** Converts a point from a structure's frame into world space (null frame: unchanged). */
    @Nullable
    public static Vec3 framePointToWorld(@Nullable Object frame, Vec3 point) {
        if (!ScorchedGuns.physicsStructuresLoaded || point == null) {
            return point;
        }

        return Sable.BRIDGE.framePointToWorld(frame, point);
    }

    /** Converts a box from a structure's frame into the world-space AABB around it (null frame: unchanged). */
    @Nullable
    public static AABB frameBoxToWorld(@Nullable Object frame, AABB box) {
        if (!ScorchedGuns.physicsStructuresLoaded || box == null) {
            return box;
        }

        return Sable.BRIDGE.frameBoxToWorld(frame, box);
    }

    /**
     * Applies a world-space recoil to a player standing on a structure, inside that structure's frame, so it does
     * not fight the motion Sable replays onto the body every tick. Returns false when the player is not on a
     * structure (or no physics mod is installed); the caller then uses its normal path.
     */
    public static boolean applyRecoilOnStructure(Player player, Vec3 worldRecoil) {
        if (!ScorchedGuns.physicsStructuresLoaded || player == null || worldRecoil == null) {
            return false;
        }

        return Sable.BRIDGE.applyRecoilOnStructure(player, worldRecoil);
    }

    /**
     * Pushes whatever physics structure a shot hit, using the same force Sable gives a player's
     * punch. See {@link SablePhysicsBridge#applyShotImpulse} for the force model, where the
     * force is applied, and the three safety limits.
     *
     * @param hitPoint impact point in the projectile's frame
     * @param forcePoint where the force is applied, in world space - the shooter's position; when
     *                   null (no shooter, e.g. a turret or a dispenser) the impact point is used
     * @param direction flight direction in the projectile's frame
     * @param punchScale how many player punches this shot is worth (0 or less does nothing)
     * @return true when a structure was found and moved
     */
    public static boolean applyShotImpulse(Level level, Vec3 hitPoint, @Nullable Vec3 forcePoint,
                                           Vec3 direction, double punchScale) {
        if (!ScorchedGuns.physicsStructuresLoaded || level == null || !(punchScale > 0.0)) {
            return false;
        }

        return Sable.BRIDGE.applyShotImpulse(level, hitPoint, forcePoint, direction, punchScale);
    }

    /**
     * Applies {@code punchScale} player-punches worth of impulse at {@code worldForcePoint}, in
     * world space, to the structure found at {@code worldHitPoint}. See
     * {@link SablePhysicsBridge#applyPunchAt}.
     */
    public static boolean applyPunchAt(Level level, Vec3 worldHitPoint, Vec3 worldForcePoint,
                                       Vec3 worldDirection, double punchScale) {
        if (!ScorchedGuns.physicsStructuresLoaded || level == null || !(punchScale > 0.0)) {
            return false;
        }

        return Sable.BRIDGE.applyPunchAt(level, worldHitPoint, worldForcePoint, worldDirection, punchScale);
    }

    /**
     * The one door onto the Sable API.
     *
     * <p>A nested class is a class of its own, so it is verified on its own schedule: touching
     * {@code PhysicsStructureHelper} does not link it, and the only thing that does is the field
     * read here - which sits behind the guard in every method above. Confirmed with a standalone
     * JVM reproduction of both shapes, because this is the kind of thing that is very easy to
     * "simplify" back into a direct call and very hard to notice afterwards.</p>
     */
    private static final class Sable {
        static final SablePhysicsBridge BRIDGE = SablePhysicsBridge.INSTANCE;

        private Sable() {
        }
    }
}
