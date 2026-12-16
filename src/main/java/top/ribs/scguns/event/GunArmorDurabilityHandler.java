package top.ribs.scguns.event;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.EventBusSubscriber.Bus;
import net.neoforged.neoforge.event.entity.living.ArmorHurtEvent;
import top.ribs.scguns.entity.projectile.ProjectileEntity;
import top.ribs.scguns.init.ModDamageTypes;
import top.ribs.scguns.item.GunItem;

/**
 * Keeps Scorched Guns fire from melting armor durability at multi-hit speed.
 *
 * <p>Every shotgun pellet and every beam tick is a separate {@code hurt()} call: the projectile
 * path clears {@code invulnerableTime} after each hit so all pellets can deal damage, and
 * {@code AIGunEvent.performBeamAttack} does the same every tick. Vanilla charges armor durability
 * per hurt call ({@code max(1, damage / 4)} per armor piece), and a pellet's damage is the shot's
 * total divided by its projectile amount (e.g. Boomstick 22 / 26 = 0.85), so even the smallest
 * pellet takes the minimum 1 durability from every armor piece. A 26-pellet shot therefore removed
 * 26 durability per piece, and a beam about 20 per second; Armor Damage Limit's per-hit percentage
 * cap cannot help because the per-hit loss is already at the vanilla minimum of 1.</p>
 *
 * <p>Health damage intentionally keeps bypassing the i-frames - that is how multi-pellet weapons
 * work in this mod. Armor durability instead follows vanilla's ten-tick hurt-immunity window: at
 * most one armor hit from Scorched Guns damage per victim per ten ticks. That covers pellets,
 * beams, shrapnel and any other Scorched Guns damage source without touching the damage numbers.</p>
 */
@EventBusSubscriber(modid = "scguns", bus = Bus.GAME)
public final class GunArmorDurabilityHandler {
   /** Vanilla's hurt-immunity window, used here only for armor durability. */
   private static final int ARMOR_HIT_INTERVAL_TICKS = 10;
   private static final Map<LivingEntity, Long> lastArmorHitTick = new WeakHashMap<>();

   private GunArmorDurabilityHandler() {
   }

   @SubscribeEvent
   public static void onArmorHurt(ArmorHurtEvent event) {
      if (!isScorchedGunsDamage(event.getDamageSource())) {
         return;
      }

      LivingEntity victim = event.getEntity();
      long now = victim.level().getGameTime();
      Long last = lastArmorHitTick.get(victim);
      if (last != null && now >= last && now - last < ARMOR_HIT_INTERVAL_TICKS) {
         // Health damage has already been applied; only the armor durability part of this extra
         // pellet / beam tick is skipped.
         event.setCanceled(true);
         return;
      }

      lastArmorHitTick.put(victim, now);
   }

   private static boolean isScorchedGunsDamage(DamageSource source) {
      if (source.is(ModDamageTypes.BULLET) || source.is(ModDamageTypes.MELEE)) {
         return true;
      }
      if (source.getDirectEntity() instanceof ProjectileEntity) {
         return true;
      }
      // AI beam attacks use vanilla mob_attack rather than the bullet damage type; they are
      // recognised by the gun in the shooter's main hand.
      return source.getDirectEntity() instanceof LivingEntity shooter
         && shooter.getMainHandItem().getItem() instanceof GunItem;
   }
}
