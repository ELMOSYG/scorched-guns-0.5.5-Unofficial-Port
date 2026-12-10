package top.ribs.scguns.mixin.common;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.ribs.scguns.util.ProjectileLootingHelper;

/**
 * Records which projectile caused the death for as long as the death loot is being rolled.
 *
 * <p>{@code dropFromLootTable} is where vanilla builds the {@code LootContext} and runs the loot table, and it is
 * the only place that knows the {@link DamageSource}. The two loot functions that read Looting are patched to ask
 * {@link ProjectileLootingHelper#activeBonus()} while this frame is active.</p>
 */
@Mixin(LivingEntity.class)
public class LivingEntityLootBonusMixin {
    @Inject(
        method = "dropFromLootTable",
        at = @At("HEAD")
    )
    private void scguns$beginLootBonus(DamageSource source, boolean playerKill, CallbackInfo ci) {
        ProjectileLootingHelper.beginLoot(source);
    }

    @Inject(
        method = "dropFromLootTable",
        at = @At("RETURN")
    )
    private void scguns$endLootBonus(DamageSource source, boolean playerKill, CallbackInfo ci) {
        ProjectileLootingHelper.endLoot();
    }
}
