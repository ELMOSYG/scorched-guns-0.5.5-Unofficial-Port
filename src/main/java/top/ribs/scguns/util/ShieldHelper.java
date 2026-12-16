package top.ribs.scguns.util;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ItemAbilities;

/**
 * Shield detection that covers modded shields as well as the vanilla one.
 *
 * <p>Vanilla's {@code Items.SHIELD} identity check only matches the vanilla shield item. Spartan
 * Shields extends {@code ShieldItem} (so {@code instanceof ShieldItem} would work for it), but
 * Immersive Engineering's shield is a plain tool item that grants the {@code SHIELD_BLOCK} ability
 * through {@code canPerformAction}. {@code isBlocking()} itself uses that ability, so tests
 * against {@code ItemAbilities.SHIELD_BLOCK} are the portable check for "this stack is a shield".</p>
 */
public final class ShieldHelper {
   private ShieldHelper() {
   }

   /** True for any shield item: vanilla, Spartan, Immersive Engineering, or another mod's. */
   public static boolean isShield(ItemStack stack) {
      return !stack.isEmpty() && stack.canPerformAction(ItemAbilities.SHIELD_BLOCK);
   }

   /** True when {@code entity} is currently using a shield (vanilla or modded). */
   public static boolean isUsingShield(LivingEntity entity) {
      return entity.isUsingItem() && isShield(entity.getUseItem());
   }
}
