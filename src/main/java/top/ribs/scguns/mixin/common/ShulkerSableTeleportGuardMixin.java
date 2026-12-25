package top.ribs.scguns.mixin.common;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Shulker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.ribs.scguns.ScorchedGuns;
import top.ribs.scguns.util.PhysicsStructureHelper;

/**
 * A Shulker seated inside a Sable sub-level must not run vanilla's teleport search in the
 * sub-level's local plot frame.
 *
 * <p>Shulker#hurt calls teleportSomewhere() after damage (when below half health, 1/4 chance,
 * or for a closed Shulker hit by a non-arrow source such as a beam with no direct entity).
 * teleportSomewhere() calls Level#isEmptyBlock/noCollision/findAttachableSurface around
 * this.blockPosition(). For a Sable-resident Shulker that block position is the plot-local
 * coordinate (~20.48M, e.g. 20479367), so those lookups generate ordinary chunks/worldgen far
 * outside the playable area (lithostitched jigsaw generation, cascading chunk loading, server
 * hang). Ambush protects its own tagged seated Shulkers; this guard covers every Shulker that
 * is currently inside a Sable frame (on any seat / vehicle or elsewhere in the plot), including
 * player-placed or differently-tagged ones. Shulkers in the main world are untouched.</p>
 */
@Mixin(Shulker.class)
public abstract class ShulkerSableTeleportGuardMixin {
    @Inject(method = {"teleportSomewhere"}, at = @At("HEAD"), cancellable = true)
    private void scguns$preventSableLocalTeleport(CallbackInfoReturnable<Boolean> cir) {
        if (!ScorchedGuns.physicsStructuresLoaded) {
            return;
        }

        Shulker self = (Shulker) (Object) this;
        Entity vehicle = self.getVehicle();
        boolean inSableFrame = PhysicsStructureHelper.frameOf(self) != null
            || (vehicle != null && PhysicsStructureHelper.frameOf(vehicle) != null);
        if (inSableFrame) {
            // The return value means "did teleport"; reporting false is exactly the vanilla
            // result for a blocked teleport, so callers keep the Shulker where it is.
            cir.setReturnValue(false);
        }
    }
}
