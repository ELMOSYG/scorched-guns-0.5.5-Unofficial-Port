package top.ribs.scguns.common.pose;

import net.minecraft.client.model.HumanoidModel;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import top.ribs.scguns.client.render.pose.SCGunsArmPoses;

/**
 * Constructor arguments for the mod's extended {@code HumanoidModel.ArmPose} constants.
 *
 * <p>{@code META-INF/enumextensions.json} points at these fields by name. They live in a <b>common</b> package on
 * purpose: with the proxies inside a {@code client} package, NeoForge's enum transformer could not resolve them and
 * silently dropped the whole extension file - no warning at all - which then left every gun reporting a null pose
 * (plain item hold). The same trap already cost this project its recipe book categories once.</p>
 *
 * <p>The lambda bodies are only reached on a client, and only when the enum is transformed, so referencing the
 * client-side transformer class here does not load anything early on a dedicated server.</p>
 */
public final class ScgunsArmPoseEnumParameters {
    /** Pistols and other one-handed guns. */
    public static final EnumProxy<HumanoidModel.ArmPose> PROXY_PISTOL =
        new EnumProxy<>(HumanoidModel.ArmPose.class, false,
            (IArmPoseTransformer) SCGunsArmPoses::transformPistol);

    /** Rifles, shotguns and SMGs. */
    public static final EnumProxy<HumanoidModel.ArmPose> PROXY_RIFLE =
        new EnumProxy<>(HumanoidModel.ArmPose.class, false,
            (IArmPoseTransformer) SCGunsArmPoses::transformRifle);

    /** Gatling-style holds: both hands forward, barrel level. */
    public static final EnumProxy<HumanoidModel.ArmPose> PROXY_MINIGUN =
        new EnumProxy<>(HumanoidModel.ArmPose.class, false,
            (IArmPoseTransformer) SCGunsArmPoses::transformMinigun);

    /** Shoulder-fired launchers. */
    public static final EnumProxy<HumanoidModel.ArmPose> PROXY_BAZOOKA =
        new EnumProxy<>(HumanoidModel.ArmPose.class, false,
            (IArmPoseTransformer) SCGunsArmPoses::transformBazooka);

    private ScgunsArmPoseEnumParameters() {
    }
}
