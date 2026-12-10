package top.ribs.scguns.mixin.common;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.storage.loot.functions.EnchantedCountIncreaseFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.ribs.scguns.util.ProjectileLootingHelper;

/**
 * Adds the projectile looting bonus to the level {@code EnchantedCountIncreaseFunction} sees.
 *
 * <p>Vanilla computes this function's level with {@code EnchantmentHelper.getEnchantmentLevel(LOOTING, attacker)}.
 * The redirect keeps that call and adds {@link ProjectileLootingHelper#activeBonus()}, which is only non-zero while
 * a death caused by a Gibbs or Beowulf round (or turret fire) is having its loot rolled. Raising this level rather
 * than multiplying the drops is what upstream's {@code LootingLevelEvent} did, so the loot table's own formulas
 * (including caps and the {@code limit} field) still apply.</p>
 */
@Mixin(EnchantedCountIncreaseFunction.class)
public class EnchantedCountIncreaseFunctionMixin {
    @Redirect(
        method = "run",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getEnchantmentLevel(Lnet/minecraft/core/Holder;Lnet/minecraft/world/entity/LivingEntity;)I"
        )
    )
    private int scguns$addProjectileLooting(Holder<Enchantment> enchantment, LivingEntity attacker) {
        int level = EnchantmentHelper.getEnchantmentLevel(enchantment, attacker);
        int bonus = ProjectileLootingHelper.activeBonus();
        return bonus > 0 ? level + bonus : level;
    }
}
