package top.ribs.scguns.client.render.pose;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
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
    /** Pistols and other one-handed guns: one arm forward, the other bracing. */
    public static final EnumProxy<HumanoidModel.ArmPose> PROXY_PISTOL =
        new EnumProxy<>(HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) SCGunsArmPoses::transformPistol);

    /** Rifles, shotguns and SMGs: both arms forward, barrel follows the head like a crossbow. */
    public static final EnumProxy<HumanoidModel.ArmPose> PROXY_RIFLE =
        new EnumProxy<>(HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) SCGunsArmPoses::transformRifle);

    /** Miniguns: both hands forward on the grip, barrel level. Not the same hold as a launcher. */
    public static final EnumProxy<HumanoidModel.ArmPose> PROXY_MINIGUN =
        new EnumProxy<>(HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) SCGunsArmPoses::transformMinigun);

    /** Shoulder-fired launchers: the tube sits on the shoulder, so the main arm rides higher and the off hand braces under it. */
    public static final EnumProxy<HumanoidModel.ArmPose> PROXY_BAZOOKA =
        new EnumProxy<>(HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) SCGunsArmPoses::transformBazooka);

    private SCGunsArmPoses() {
    }

    /** The extended pose that fits this gun, for {@code IClientItemExtensions#getArmPose}. */
    public static HumanoidModel.ArmPose poseFor(ItemStack stack) {
        GripType grip = gripOf(stack);
        if (grip == GripType.ONE_HANDED || grip == GripType.ONE_HANDED_2) {
            return PROXY_PISTOL.getValue();
        }

        if (grip == GripType.BAZOOKA) {
            return PROXY_BAZOOKA.getValue();
        }

        if (grip == GripType.MINI_GUN
            || grip == GripType.MINI_GUN_2
            || grip == GripType.MINI_GUN_3
            || grip == GripType.MINI_GUN_4
            || grip == GripType.MINI_GUN_5) {
            return PROXY_MINIGUN.getValue();
        }

        return PROXY_RIFLE.getValue();
    }

    @Nullable
    private static GripType gripOf(ItemStack stack) {
        if (stack.getItem() instanceof GunItem gunItem) {
            Gun gun = gunItem.getModifiedGun(stack);
            if (gun != null && gun.getGeneral() != null) {
                return gun.getGeneral().getGripType(stack);
            }
        }

        return null;
    }

    private static void transformPistol(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        applyHeldAnimation(model, entity, arm, -90.0F, -8.0F, -85.0F, 35.0F, -5.0F);
    }

    private static void transformRifle(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        applyHeldAnimation(model, entity, arm, -90.0F, -5.0F, -85.0F, 30.0F, 0.0F);
    }

    /** Gatling hold: both arms forward and fairly level, off hand on the crank rather than braced high. */
    private static void transformMinigun(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        applyHeldAnimation(model, entity, arm, -84.0F, -12.0F, -80.0F, 20.0F, 0.0F);
    }

    /** Shoulder-fired launcher: main arm raised to put the tube on the shoulder, off hand under the fore-end. */
    private static void transformBazooka(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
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

    private static void copyAngles(ModelPart source, ModelPart target) {
        target.xRot = source.xRot;
        target.yRot = source.yRot;
        target.zRot = source.zRot;
    }
}
