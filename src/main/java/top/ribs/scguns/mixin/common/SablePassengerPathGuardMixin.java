package top.ribs.scguns.mixin.common;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.ribs.scguns.ScorchedGuns;
import top.ribs.scguns.util.PhysicsStructureHelper;

/**
 * Seated mobs inside a Sable sub-level must not pathfind with vanilla's plot-local coordinates.
 *
 * <p>A Pillager sitting on a Create seat inside a Sable ship starts vanilla's
 * RangedCrossbowAttackGoal as soon as it acquires a target (a beam hit sets that target).
 * That goal calls {@code getNavigation().moveTo(target)}, which builds a vanilla
 * {@code PathNavigationRegion} around the mob's {@code blockPosition()}. For a Sable-resident
 * mob that position is plot-local (~20.48M, e.g. 20479367), so the region reads unloaded
 * main-world chunks at those local coordinates and triggers worldgen (lithostitched structure
 * generation) far outside the playable area. Return no path while the mob is a passenger in a
 * Sable frame; Ambush's own crew have an equivalent guard, this covers ordinary/player-seated
 * Pillagers and other riders too. Non-passenger mobs and main-world entities are unchanged.</p>
 */
@Mixin(PathNavigation.class)
public abstract class SablePassengerPathGuardMixin {
    @Shadow
    @Final
    protected Mob mob;

    @Inject(
        method = {"createPath(Ljava/util/Set;IZIF)Lnet/minecraft/world/level/pathfinder/Path;"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void scguns$skipPathForSablePassenger(Set<BlockPos> targets, int regionOffset,
                                                  boolean offsetUpward, int accuracy, float followRange,
                                                  CallbackInfoReturnable<Path> cir) {
        if (!ScorchedGuns.physicsStructuresLoaded || this.mob == null || !this.mob.isPassenger()) {
            return;
        }

        Object frame = PhysicsStructureHelper.frameOf(this.mob);
        if (frame == null && this.mob.getVehicle() != null) {
            frame = PhysicsStructureHelper.frameOf(this.mob.getVehicle());
        }
        if (frame != null) {
            cir.setReturnValue(null);
        }
    }
}
