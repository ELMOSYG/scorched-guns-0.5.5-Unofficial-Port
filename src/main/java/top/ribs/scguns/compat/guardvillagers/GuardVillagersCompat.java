package top.ribs.scguns.compat.guardvillagers;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import top.ribs.scguns.Config;
import top.ribs.scguns.entity.ai.MobGunFire;
import top.ribs.scguns.item.GunItem;

/**
 * Guard Villagers compatibility, host side (HANDOFF section 82).
 *
 * <p>Guards get scorched guns from Guard Villagers' own equipment loot table, which this mod overrides with
 * {@code data/guardvillagers/loot_table/entities/guard_armor.json}: the mainhand pool there holds guns next to
 * the guard's sword and crossbow. Nothing arms a guard from code any more - the loot table already fills the
 * slot, and a second system doing the same thing made a guard swap weapons right after spawning. What is left
 * here is the type check, the guard accuracy used by the gun AI, and the friendly-fire rules.</p>
 *
 * <h2>Why nothing here names a Guard class</h2>
 *
 * <p>This class must be safe to <b>load and call</b> on a server without Guard Villagers, so it only ever
 * compares the entity type's registry id ({@link #isGuard}); the one place that needs the real class,
 * {@link GuardFriendlyRules}, is reached from {@link #isFriendlyShot} behind that id check. Java resolves
 * a class on the first execution of the instruction that names it, so that class is never loaded unless a
 * guard actually exists - which cannot happen without the mod. Nothing in the host reaches for a Guard
 * Villagers type directly, and the build audit enforces that.</p>
 */
public final class GuardVillagersCompat {
   /** {@code guardvillagers:guard} - the guard entity's registry id. */
   public static final ResourceLocation GUARD_ID = ResourceLocation.fromNamespaceAndPath("guardvillagers", "guard");


   private GuardVillagersCompat() {
   }

   /** Whether Guard Villagers is installed - for the diagnostic messages only. */
   public static boolean isLoaded() {
      return ModList.get().isLoaded("guardvillagers");
   }

   /** Whether this entity is a Guard Villagers guard. Type-id only: no Guard class is referenced. */
   public static boolean isGuard(Entity entity) {
      return entity != null && GUARD_ID.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
   }

   /** The configured guard accuracy: how tightly a guard's shots group. */
   public static float accuracy() {
      return ((Double)Config.COMMON.compat.guardGunAccuracy.get()).floatValue();
   }

   /**
    * Whether this entity's main hand holds one of the mod's guns (HANDOFF section 82.14).
    *
    * <p>Takes {@code Object} and reads the hand reflectively on purpose. The callers are mixins that live
    * <b>inside</b> Guard Villagers' own classes, and an entity type in an injector signature is resolved
    * while Mixin is still preparing configs - which is what stops the game from starting
    * ({@code MixinTargetAlreadyLoadedException: target LivingEntity was loaded too early}, section 82.10).
    * Method bodies are resolved lazily, so this is the safe side of the same problem.</p>
    */
   public static boolean isHoldingGun(Object entity) {
      if (entity == null) {
         return false;
      }

      try {
         Object held = entity.getClass().getMethod("getMainHandItem").invoke(entity);
         return held instanceof ItemStack stack && stack.getItem() instanceof GunItem
            && !MobGunFire.isOsborneRound(stack);
      } catch (Throwable broken) {
         return false;
      }
   }

   /**
    * Whether a shot from {@code shooter} at {@code target} would hit an ally. Always false unless the
    * shooter is a guard, so every projectile and damage path can call it unconditionally.
    */
   public static boolean isFriendlyShot(Entity shooter, Entity target) {
      if (!isGuard(shooter) || target == null || target == shooter) {
         return false;
      }

      return GuardFriendlyRules.isAlly(shooter, target);
   }
}
