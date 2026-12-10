package top.ribs.scguns.mixin.common;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithEnchantedBonusCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.ribs.scguns.util.ProjectileLootingHelper;

/**
 * Adds the projectile looting bonus to the level the rare-drop condition sees.
 *
 * <p>Same shape as {@link EnchantedCountIncreaseFunctionMixin}: vanilla reads the level from the attacking entity's
 * weapon, and the redirect adds the bonus only while a kill by one of our projectiles is having its loot rolled.
 * This is what makes loot-table conditions such as {@code minecraft:random_chance_with_looting} follow the bonus -
 * the event-based approximation the port used before could never affect them.</p>
 */
@Mixin(LootItemRandomChanceWithEnchantedBonusCondition.class)
public class LootItemRandomChanceWithEnchantedBonusConditionMixin {
    @Redirect(
        method = "test",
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
