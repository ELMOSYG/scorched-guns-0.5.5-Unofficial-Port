package top.ribs.scguns.client.render.pose;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AnimationUtils;
import net.minecraft.util.Mth;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import top.ribs.scguns.client.handler.AimingHandler;
import top.ribs.scguns.common.Gun;
import top.ribs.scguns.common.GripType;
import top.ribs.scguns.common.pose.ScgunsArmPoseEnumParameters;
import top.ribs.scguns.item.GunItem;

/**
 * The mod's own held-gun arm poses, registered as extensions of vanilla's {@link HumanoidModel.ArmPose}.
 *
 * <p>This is the same mechanism Iron's Arms 'n Artifice uses: vanilla's enum is marked {@code IExtensibleEnum},
 * and {@code META-INF/enumextensions.json} adds new constants whose constructor takes an
 * {@link IArmPoseTransformer}. Vanilla then calls {@link HumanoidModel.ArmPose#applyTransform} for us, so the pose
 * is applied from a supported hook instead of a {@code setupAnim} mixin that steals the arm angles from every
 * other animation mod.</p>
 *
 * <p>Why three constants rather than one: the poses differ by grip, and a mod that reads {@code getArmPose()}
 * (Better Combat, a model pack, an animation framework) can then tell a pistol from a rifle without inspecting
 * item data.</p>
 */
public final class SCGunsArmPoses {
    /** The extended pose that fits this gun, for {@code IClientItemExtensions#getArmPose}. */
    private SCGunsArmPoses() {
    }

    /** The extended pose that fits this gun, for {@code IClientItemExtensions#getArmPose}. */
    public static HumanoidModel.ArmPose poseFor(ItemStack stack) {
        GripType grip = gripOf(stack);
        if (grip == GripType.ONE_HANDED || grip == GripType.ONE_HANDED_2) {
            return poseOrDefault(ScgunsArmPoseEnumParameters.PROXY_PISTOL);
        }

        if (grip == GripType.BAZOOKA) {
            return poseOrDefault(ScgunsArmPoseEnumParameters.PROXY_BAZOOKA);
        }

        if (grip == GripType.MINI_GUN
            || grip == GripType.MINI_GUN_2
            || grip == GripType.MINI_GUN_3
            || grip == GripType.MINI_GUN_4
            || grip == GripType.MINI_GUN_5) {
            return poseOrDefault(ScgunsArmPoseEnumParameters.PROXY_MINIGUN);
        }

        // Rifles, shotguns and SMGs keep the mod's own two-handed pose. Vanilla's crossbow hold was tried here and
        // read wrong next to the rest of the animation set, so the transform below is what applies.
        return poseOrDefault(ScgunsArmPoseEnumParameters.PROXY_RIFLE);
    }

    @Nullable

    /**
     * Reads an extended pose, falling back to vanilla's crossbow hold when the extension is not there (for
     * instance while the enum transformer is still being diagnosed). A null ArmPose silently means "hold it like
     * any other item", which is exactly the symptom this fallback avoids.
     */
    /**
     * Applies vanilla's crossbow hold by hand. Players get it from {@code PlayerRenderer}, which is the only place
     * NeoForge consults {@code IClientItemExtensions#getArmPose}; a mob's arm pose is never resolved from the item,
     * so the same two calls have to be made here.
     */
    public static void applyCrossbowHold(HumanoidModel<?> model, LivingEntity entity) {
        if (!(entity.getMainHandItem().getItem() instanceof GunItem)) {
            return;
        }

        boolean rightHanded = entity.getMainArm() == HumanoidArm.RIGHT;
        AnimationUtils.animateCrossbowHold(model.rightArm, model.leftArm, model.head, rightHanded);
    }

    private static HumanoidModel.ArmPose poseOrDefault(EnumProxy<HumanoidModel.ArmPose> proxy) {
        ArmPose pose;
        try {
            pose = proxy.getValue();
        } catch (RuntimeException broken) {
            pose = null;
        }

        return pose != null ? pose : HumanoidModel.ArmPose.CROSSBOW_HOLD;
    }


    /**
     * Applies the extended pose to a humanoid model when the held gun reports one of ours.
     *
     * <p>NeoForge exposes the transformer through {@code ArmPose#applyTransform} but nothing calls it for a
     * custom constant - the mod has to do that itself, which is also what Iron's Artifice does. Running it from
     * the two {@code setupAnim} hooks (mobs and players) means the pose is written as absolute arm angles at the
     * end of vanilla's pass, so the walking arm swing vanilla applied earlier is replaced rather than added to.</p>
     */
    public static boolean applyIfExtended(HumanoidModel<?> model, LivingEntity entity) {
        if (entity == null) {
            return false;
        }

        ItemStack held = entity.getMainHandItem();
        if (!(held.getItem() instanceof GunItem)) {
            return false;
        }

        HumanoidModel.ArmPose pose;
        try {
            pose = net.neoforged.neoforge.client.extensions.common.IClientItemExtensions.of(held)
                .getArmPose(entity, InteractionHand.MAIN_HAND, held);
        } catch (RuntimeException broken) {
            return false;
        }

        if (pose == null || (pose != poseOrDefault(ScgunsArmPoseEnumParameters.PROXY_PISTOL)
            && pose != poseOrDefault(ScgunsArmPoseEnumParameters.PROXY_RIFLE)
            && pose != poseOrDefault(ScgunsArmPoseEnumParameters.PROXY_MINIGUN)
            && pose != poseOrDefault(ScgunsArmPoseEnumParameters.PROXY_BAZOOKA))) {
            return false;
        }

        HumanoidArm arm = entity.getMainArm();
        try {
            applyTyped(pose, model, entity, arm);
            return true;
        } catch (RuntimeException broken) {
            // A broken pose must never take the renderer down; leaving vanilla's arm angles is a fine fallback.
            return false;
        }
    }

    private static GripType gripOf(ItemStack stack) {
        if (stack.getItem() instanceof GunItem gunItem) {
            Gun gun = gunItem.getModifiedGun(stack);
            if (gun != null && gun.getGeneral() != null) {
                return gun.getGeneral().getGripType(stack);
            }
        }

        return null;
    }

    public static void transformPistol(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        applyHeldAnimation(model, entity, arm, -90.0F, -8.0F, -85.0F, 35.0F, -5.0F);
    }

    /**
     * The rifle hold, built the way Iron's Arms 'n Artifice builds it: head-following arm angles <b>plus</b>
     * pivot shifts, because no body yaw is written. Without those shifts the arms rotate about the wrong origin
     * and the pose reads as broken - which is exactly what happened when the body yaw was simply removed.
     */
    public static void transformRifle(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        boolean right = arm == HumanoidArm.RIGHT;
        ModelPart main = right ? model.rightArm : model.leftArm;
        ModelPart off = right ? model.leftArm : model.rightArm;
        ModelPart head = model.head;
        float quarterPi = 0.7853982F;

        // Main hand: straight forward along the head.
        main.z += 1.0F;
        main.yRot = head.yRot;
        main.xRot = -1.5707964F + head.xRot + 0.1F;

        // Off hand: reaches across under the fore-end.
        off.yRot = (right ? 0.8F : -0.8F) + head.yRot;
        off.xRot = -1.5F + head.xRot;
        off.z -= 3.0F;

        // Turn the shoulders with the head: with no body yaw, the lateral movement has to come from the pivots.
        float headYawRad = Mth.wrapDegrees(head.yRot * 57.295776F) * 0.017453292F;
        float fraction = -Mth.clamp(headYawRad, -quarterPi, quarterPi) / quarterPi;

        if (headYawRad > 0.0F) {
            off.x += fraction * 4.0F;
            off.z += fraction * 2.0F;
            main.z -= fraction * 2.0F;
        } else {
            off.z += fraction * 4.0F;
        }

        counteractCrouch(main, entity);
        counteractCrouch(off, entity);

        // The shoulders sit slightly lower in a gun hold than at vanilla's default pivot.
        off.y += 1.0F;
        main.y += 2.0F;
    }

    /** Vanilla adds 0.4 to both arms while crouching; on an already-raised gun arm that buries the muzzle. */
    private static void counteractCrouch(ModelPart part, LivingEntity entity) {
        if (entity.isCrouching()) {
            part.xRot -= 0.4F;
        }
    }

    /** Gatling hold: both arms forward and fairly level, off hand on the crank rather than braced high. */
    public static void transformMinigun(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        applyHeldAnimation(model, entity, arm, -84.0F, -12.0F, -80.0F, 20.0F, 0.0F);
    }

    /** Shoulder-fired launcher: main arm raised to put the tube on the shoulder, off hand under the fore-end. */
    public static void transformBazooka(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        applyHeldAnimation(model, entity, arm, -104.0F, -3.0F, -96.0F, 22.0F, -8.0F);
    }

    /**
     * Applies the pose: the player's own held animation when the entity is a player (that is where the mod's
     * per-grip poses live), otherwise the same head-following arm angles a gunner mob uses.
     */
    private static void applyHeldAnimation(
        HumanoidModel<?> model,
        LivingEntity entity,
        HumanoidArm arm,
        float mainPitch,
        float mainYaw,
        float offPitch,
        float offYaw,
        float offRoll
    ) {
        ItemStack held = entity.getMainHandItem();
        if (entity instanceof Player player && held.getItem() instanceof GunItem gunItem) {
            Gun gun = gunItem.getModifiedGun(held);
            float aimProgress = player instanceof AbstractClientPlayer
                ? AimingHandler.get().getAimProgress(player, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false))
                : 0.0F;
            gun.getGeneral()
                .getGripType(held)
                .heldAnimation()
                .applyPlayerModelRotation(player, model.rightArm, model.leftArm, model.head, InteractionHand.MAIN_HAND, aimProgress);

            // One-handed poses only write the hand that holds the gun, which left the other arm to vanilla's walking
            // swing - that is the difference the "pistols still sway, rifles do not" report was seeing. A stable
            // off arm (when it is empty) makes every gun family behave the same way.
            if (player.getOffhandItem().isEmpty()) {
                ModelPart offArm = player.getMainArm() == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
                offArm.xRot = 0.0F;
                offArm.yRot = 0.0F;
                offArm.zRot = 0.0F;
            }

            if (model instanceof PlayerModel<?> playerModel) {
                copyAngles(model.rightArm, playerModel.rightSleeve);
                copyAngles(model.leftArm, playerModel.leftSleeve);
            }

            return;
        }

        // Mobs: the same idea as vanilla's crossbow hold - fixed rest angles, then the head rotation on top, so a
        // gunner tracks a target above and below the way a crossbow does.
        boolean rightHanded = arm == HumanoidArm.RIGHT;
        float headPitch = model.head.xRot;
        float headYaw = model.head.yRot;

        model.rightArm.visible = true;
        model.leftArm.visible = true;

        if (rightHanded) {
            model.rightArm.xRot = (float)Math.toRadians(mainPitch) + headPitch;
            model.rightArm.yRot = (float)Math.toRadians(mainYaw) + headYaw;
            model.rightArm.zRot = 0.0F;
            model.leftArm.xRot = (float)Math.toRadians(offPitch) + headPitch;
            model.leftArm.yRot = (float)Math.toRadians(offYaw) + headYaw;
            model.leftArm.zRot = (float)Math.toRadians(offRoll);
        } else {
            model.leftArm.xRot = (float)Math.toRadians(mainPitch) + headPitch;
            model.leftArm.yRot = (float)Math.toRadians(-mainYaw) + headYaw;
            model.leftArm.zRot = 0.0F;
            model.rightArm.xRot = (float)Math.toRadians(offPitch) + headPitch;
            model.rightArm.yRot = (float)Math.toRadians(-offYaw) + headYaw;
            model.rightArm.zRot = (float)Math.toRadians(-offRoll);
        }
    }

    /** {@code ArmPose#applyTransform} is generic over the model's entity type; this bridges our wildcard model. */
    @SuppressWarnings("unchecked")
    private static void applyTyped(
        HumanoidModel.ArmPose pose, HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm
    ) {
        pose.applyTransform((HumanoidModel<LivingEntity>)model, entity, arm);
    }

    private static void copyAngles(ModelPart source, ModelPart target) {
        target.xRot = source.xRot;
        target.yRot = source.yRot;
        target.zRot = source.zRot;
    }

    /** Applies the pose for the arm vanilla is about to draw; used by the model hooks. */
    public static void applyForArm(HumanoidModel<?> model, LivingEntity entity) {
        applyIfExtended(model, entity);
    }
}
