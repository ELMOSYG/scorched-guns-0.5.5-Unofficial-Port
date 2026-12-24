package top.ribs.scguns.compat.guardvillagers;

import java.util.EnumSet;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import top.ribs.scguns.Config;
import top.ribs.scguns.common.Gun;
import top.ribs.scguns.common.GunBurstPolicy;
import top.ribs.scguns.common.ReloadType;
import top.ribs.scguns.entity.ai.AIType;
import top.ribs.scguns.entity.ai.GunAttackGoal;
import top.ribs.scguns.entity.ai.MobGunFire;
import top.ribs.scguns.init.ModSounds;
import top.ribs.scguns.item.GunItem;
import top.ribs.scguns.util.GunEnchantmentHelper;
import top.ribs.scguns.util.NbtHelper;
import top.ribs.scguns.util.GunAmmo;
import net.minecraft.sounds.SoundSource;

/**
 * The gun AI a Guard Villagers guard uses (HANDOFF sections 82.9, 82.15).
 *
 * <h2>Why guards get their own AI after all</h2>
 *
 * <p>Sections 82.7 to 82.9 gave guards the mod's own raider AI ({@link GunAttackGoal}) and stripped its goal
 * flags, because reserving MOVE|LOOK while a guard had a target silently stopped Guard Villagers' patrol,
 * return-to-village, door and stroll goals. That fixed the takeover, and produced a different complaint the
 * player named exactly: that AI is <b>not smart</b>. It is not stupid code - it is a goal that is not
 * allowed to move. It calls the navigation to approach the gun's range and to back out of melee, but with no
 * flags to hold, Guard Villagers' own goals share that navigation and win it, so the guard drifts, fires
 * from wherever it happens to be, and reads as a mob that does not know how to fight.</p>
 *
 * <p>A combat AI that positions itself therefore has to own movement, which is exactly how vanilla's own
 * goals work - {@code MeleeAttackGoal}, which Guard Villagers' melee goal extends, reserves MOVE and LOOK
 * too. This goal is ported from the standalone 1.21.1 guard compat the player pointed at, which is the
 * "intelligent" behaviour: hold the gun's range, back out of melee, do not fire until the target has been
 * visible for a moment, step aside when an ally is in the line of fire, and reload when the magazine runs
 * dry. Those flags are only held while this goal is running, i.e. while the guard has a target and a gun;
 * the guard's patrol, village, door and stroll goals resume the moment it stops.</p>
 *
 * <h2>What is deliberately NOT ported from that version</h2>
 *
 * <ul>
 *   <li><b>Its firing.</b> The reference ticks every projectile it spawns ({@code projectile.tick()} in the
 *       spawn loop) - that is the section 82.11 shotgun stutter - and computes its cadence as
 *       {@code rate / 50}, which is the section 82.6 "wrong fire rate" bug (a 0.20.1 millisecond value read
 *       as ticks). Every shot here goes through {@link MobGunFire}, the one pipeline the player's own path,
 *       raiders and the maid compat share: rate chain after enchantments and attachments, the ammo rules
 *       (including Reclaimed ghost rounds), the silenced/enchanted fire sound and the casing.</li>
 *   <li><b>Its own ammo handling.</b> The reference drops a round by hand and clears the loaded projectile;
 *       {@link MobGunFire} spends ammo exactly as the player's path does.</li>
 *   <li><b>Its friendly-fire test.</b> The reference hardcodes villagers and iron golems. This uses
 *       {@code GuardVillagersCompat.isFriendlyShot}, the same ally rule that gates the projectiles and the
 *       damage events (section 82), so "do not shoot through an ally" and "an ally is not hurt" cannot
 *       disagree.</li>
 *   <li><b>Its fixed 15 block fighting distance.</b> This reads the gun's own {@code idealAttackRange}, so a
 *       shotgun and a marksman rifle are not used from the same distance.</li>
 * </ul>
 *
 * <p>It names no Guard Villagers class either, like every other file in this package: the mixins reach the
 * guard; this goal only needs a {@code PathfinderMob}.</p>
 */
public class GuardGunAttackGoal<T extends PathfinderMob> extends Goal {
   /**
    * Inside this distance the guard backs out of melee instead of standing in it. The number and the speed below are
    * vanilla piglin values: {@code PiglinAi} registers {@code BackUpIfTooClose.create(5, 0.75F)}, so a crossbow
    * piglin backs off within five blocks at a 0.75 strafe, which is the behaviour a gun-armed guard wants most.
    */
   private static final double RETREAT_RANGE = 5.0;
   private static final double RETREAT_RANGE_SQR = RETREAT_RANGE * RETREAT_RANGE;
   /** Vanilla piglin's {@code BackUpIfTooClose} strafe speed. */
   private static final float RETREAT_STRAFE_SPEED = 0.75F;

   /** How far ahead an ally is looked for before a shot is taken. */
   private static final double ALLY_CHECK_REACH = 6.0;

   /**
    * How fast the guard closes in - Guard Villagers' own pace, not the mob's full attribute speed.
    *
    * <p>{@code Guard$GuardMeleeGoal} walks a guard at 0.6 of its movement speed attribute, so an armed guard
    * charging at 1.0 (the full attribute, which is what the ported AI asked for) crossed the village at
    * nearly twice the pace of the same guard holding a sword - the player's "an armed guard moves too fast"
    * (HANDOFF section 82.19). Same number, same gait.</p>
    */
   private static final double APPROACH_SPEED = 0.6;

   /** Backing off and stepping aside use Guard Villagers' other walk constant. */
   private static final double RETREAT_SPEED = 0.65;

   /** The target has to be visible this many ticks before the guard shoots, as the reference requires. */
   private static final int AIM_GATE = 5;
   /** How long a guard waits after finding an ally in its line of fire before trying again. */
   private static final int BLOCKED_RETRY_TICKS = 10;
   /** Anti-zero floor only: the gun supplies the real duration, this just stops a 0-tick reload existing. */
   private static final int MIN_RELOAD_TICKS = 4;
   /** Upper bound on a persisted reload timer, so a stale tag can never wedge the goal. */
   private static final int MAX_RELOAD_TICKS = 600;

   // The reload lives on the entity, not in this goal object. A goal is thrown away and rebuilt whenever the guard
   // re-acquires a target or the weapon is reassessed, and start() used to zero the timer - so a guard whose reload
   // takes longer than the gap between rebuilds never finished reloading at all.
   private static final String TAG_RELOADING = "ScgunsGuardReloading";
   private static final String TAG_RELOAD_TICKS = "ScgunsGuardReloadTicks";
   private static final String TAG_SHOTS = "ScgunsGuardShots";
   // Reload state written by an older build cannot be trusted: a save can carry Reloading=true with a timer
   // nothing ever decrements, or a timer from before the value meant what it means now, and the guard then stands
   // there reloading forever. Stamping the format lets a guard in an existing world discard the stale state and
   // start clean instead of having to be killed.
   private static final String TAG_RELOAD_STAMP = "ScgunsGuardReloadVersion";
   private static final int RELOAD_STATE_VERSION = 3;

   private final T guard;
   private final float accuracyModifier;
   private final double attackRadiusSqr;
   /** Where the guard stops firing and walks closer instead; capped by the config. */
   /** How many monsters near a candidate position make it unacceptable. */
   private static final int CROWD_LIMIT = 3;
   /** Score penalty per monster around a candidate, so emptier spots win ties. */
   private static final double CROWD_PENALTY = 20.0;

   private final double fireRangeSqr;
   private final int aimTicks;

   private int seeTime;
   /** Ticks left before the guard tries a blocked shot again; stops the per-tick shuffle. */
   /** Timestamp of the last attack this guard reacted to, so one hit does not re-target every tick. */
   private int lastRetaliateStamp;

   private int blockedTicks;
   /** True while this goal owns the crouch pose, so it never leaves a guard crouched. */
   private boolean posedCrouch;
   /** Shots fired since the last reload. Drives the magazine directly instead of trusting the gun's NBT. */
   private int shotsSinceReload;
   private int timeUntilShoot;
   /** Shots left in the current burst; 0 means the next shot starts a new burst. */
   private int burstRemaining;
   private LivingEntity lastBurstTarget;
   private boolean reloading;
   private int reloadTick;

   public GuardGunAttackGoal(T guard, ItemStack gunStack, int difficulty, float accuracy) {
      this.guard = guard;
      this.accuracyModifier = accuracy;
      // The guard fights at this gun's range rather than at a fixed distance: a shotgun's ideal range is a
      // few blocks and a marksman rifle's is far more, and the reference's flat 15 blocks made every guard
      // fight like it was holding the same weapon.
      double idealRange = 15.0;
      if (gunStack.getItem() instanceof GunItem gunItem) {
         Gun gun = gunItem.getModifiedGun(gunStack);
         if (gun != null) {
            idealRange = Math.max(RETREAT_RANGE + 1.0, gun.getIdealAttackRange());
         }
      }

      this.attackRadiusSqr = idealRange * idealRange;
      // Positioning only ever said "stop walking here"; nothing stopped the guard firing from fifty blocks away
      // while it was still closing in. This is that missing gate, capped so a pack can shorten the range.
      this.fireRangeSqr = Math.pow(
         Math.min(idealRange, (Double)top.ribs.scguns.Config.COMMON.compat.guardGunMaxRange.get()), 2.0
      );
      // A tougher guard needs less time on target before its first shot (1..4 from the config data).
      this.aimTicks = (int)Mth.clamp(9 - difficulty, AIM_GATE, 8);
      // Positioning is this goal's job while it runs - see the class documentation.
      this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
   }

   @Override
   public boolean canUse() {
      LivingEntity target = this.guard.getTarget();
      if (target == null || !target.isAlive()) {
         return false;
      }

      return this.guard.getMainHandItem().getItem() instanceof GunItem
         && !MobGunFire.isOsborneRound(this.guard.getMainHandItem());
   }

   @Override
   public boolean canContinueToUse() {
      return this.canUse() || (this.guard.getTarget() != null && !this.guard.getNavigation().isDone());
   }

   @Override
   public void start() {
      this.guard.setAggressive(true);
      this.seeTime = 0;
      this.blockedTicks = 0;
      this.timeUntilShoot = this.aimTicks;
      this.burstRemaining = 0;
      this.lastBurstTarget = null;
      // Adopt any reload that was already in progress rather than restarting it from zero - unless the state was
      // written by an older build, in which case it is dropped and a stamp records the format that is now in use.
      CompoundTag data = this.guard.getPersistentData();

      if (data.getInt(TAG_RELOAD_STAMP) != RELOAD_STATE_VERSION) {
         this.reloading = false;
         this.reloadTick = 0;
         this.shotsSinceReload = 0;
         data.putBoolean(TAG_RELOADING, false);
         data.putInt(TAG_RELOAD_TICKS, 0);
         data.putInt(TAG_SHOTS, 0);
         data.putInt(TAG_RELOAD_STAMP, RELOAD_STATE_VERSION);
      } else {
         this.reloading = data.getBoolean(TAG_RELOADING);
         this.reloadTick = Mth.clamp(data.getInt(TAG_RELOAD_TICKS), 0, MAX_RELOAD_TICKS);
         this.shotsSinceReload = Math.max(0, data.getInt(TAG_SHOTS));
      }
   }

   @Override
   public void stop() {
      this.guard.setAggressive(false);
      this.seeTime = 0;
      this.reloading = false;
      this.reloadTick = 0;
      this.burstRemaining = 0;
      this.lastBurstTarget = null;
      this.guard.getNavigation().stop();
      this.updateAimPose(false);
      if (this.guard.isUsingItem()) {
         this.guard.stopUsingItem();
      }
   }

   @Override
   public boolean requiresUpdateEveryTick() {
      return true;
   }

   @Override
   public void tick() {
      this.retaliateAgainstAttacker();

      LivingEntity target = this.guard.getTarget();
      if (target == null) {
         return;
      }
      if (target != this.lastBurstTarget) {
         this.lastBurstTarget = target;
         this.burstRemaining = 0;
      }

      ItemStack heldItem = this.guard.getMainHandItem();
      if (!(heldItem.getItem() instanceof GunItem gunItem)) {
         return;
      }

      Gun gun = gunItem.getModifiedGun(heldItem);
      if (gun == null) {
         return;
      }

      double distanceSqr = this.guard.distanceToSqr(target);
      boolean canSee = this.guard.getSensing().hasLineOfSight(target);
      if (canSee != this.seeTime > 0) {
         this.seeTime = 0;
      }

      this.seeTime += canSee ? 1 : -1;
      this.guard.getLookControl().setLookAt(target, 30.0F, 30.0F);

      if (this.isMagazineEmpty(heldItem, gun)) {
         // Do NOT set `reloading` here: reload() does that itself, and setting it first made the method skip the
         // branch that initialises reloadTick, so reloadTick stayed 0 and the magazine refilled on the very next
         // tick - a zero-tick reload, which read as a guard that never stops firing.
         this.reload(gun);
         this.updateAimPose(false);
         // Reloading is a timer, not an action that pins the guard down: keep the same positioning the rest of the
         // goal uses, so a guard caught in melee backs away (strafe-backwards, still facing the target) while the
         // magazine refills instead of standing there until it is done. Nothing here can fire - tryToFire is not
         // reached on this branch.
         this.position(target, distanceSqr, canSee);
         return;
      }

      this.updateAimPose(canSee && distanceSqr <= this.fireRangeSqr);
      this.position(target, distanceSqr, canSee);
      this.tryToFire(target, heldItem, gun, distanceSqr, canSee);
   }

   /** Back out of melee, hold the gun's range, or close in - the reference's positioning, kept as it was. */
   private void position(LivingEntity target, double distanceSqr, boolean canSee) {
      // Guard Villagers' RaiseShieldGoal puts a shield in the offhand and starts using it, which slows the guard and
      // competes for navigation. Its goal owns the movement while the shield is up, so attempting to retreat here
      // just lost the race and left the guard standing against the enemy it was supposed to back away from. While
      // the shield is up this goal holds position and keeps shooting: a shield in front is worth staying for.
      if (this.guard.isUsingItem()) {
         // A shield is worth holding, but it must not pin the guard in melee while the magazine is being swapped:
         // back away with the shield still up, which is what the shield is there for.
         if (this.reloading && distanceSqr < RETREAT_RANGE_SQR) {
            this.guard.getLookControl().setLookAt(target, 30.0F, 30.0F);
            this.guard.getNavigation().stop();
            this.guard.getMoveControl().strafe(-RETREAT_STRAFE_SPEED, 0.0F);
            this.guard.setYRot(net.minecraft.util.Mth.rotateIfNecessary(this.guard.getYRot(), this.guard.yHeadRot, 0.0F));
            return;
         }

         if (distanceSqr > this.fireRangeSqr) {
            // Out of range: lower the shield and close in. A raised shield halves the approach for no benefit when
            // the target cannot be shot yet, and a guard that kept it up used to simply stand there. Guard
            // Villagers' own RaiseShieldGoal puts it back up by itself once this branch stops firing - which is
            // exactly when the guard is back inside its firing range.
            if (this.guard.isUsingItem()) {
               this.guard.stopUsingItem();
            }

            this.guard.getNavigation().moveTo(target, moveSpeed(APPROACH_SPEED));
         } else {
            this.guard.getNavigation().stop();
         }

         return;
      }

      if (distanceSqr < RETREAT_RANGE_SQR) {
         if (canSee) {
            // Exactly how a crossbow piglin backs off (PiglinAi -> BackUpIfTooClose.create(5, 0.75F)): strafe
            // backwards and snap the body yaw to the head yaw, so it keeps facing - and with a gun, keeps
            // shooting - the target while it retreats. The old code navigated to a random spot away from the
            // target, which turned the guard around and stopped it firing for the whole retreat.
            this.guard.getLookControl().setLookAt(target, 30.0F, 30.0F);
            // A path left over from an earlier approach fights the strafe; the piglin behaviour never has one.
            this.guard.getNavigation().stop();
            this.guard.getMoveControl().strafe(-RETREAT_STRAFE_SPEED, 0.0F);
            this.guard.setYRot(net.minecraft.util.Mth.rotateIfNecessary(this.guard.getYRot(), this.guard.yHeadRot, 0.0F));
            return;
         }

         // No line of sight: the piglin behaviour does not fire at all, but a guard should still break away
         // from melee, so fall back to walking to a walkable spot away from the target.
         if (this.guard.getNavigation().isDone()) {
            Vec3 away = LandRandomPos.getPosAway(this.guard, 10, 7, target.position());
            if (away != null) {
               this.guard.getNavigation().moveTo(away.x, away.y, away.z, moveSpeed(RETREAT_SPEED));
            }
         }

         return;
      }

      if (distanceSqr < this.attackRadiusSqr && canSee && this.seeTime >= AIM_GATE) {
         this.guard.getNavigation().stop();
      } else {
         this.guard.getNavigation().moveTo(target, moveSpeed(APPROACH_SPEED));
      }
   }

   private void tryToFire(LivingEntity target, ItemStack heldItem, Gun gun, double distanceSqr, boolean canSee) {
      if (this.timeUntilShoot > 0) {
         this.timeUntilShoot--;
      }

      // Retreat no longer stops the guard firing: a crossbow piglin backs away with the crossbow still up and
      // keeps shooting, and a guard with a gun should do the same. Everything else (line of sight, time on
      // target, the gun's own range and cadence) still gates the shot.
      if (!canSee || this.seeTime < AIM_GATE || this.timeUntilShoot > 0) {
         return;
      }

      if (distanceSqr > this.fireRangeSqr) {
         // Too far to be worth a shot: keep closing. Without this the guard fired at anything it could see.
         return;
      }

      if (this.blockedTicks > 0) {
         this.blockedTicks--;
         return;
      }

      if (this.allyInLineOfFire(target)) {
         // An ally is in the way: look for a spot with a clear shot before settling for a sidestep. The cooldown
         // matters - re-testing every tick made the guard shuffle in place instead of walking to a clear angle,
         // which read as a broken sidestep.
         if (!this.seekFiringPosition(target)) {
            this.stepAside(target);
         }
         this.blockedTicks = BLOCKED_RETRY_TICKS;
         return;
      }

      if (MobGunFire.fire(this.guard, target, heldItem, this.accuracyModifier)) {
         this.shotsSinceReload++;
         this.guard.getPersistentData().putInt(TAG_SHOTS, this.shotsSinceReload);
         int interval = MobGunFire.fireInterval(heldItem, gun);
         if (this.burstRemaining <= 0) {
            this.burstRemaining = GunBurstPolicy.nextBurstSize(gun, this.guard.getRandom());
         }
         this.burstRemaining--;
         if (this.burstRemaining <= 0) {
            this.burstRemaining = 0;
            // Count the burst pause from AFTER this shot's normal cooldown, not concurrently with it.
            interval += GunBurstPolicy.pauseAfterBurst(gun, this.guard.getRandom());
         }
         this.timeUntilShoot = interval;
      } else {
         this.timeUntilShoot = AIM_GATE;
      }
   }

   /**
    * Crouches while the guard is lining up a shot, and only while this goal is the thing that posed it.
    *
    * <p>Guards have no gun-holding animation: applying the player's arm pose to a mob leaves the hands doing one
    * thing and the body another, which looked worse than no animation at all (tested). The crouch, though, is a
    * pose the vanilla model already knows how to draw, so a guard that is aiming reads as aiming without touching
    * a single animation curve. The hitbox is unchanged - {@code getDimensions} only shrinks for players.</p>
    */
   private void updateAimPose(boolean aiming) {
      boolean crouchForReload = this.reloading
         && ((Boolean)top.ribs.scguns.Config.COMMON.compat.guardGunCrouchWhenReloading.get()).booleanValue();
      boolean crouchForAim = aiming
         && ((Boolean)top.ribs.scguns.Config.COMMON.compat.guardGunCrouchWhenShooting.get()).booleanValue();
      boolean wanted = (crouchForReload || crouchForAim)
         && !this.guard.isInWater()
         && !this.guard.isPassenger()
         && !this.guard.isSleeping();

      if (wanted) {
         if (this.guard.getPose() != Pose.CROUCHING) {
            this.guard.setPose(Pose.CROUCHING);
         }

         this.posedCrouch = true;
         return;
      }

      if (this.posedCrouch) {
         this.posedCrouch = false;
         if (this.guard.getPose() == Pose.CROUCHING) {
            this.guard.setPose(Pose.STANDING);
         }
      }
   }

   /**
    * Walks the guard to a spot it can actually shoot from.
    *
    * <p>The reference implementation only decides between standing still, walking at the target and backing off;
    * recovery from a blocked or obstructed shot is left to a random sidestep. This samples a handful of positions
    * around the guard and keeps the best one that satisfies all three conditions that matter: inside the gun's
    * firing range, with a clear line of sight to the target, and with no ally on that new line of fire.</p>
    *
    * @return whether navigation was sent to a new position
    */
   private boolean seekFiringPosition(LivingEntity target) {
      Vec3 best = null;
      double bestScore = Double.MAX_VALUE;

      for (int attempt = 0; attempt < 8; attempt++) {
         Vec3 candidate = LandRandomPos.getPos(this.guard, 8, 4);

         if (candidate == null) {
            continue;
         }

         double distanceSqr = candidate.distanceToSqr(target.position());
         if (distanceSqr < RETREAT_RANGE_SQR || distanceSqr > this.fireRangeSqr) {
            continue;
         }

         Vec3 from = new Vec3(candidate.x, candidate.y + this.guard.getEyeHeight(), candidate.z);
         if (!this.clearsTerrain(from, target)) {
            continue;
         }

         if (this.allyBlocks(from, target)) {
            continue;
         }

         // A position can clear every earlier test and still sit in the middle of a pack, which is how a guard ended
         // up walking into a group of monsters and being beaten down. Crowded spots are rejected outright and the
         // survivors are penalised by how crowded they are.
         int crowd = this.crowdAt(candidate);

         if (crowd >= CROWD_LIMIT) {
            continue;
         }

         // Prefer the position closest to the gun's own ideal distance rather than the closest to the target.
         double score = Math.abs(distanceSqr - this.attackRadiusSqr) + crowd * CROWD_PENALTY;
         if (score < bestScore) {
            bestScore = score;
            best = candidate;
         }
      }

      if (best == null) {
         return false;
      }

      return this.guard.getNavigation().moveTo(best.x, best.y, best.z, moveSpeed(APPROACH_SPEED));
   }

   /** Whether a shot from {@code from} reaches the target without a block in the way. */
   private boolean clearsTerrain(Vec3 from, LivingEntity target) {
      Vec3 to = target.getBoundingBox().getCenter();
      HitResult hit = this.guard.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.guard));
      return hit.getType() == HitResult.Type.MISS;
   }

   /** Whether a shot from {@code from} would pass through an ally before reaching the target. */
   private boolean allyBlocks(Vec3 from, LivingEntity target) {
      Vec3 to = target.getBoundingBox().getCenter();
      EntityHitResult hit = ProjectileUtil.getEntityHitResult(
         this.guard.level(),
         this.guard,
         from,
         to,
         new AABB(from, to).inflate(1.0),
         entity -> entity != this.guard && entity != target && entity instanceof LivingEntity
      );
      return hit != null && GuardVillagersCompat.isFriendlyShot(this.guard, hit.getEntity());
   }

   /**
    * Whether an ally is standing in the firing line.
    *
    * <p>The first version sampled a box six blocks in front of the guard. A shot travels far further than that,
    * so a villager ten or fifteen blocks away, dead in the line of fire, was never sampled and the guard fired
    * straight through it. This walks the actual shot instead: the first living entity between the guard's eyes
    * and the target decides.</p>
    *
    * <p>Guard Villagers' own ranged goal only ever reasons about the mob it is aiming at - its musket path
    * ({@code ModCompat.shootGun}) fires along the look vector without testing what is in the way - so there is no
    * reference implementation to copy here. Being stricter than the reference is the point.</p>
    */
   private boolean allyInLineOfFire(LivingEntity target) {
      if (!((Boolean)top.ribs.scguns.Config.COMMON.compat.guardFriendlyFire.get()).booleanValue()) {
         return false;
      }

      Vec3 from = this.guard.getEyePosition();
      Vec3 to = target.getBoundingBox().getCenter();
      EntityHitResult hit = ProjectileUtil.getEntityHitResult(
         this.guard.level(),
         this.guard,
         from,
         to,
         this.guard.getBoundingBox().expandTowards(to.subtract(from)).inflate(1.0),
         entity -> entity != this.guard && entity != target && entity instanceof LivingEntity
      );
      if (hit == null || !GuardVillagersCompat.isFriendlyShot(this.guard, hit.getEntity())) {
         return false;
      }

      // The reference also requires the ally to sit within an angle of the shot, and exposes that as a config
      // cosine. The ray already proves the ally is on the line, so this only has to honour a tighter setting.
      Vec3 toAlly = hit.getEntity().position().subtract(this.guard.position()).normalize();
      double alignment = toAlly.dot(this.guard.getViewVector(1.0F));
      return alignment >= (Double)top.ribs.scguns.Config.COMMON.compat.guardFriendlyFireCheckValue.get();
   }

   private void stepAside(LivingEntity target) {
      Vec3 aside = LandRandomPos.getPosAway(this.guard, 8, 6, target.position());
      if (aside != null) {
         this.guard.getNavigation().moveTo(aside.x, aside.y, aside.z, moveSpeed(RETREAT_SPEED));
      }

      this.timeUntilShoot = Math.max(this.timeUntilShoot, 10);
   }

   /**
    * Whether the magazine is spent.
    *
    * <p>This counts shots instead of trusting {@code AmmoCount} on the stack. A gun handed out by an equipment loot
    * table - which is how a guard gets its gun now - carries no custom data at all, so the stack reported zero
    * rounds, and any write to it could be lost depending on which copy the mob's hand held. Counting here makes the
    * cycle deterministic: fire {@code maxAmmo} shots, reload, repeat. The stack is still topped up on reload so a
    * player who takes the gun sees a sensible magazine.</p>
    */
   private boolean isMagazineEmpty(ItemStack heldItem, Gun gun) {
      // Either signal means the magazine is spent. The stack is authoritative when it carries an ammo count, and a
      // gun handed out by an equipment loot table carries none at all - which reads as zero rounds, so it has to
      // count as empty or the guard would stand there with an empty gun that never reloads: the fire path refuses
      // to shoot with no ammo, and this test said the magazine was fine.
      if (GunAttackGoal.getAmmoCount(heldItem) <= 0) {
         return true;
      }

      return this.shotsSinceReload >= this.magazineCapacity(gun);
   }

   /**
    * How many shots the gun holds before it has to be reloaded.
    *
    * <p>{@code SINGLE_ITEM} is not "one shot per round": the player's own reload path for that type consumes one
    * reload item (a cell, a cartridge) and writes the gun's whole {@code maxAmmo} into the magazine - see
    * {@code ReloadTracker#reloadItem}. Treating it as capacity one made a guard fire a single shot from a 15 or 150
    * round gun and then start a full reload, over and over. Every type therefore uses {@code maxAmmo}, with a zero or
    * missing value treated as one instead of producing a gun that reloads forever without ever finishing.</p>
    */
   private int magazineCapacity(Gun gun) {
      return Math.max(1, gun.getReloads().getMaxAmmo());
   }

   /** Guard Villagers' own pace for this action, scaled by the config multiplier (HANDOFF section 82.19). */
   private static double moveSpeed(double base) {
      return base * (Double)Config.COMMON.compat.guardGunMoveSpeed.get();
   }

   /**
    * Reloads like every other gunner (HANDOFF sections 81, 82.9): the magazine is filled to the gun's
    * capacity after the gun's own reload timer, with the mod's reload and cock sounds. A guard that could
    * not reload would fire once and then stand there, which is the complaint section 81 came from.
    */
   private void reload(Gun gun) {
      if (!this.reloading) {
         this.reloading = true;
         // The gun's own reload time, exactly as a player would experience it: getRealReloadSpeed picks the
         // magazine path or the per-round path from the reload type, applies Quick Hands and the attachments that
         // change reload speed, and floors the result the same way. Using the raw reloadTimer ignored all of that.
         int reloadTicks;

         try {
            reloadTicks = GunEnchantmentHelper.getRealReloadSpeed(this.guard.getMainHandItem());
         } catch (Throwable broken) {
            // An addon gun with incomplete data: fall back to its raw timer rather than not reloading at all.
            reloadTicks = gun.getReloads().getReloadTimer();
         }

         this.reloadTick = Math.max(reloadTicks, MIN_RELOAD_TICKS);
         CompoundTag persist = this.guard.getPersistentData();
         persist.putBoolean(TAG_RELOADING, true);
         persist.putInt(TAG_RELOAD_TICKS, this.reloadTick);
         persist.putInt(TAG_RELOAD_STAMP, RELOAD_STATE_VERSION);
         this.guard
            .level()
            .playSound(
               null,
               this.guard.getX(),
               this.guard.getY(),
               this.guard.getZ(),
               ModSounds.ITEM_PISTOL_RELOAD.get(),
               SoundSource.HOSTILE,
               1.0F,
               1.0F
            );
         return;
      }

      if (this.reloadTick > 0) {
         // No navigation stop here any more: position() now decides where the guard stands during a reload, and
         // cancelling the path every tick would make it re-path each tick and go nowhere.
         this.reloadTick--;
         this.guard.getPersistentData().putInt(TAG_RELOAD_TICKS, this.reloadTick);
         return;
      }

      GunAmmo.setOrCreate(this.guard.getMainHandItem(), gun.getReloads().getMaxAmmo());
      this.shotsSinceReload = 0;
      CompoundTag done = this.guard.getPersistentData();
      done.putBoolean(TAG_RELOADING, false);
      done.putInt(TAG_RELOAD_TICKS, 0);
      done.putInt(TAG_SHOTS, 0);
      this.guard
         .level()
         .playSound(
            null,
            this.guard.getX(),
            this.guard.getY(),
            this.guard.getZ(),
            ModSounds.ITEM_PISTOL_COCK.get(),
            SoundSource.HOSTILE,
            1.0F,
            1.0F
         );
      this.reloading = false;
   }

   /**
    * Turns the guard on whoever just hit it.
    *
    * <p>A separate target-selector goal only ever ran once, because the goal selector keeps a single goal per flag
    * active - Guard Villagers' own target goals then took the flag back. Doing the check here instead runs every tick
    * the goal is active, which is what a guard that is being shot at needs.</p>
    */
   private void retaliateAgainstAttacker() {
      net.minecraft.world.entity.LivingEntity attacker = this.guard.getLastHurtByMob();

      if (attacker == null || attacker == this.guard || !attacker.isAlive()) {
         return;
      }

      int stamp = this.guard.getLastHurtByMobTimestamp();

      if (stamp == this.lastRetaliateStamp) {
         return;
      }

      if (attacker instanceof net.minecraft.world.entity.player.Player player
         && (player.isCreative() || player.isSpectator())) {
         return;
      }

      if (GuardVillagersCompat.isFriendlyShot(this.guard, attacker)) {
         return;
      }

      this.lastRetaliateStamp = stamp;
      this.guard.setTarget(attacker);
   }

   /**
    * Counts monsters standing within four blocks of a position.
    *
    * <p>A guard that keeps its distance from its target but stands inside a pack is still going to be surrounded, so
    * range alone is not enough when picking a firing position.</p>
    */
   private int crowdAt(Vec3 position) {
      return this.guard.level().getEntitiesOfClass(
         net.minecraft.world.entity.LivingEntity.class,
         new net.minecraft.world.phys.AABB(position.x - 4.0, position.y - 3.0, position.z - 4.0,
                                          position.x + 4.0, position.y + 3.0, position.z + 4.0),
         entity -> entity != this.guard && entity.isAlive() && entity instanceof net.minecraft.world.entity.monster.Monster
      ).size();
   }
}
