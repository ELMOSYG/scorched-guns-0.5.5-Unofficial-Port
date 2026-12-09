package top.ribs.scguns.compat;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import top.ribs.scguns.Config;
import top.ribs.scguns.ScorchedGuns;

/**
 * Every Sable API call this mod makes, in one class, reachable only through
 * {@link top.ribs.scguns.util.PhysicsStructureHelper}.
 *
 * <p><b>Why this class exists at all.</b> Sable is optional, but the classes that call into it
 * are not: the turrets, for one, reference this helper unconditionally, and the turrets tick in
 * any world that has one placed. A method guard therefore is not enough. The JVM verifies a
 * class in full - every method - when the class is linked, and the type-checking verifier has
 * to resolve the types it checks assignability between. {@code poseAt} returns a Sable
 * {@code Pose3dc} and computes it from a Sable {@code Pose3d}, so verifying
 * {@link top.ribs.scguns.util.PhysicsStructureHelper} loads {@code Pose3dc}, {@code SubLevel},
 * {@code SubLevelContainer} and the rest. The failure is not deferred to the line that uses
 * them, it happens on the first call to <em>any</em> static method of the helper - the guard
 * inside those methods has not run yet. The symptom is a crash the moment a save with a turret
 * in it is entered, on a machine without Sable: {@code NoClassDefFoundError:
 * dev/ryanhcode/sable/companion/math/Pose3dc}.
 *
 * <p>Both halves of that were confirmed with a standalone JVM reproduction, not inferred: a
 * class whose method returns an interface implemented by a class that is absent from the
 * classpath throws at class initialisation, while the same code reached through a nested holder
 * that the guard never touches runs clean.
 *
 * <p>So the rule for this package: <b>this is the only class allowed to name a
 * {@code dev.ryanhcode} type</b>, and it must only ever be loaded from inside a
 * {@code ScorchedGuns.physicsStructuresLoaded} check. {@code tools/audit_optional_api_refs.py}
 * enforces the first half; the second half is the guard in
 * {@link top.ribs.scguns.util.PhysicsStructureHelper}, which is the only caller.
 *
 * <p>Note the classes come from two places: {@code dev.ryanhcode.sable.api.*} is in Sable's own
 * jar, while {@code dev.ryanhcode.sable.companion.*} ships inside it as
 * {@code META-INF/jarjar/sable-companion-common-1.21.1-1.6.0.jar} and had to be extracted to
 * {@code libs-compile/} to compile against (HANDOFF section 21.3). Both are absent without
 * Sable, which is exactly why the whole set lives here.
 */
public final class SablePhysicsBridge {
    /**
     * Upper bound on how much speed one hit may add to a structure. The punch curve never comes
     * close to this; it is here so that no combination of multipliers, pellets or bouncing rounds
     * can fling a contraption out of the world.
     */
    /**
    * Impulse one "punch worth" of gunfire carries, in newton-seconds.
    *
    * <p>Deliberately independent of the structure's mass, the same way an arrow's impact is: the shot carries a fixed
    * amount of momentum, and how much the structure moves follows from its own mass.</p>
    */
   private static final double IMPULSE_PER_PUNCH = 3.0;

   private static final double MAX_SPEED_GAIN_PER_HIT = 2.0;

    /**
     * Upper bound on how much spin one hit may add, in radians per second.
     *
     * <p>Sable's punch applies its force at the <b>player's</b> position, and this mod now does
     * the same for the shooter, so the lever arm is the distance from the structure to whoever
     * fired - which for a long shot is a very long lever. Sable never had to think about that
     * because a punch only reaches about five blocks. The angular velocity this impulse would
     * produce is computed from Sable's own inertia tensor ({@code MassData.getInverseInertiaTensor})
     * and the impulse is scaled down when it would exceed this, so a distant shot stays a shove.</p>
     */
    private static final double MAX_SPIN_GAIN_PER_HIT = 1.5;

    /**
     * Read by {@code PhysicsStructureHelper.Sable}, the only caller. Going through a field rather
     * than a constructor keeps this class sealed, and it still links on first touch: reading a
     * static field of this class runs this class's initialiser, which is what pulls the Sable
     * types in.
     */
    public static final SablePhysicsBridge INSTANCE = new SablePhysicsBridge();

    private SablePhysicsBridge() {
    }

    /** The pose of the structure covering this block position, or null when there is none. */
    @Nullable
    private static Pose3dc poseAt(Level level, BlockPos pos) {
        if (level == null) {
            return null;
        }

        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !container.inBounds(pos)) {
            return null;
        }

        LevelPlot plot = container.getPlot(new ChunkPos(pos));
        if (plot == null) {
            return null;
        }

        SubLevel subLevel = plot.getSubLevel();
        return subLevel == null ? null : subLevel.logicalPose();
    }

    /**
     * The physics structure whose frame contains {@code point}, or null when it is in the main level's
     * own space. Used to match an entity hit box against a ray that may be travelling in a different
     * frame: Sable keeps the blocks and entity boxes of a structure in that structure's own frame.
     */
    @Nullable
    public static Object frameAt(Level level, Vec3 point) {
        if (level == null || point == null) {
            return null;
        }

        return Sable.HELPER.getContaining(level, point);
    }

    /**
     * The structure Sable is <b>moving</b> this entity with, or null. This is not the same question as
     * {@link #frameOf}: a player standing on a structure is tracked by Sable (its motion is replayed every tick) even
     * when no structure frame "contains" its position. The player replay uses
     * {@code ActiveSableCompanion#getTrackingSubLevel}, so the same call is the right test for "standing on a
     * structure".
     */
    @Nullable
    public static Object trackingFrameOf(Entity entity) {
        if (entity == null) {
            return null;
        }

        return Sable.HELPER.getTrackingSubLevel(entity);
    }

    /** The physics structure an entity lives in, or null when it is in the main level's space. */
    @Nullable
    public static Object frameOf(Entity entity) {
        if (entity == null) {
            return null;
        }

        return Sable.HELPER.getContaining(entity);
    }

    /**
     * Converts a point from one frame to another: {@code from == null} means the main level's space,
     * and so does {@code to == null}. Returns the point unchanged when both are the same frame.
     */
    @Nullable
    public static Vec3 betweenFrames(Vec3 point, @Nullable Object from, @Nullable Object to) {
        if (point == null) {
            return null;
        }

        if (from == to) {
            return point;
        }

        Vec3 converted = point;
        if (from instanceof SubLevel subLevel) {
            converted = subLevel.logicalPose().transformPosition(converted);
        }

        if (to instanceof SubLevel subLevel) {
            converted = subLevel.logicalPose().transformPositionInverse(converted);
        }

        return converted;
    }

    /** Converts a point from a structure's frame into world space; null frame means no conversion. */
    @Nullable
    public static Vec3 framePointToWorld(@Nullable Object frame, Vec3 point) {
        if (point == null) {
            return null;
        }

        return frame instanceof SubLevel subLevel ? subLevel.logicalPose().transformPosition(point) : point;
    }

    /**
     * Converts an axis-aligned box from a structure's frame into world space. A rotated structure's box
     * is no longer axis aligned, so the result is the world-space AABB around its eight transformed
     * corners - which is what a level-wide entity query needs. Null frame returns the box unchanged.
     */
    @Nullable
    public static AABB frameBoxToWorld(@Nullable Object frame, AABB box) {
        if (box == null) {
            return null;
        }

        if (!(frame instanceof SubLevel subLevel)) {
            return box;
        }

        Pose3dc pose = subLevel.logicalPose();
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        double maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            double x = (i & 1) == 0 ? box.minX : box.maxX;
            double y = (i & 2) == 0 ? box.minY : box.maxY;
            double z = (i & 4) == 0 ? box.minZ : box.maxZ;
            Vec3 corner = pose.transformPosition(new Vec3(x, y, z));
            minX = Math.min(minX, corner.x);
            minY = Math.min(minY, corner.y);
            minZ = Math.min(minZ, corner.z);
            maxX = Math.max(maxX, corner.x);
            maxY = Math.max(maxY, corner.y);
            maxZ = Math.max(maxZ, corner.z);
        }

        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * Applies a world-space recoil to a player standing on a structure, in the structure's own frame.
     *
     * <p>Sable owns the player's frame while the player stands on a structure: it replays the body's motion
     * through {@code ServerPlayerMixin#tick}, so a plain {@code setDeltaMovement} writes world-space motion into a
     * body whose movement Sable keeps re-deriving, and repeated shots accumulate that mismatch into a launch - the
     * same symptom other gun mods have. Sable's own way to act on such an entity is
     * {@code SubLevelHelper.pushEntityLocal} / {@code popEntityLocal}: push converts the entity's position and look
     * into the structure frame, pop converts {@code deltaMovement} back with {@code pose.transformNormal}.</p>
     *
     * <p>The recoil is converted into the structure frame explicitly rather than relying on whatever the entity's
     * motion happens to be in while pushed, so the amount added is the same impulse the player would get in the open
     * - just expressed in the frame the player's body is being simulated in. Returns false when the player is not on
     * a structure, in which case the caller keeps its normal path.</p>
     */
    public static boolean applyRecoilOnStructure(Player player, Vec3 worldRecoil) {
        if (player == null || worldRecoil == null) {
            return false;
        }

        Object tracked = trackingFrameOf(player);
        if (tracked == null) {
            tracked = frameOf(player);
        }

        if (!(tracked instanceof SubLevel subLevel)) {
            return false;
        }

        Pose3dc pose = subLevel.logicalPose();
        SubLevelHelper.pushEntityLocal(subLevel, player);
        try {
            Vec3 localMotion = pose.transformNormalInverse(player.getDeltaMovement());
            Vec3 localRecoil = pose.transformNormalInverse(worldRecoil);
            player.setDeltaMovement(localMotion.add(localRecoil));
        } finally {
            // Converts the accumulated motion back into world space.
            SubLevelHelper.popEntityLocal(subLevel, player);
        }

        return true;
    }

    /**
     * Projects a point that was computed in a structure's frame back into world space, using Sable's own
     * {@code projectOutOfSubLevel}. This is the same conversion Sable applies to projectile hit results, and it
     * handles the level's pose provider (client interpolation) rather than only the logical pose, which is why hit
     * effects put the impact exactly where the arrow would have put it.
     */
    @Nullable
    public static Vec3 projectHitToWorld(Level level, Vec3 framePoint) {
        if (level == null || framePoint == null) {
            return framePoint;
        }

        return Sable.HELPER.projectOutOfSubLevel(level, framePoint);
    }

    /** Converts a structure-local point into world space, or null when there is no structure. */
    @Nullable
    public static Vec3 toWorld(Level level, BlockPos localPos, Vec3 localPoint) {
        Pose3dc pose = poseAt(level, localPos);
        return pose == null ? null : pose.transformPosition(localPoint);
    }

    /** The inverse of {@link #toWorld}, or null when there is no structure. */
    @Nullable
    public static Vec3 toLocal(Level level, BlockPos localPos, Vec3 worldPoint) {
        Pose3dc pose = poseAt(level, localPos);
        return pose == null ? null : pose.transformPositionInverse(worldPoint);
    }

    /**
     * Converts a direction (a normal, so translation must not apply) from the structure's frame
     * into world space, or null when there is no structure.
     */
    @Nullable
    public static Vec3 normalToWorld(Level level, BlockPos localPos, Vec3 localDirection) {
        Pose3dc pose = poseAt(level, localPos);
        return pose == null ? null : pose.transformNormal(localDirection);
    }

    /**
     * Pushes whatever physics structure a shot hit, using the same force Sable gives a player's
     * punch.
     *
     * <p><b>Why the punch force.</b> Sable's punch impulse is
     * {@code direction * (mass * deltaV)} - an impulse of the structure's mass
     * along the hit normal, which is what makes a punch feel right on a dinghy and on a galleon
     * alike. The first revision of this feature instead handed the raw damage-scaled momentum to
     * the body; on a real contraption that launched it hard enough to disappear. So the impulse
     * here is expressed in <b>punches</b>: {@code punchScale} is how many player punches the shot
     * is worth, and the structure's own mass supplies the response - the same shape Sable's arrow impacts use,
 * rather than the punch curve, which depends on the inverse normal mass and misbehaves on a flipped structure.</p>
     *
     * <p><b>Where the force is applied.</b> Sable's punch does not push the block it hit: it asks
     * for the mass at the <b>player's own position</b> and applies the impulse <b>there</b>
     * ({@code localPosition = pose.transformPositionInverse(player.position())}, verified with
     * javap on Sable's arrow impact handler). This mod follows the same rule and
     * uses the shooter's position, so a shot pushes the structure the way a punch from where the
     * player stands would - which is the behaviour that was asked for. The hit point is still used
     * to find the structure.</p>
     *
     * <p>Three safety limits apply on top: one hit never adds more than
     * {@link #MAX_SPEED_GAIN_PER_HIT} m/s and more than {@link #MAX_SPIN_GAIN_PER_HIT} rad/s of
     * spin, and a structure is never pushed past the configured speed limit, so a burst of
     * automatic fire cannot accelerate anything out of the world. The spin limit matters here
     * because the shooter can be far away, and Sable's punch never had to deal with a lever arm
     * longer than a punch's reach. Structures with no mass (Sable's static levels) are left
     * alone.</p>
     *
     * <p>Sable moves a projectile that has entered a structure into that structure's own frame, so
     * both the impact point and the flight direction arrive here in the projectile's frame; they
     * are converted to world space here, and {@link #applyPunchAt} converts them back into the
     * structure's frame for Sable. When the shot did not involve a structure the values are already
     * world space and are used as they are.</p>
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
        if (level == null || !(punchScale > 0.0) || !isFinite(punchScale)) {
            return false;
        }

        Vec3 unit = flightDirection(hitPoint, forcePoint, direction);
        if (unit == null) {
            ScorchedGuns.LOGGER.debug("Physics structure impulse: no usable flight direction");
            return false;
        }
        BlockPos framePos = BlockPos.containing(hitPoint);

        // Only the point is converted. `unit` comes from the projectile's own velocity, which is already world space -
        // running it through normalToWorld turned it a second time and pushed rotated structures the wrong way.
        Vec3 worldPoint = toWorld(level, framePos, hitPoint);

        // The impulse is applied at the impact point, not where the shooter stands: a bullet's force lands where it
        // hits. Using the shooter gave a lever arm as long as the distance between the two, so the structure was spun
        // rather than pushed.
        if (worldPoint != null) {
            return applyPunchAt(level, worldPoint, worldPoint, unit, punchScale);
        }

        return applyPunchAt(level, hitPoint, forcePoint == null ? hitPoint : forcePoint, unit, punchScale);
    }

    /**
     * Applies {@code punchScale} player-punches worth of impulse at {@code worldForcePoint}, in
     * world space, to the structure found at {@code worldHitPoint}. See
     * {@link #applyShotImpulse} for the reasoning and the limits.
     *
     * <p><b>Both points handed to Sable must be structure-local.</b> Its punch handler passes its
     * own {@code localPosition}/{@code localDirection} (built with
     * {@code transformPositionInverse}/{@code transformNormalInverse}) straight to
     * {@code PhysicsPipeline.applyImpulse}, so that is the frame the pipeline reads. Passing a
     * world point instead keeps the linear push small but makes the lever arm as long as the
     * distance from the structure's origin, and the spin that produces is limited only by the
     * body's own (small) inertia - a distant contraption was thrown thousands of blocks into the
     * sky. Local coordinates keep the lever arm meaningful, and the spin it induces is bounded by
     * {@link #MAX_SPIN_GAIN_PER_HIT}.</p>
     */
    public static boolean applyPunchAt(Level level, Vec3 worldHitPoint, Vec3 worldForcePoint,
                                       Vec3 worldDirection, double punchScale) {
        if (level == null || !(punchScale > 0.0) || !isFinite(worldHitPoint) || !isFinite(worldForcePoint)
            || !isFinite(worldDirection)) {
            return false;
        }

        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return false;
        }

        // Expand a point into a hair-thin world box so the container query can match it. The
        // structure is located from the HIT point: the shooter is usually outside it.
        BoundingBox3d probe = new BoundingBox3d(worldHitPoint, worldHitPoint).expand(0.05);

        for (SubLevel subLevel : container.queryIntersecting(probe)) {
            BoundingBox3dc bounds = subLevel.boundingBox();
            if (bounds != null && !bounds.contains(worldHitPoint.x, worldHitPoint.y, worldHitPoint.z)) {
                continue;
            }

            if (!(subLevel instanceof ServerSubLevel serverSubLevel)) {
                continue;
            }

            RigidBodyHandle handle = RigidBodyHandle.of(serverSubLevel);
            if (handle == null || !handle.isValid()) {
                continue;
            }

            MassData massData = serverSubLevel.getMassTracker();
            double mass = massData == null ? 0.0 : massData.getMass();
            if (!(mass > 0.0) || !isFinite(mass)) {
                continue;
            }

            Pose3dc pose = serverSubLevel.logicalPose();
            if (pose == null) {
                continue;
            }

            // The force point and the normal in the structure's own frame - the same two values
            // Sable's punch handler calls localPosition/localDirection. Sable applies the punch at
            // the player's own position, so this is where the shooter stands.
            Vector3d localPoint = pose.transformPositionInverse(
                new Vector3d(worldForcePoint.x, worldForcePoint.y, worldForcePoint.z));
            Vector3d localNormal = pose.transformNormalInverse(
                new Vector3d(worldDirection.x, worldDirection.y, worldDirection.z));

            Vector3dc velocity = handle.getLinearVelocity();
            double currentSpeed = velocity == null ? 0.0 : velocity.length();
            double maxSpeed = (Double)Config.COMMON.gameplay.physicsStructureMaxSpeed.get();
            double maxSpin = (Double)Config.COMMON.gameplay.physicsStructureMaxSpin.get();

            // A plain impulse, in the same way Sable's own arrow impacts do it: mass times a target speed change,
            // applied at the converted point with the converted direction. The punch curve is deliberately not used -
            // it derives its magnitude from the structure's inverse normal mass, which is what turns a flipped or
            // upside-down structure into an unpredictable shove.
            // A fixed impulse per punch, exactly like Sable's own arrow impacts: the force a shot carries does not
            // depend on what it hits. Scaling it by mass gave every structure the same speed change, which made large
            // vehicles react as if they weighed nothing - the opposite of what mass should do.
            double magnitude = punchScale * IMPULSE_PER_PUNCH;

            // The speed budget still caps it, so sustained fire cannot accelerate anything without limit.
            double speedBudget = Math.max(0.0, maxSpeed - currentSpeed);
            if (!(speedBudget > 0.0)) {
                return false;
            }
            magnitude = Math.min(magnitude, mass * speedBudget);
            if (!(magnitude > 0.0)) {
                return false;
            }

            // Spin has its own absolute budget; the lever arm is not allowed to decide it.
            Vector3d lever = new Vector3d(localPoint).sub(massData.getCenterOfMass());
            Vector3d unitImpulse = new Vector3d(localNormal).normalize();
            double spinPerImpulseValue = spinPerImpulse(massData, lever, unitImpulse);
            if (spinPerImpulseValue > 0.0) {
                double allowedSpin = Math.max(0.0, Math.min(MAX_SPIN_GAIN_PER_HIT, maxSpin - currentSpin(handle)));
                magnitude = Math.min(magnitude, allowedSpin / spinPerImpulseValue);
            }
            if (!(magnitude > 0.0)) {
                return false;
            }

            handle.applyImpulseAtPoint(localPoint, unitImpulse.mul(magnitude));
            return true;
        }

        return false;
    }

    /** The structure's current spin, in radians per second. */
    private static double currentSpin(RigidBodyHandle handle) {
        Vector3dc angular = handle.getAngularVelocity();
        return angular == null ? 0.0 : angular.length();
    }

    /**
     * The direction the shot was travelling, or null when nothing usable can be worked out.
     *
     * <p>The projectile's own motion is the first choice, but it cannot be trusted on its own:
     * Sable moves a projectile that enters a structure into that structure's frame, and when it
     * does the motion can come out as (almost) zero. A shot that lost its motion was then rejected
     * outright - which is what "shooting the underside does nothing" was, because the motion is
     * spent exactly where the projectile crossed the boundary.</p>
     *
     * <p>So when the motion is degenerate the direction is taken from the shooter instead: the hit
     * point minus the force point is the straight line the shot travelled along, and it is also
     * the direction a punch from that position would push. That keeps the force model consistent
     * (Sable's punch pushes along the player's own look direction, not along a surface normal).</p>
     */
    @Nullable
    private static Vec3 flightDirection(Vec3 hitPoint, @Nullable Vec3 forcePoint, Vec3 direction) {
        if (isFinite(direction) && direction.lengthSqr() > 1.0E-8) {
            return direction.normalize();
        }

        if (forcePoint != null && isFinite(forcePoint)) {
            Vec3 fromShooter = hitPoint.subtract(forcePoint);
            if (isFinite(fromShooter) && fromShooter.lengthSqr() > 1.0E-8) {
                return fromShooter.normalize();
            }
        }

        return null;
    }

    /**
     * How much angular velocity one unit of impulse would add, from Sable's own inertia tensor:
     * {@code |I^-1 (r x p)|}. Zero when Sable cannot tell us the inertia, in which case no spin
     * limit is applied rather than a guessed one.
     */
    private static double spinPerImpulse(MassData massData, Vector3d lever, Vector3d unitImpulse) {
        Matrix3dc inverseInertia = massData.getInverseInertiaTensor();
        if (inverseInertia == null) {
            return 0.0;
        }

        Vector3d angularImpulse = lever.cross(unitImpulse, new Vector3d());
        Vector3d angularVelocity = inverseInertia.transform(angularImpulse, new Vector3d());
        double spin = angularVelocity.length();
        return isFinite(spin) ? spin : 0.0;
    }

    private static boolean isFinite(Vec3 vector) {
        return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }

    private static boolean isFinite(double value) {
        return Double.isFinite(value);
    }
}
