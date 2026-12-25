package top.ribs.scguns.mixin.common;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.ribs.scguns.ScorchedGuns;
import top.ribs.scguns.util.PhysicsStructureHelper;

/**
 * RandomStrollGoal samples candidate blocks (DefaultRandomPos) before it even asks for a path.
 * For a mob sitting in a Sable structure those samples use plot-local coordinates; after damage
 * resets noActionTime the goal can start sampling and load far-away chunks even if our
 * PathNavigation guard would later reject the path. Skip the goal for Sable passengers.
 */
@Mixin(RandomStrollGoal.class)
public abstract class SablePassengerStrollGuardMixin {
    @Shadow
    @Final
    protected PathfinderMob mob;

    @Inject(method = {"canUse"}, at = {@At("HEAD")}, cancellable = true)
    private void scguns$skipSablePassengerStroll(CallbackInfoReturnable<Boolean> cir) {
        if (!ScorchedGuns.physicsStructuresLoaded || this.mob == null || !this.mob.isPassenger()) {
            return;
        }

        Object frame = PhysicsStructureHelper.frameOf(this.mob);
        Entity vehicle = this.mob.getVehicle();
        if (frame == null && vehicle != null) {
            frame = PhysicsStructureHelper.frameOf(vehicle);
        }
        if (frame != null) {
            cir.setReturnValue(false);
        }
    }
}
