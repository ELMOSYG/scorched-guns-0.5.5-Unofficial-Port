package top.ribs.scguns.compat.spartanshields;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Material-aware shield breaking for the "Spartan Shields Unofficial" mod.
 *
 * <p>Spartan shields are ordinary {@code ShieldItem}s, so a gunshot that knocks a shield away treats a wooden
 * buckler and an obsidian tower shield exactly alike. Their one material-dependent property that is visible from
 * outside the mod is durability ({@code BasicShieldItem} builds each shield from a {@code TierSS}, and every tier
 * sets its own uses), so this maps that durability onto a multiplier for the gun's shield-disable chance.</p>
 *
 * <p>There is deliberately no class reference into the other mod: the namespace is enough to identify its items,
 * which keeps this file loadable in packs that do not have it (the same reason {@code SablePhysicsBridge} exists for
 * Sable). Nothing here runs unless the blocking shield is actually a Spartan shield.</p>
 */
public final class SpartanShieldsCompat {
    /** Registry namespace of the Spartan Shields Unofficial items. */
    private static final String NAMESPACE = "spartanshieldsunofficial";

    /**
     * Durability brackets, weakest first. A shield at {@code uses <= 150} (wood, gold, most low tiers) is easier to
     * shoot out of a hand than steel or diamond, and obsidian-class shields (4000+) barely care.
     */
    private static final int[] DURABILITY_LIMITS = { 150, 250, 450, 800, 1500, 2200 };
    private static final float[] DURABILITY_MULTIPLIERS = { 1.8F, 1.5F, 1.2F, 1.0F, 0.8F, 0.6F, 0.4F };

    private SpartanShieldsCompat() {
    }

    /** True when this stack is a shield from Spartan Shields Unofficial. */
    public static boolean isSpartanShield(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }

        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && NAMESPACE.equals(id.getNamespace());
    }

    /**
     * The multiplier applied to a gun's shield-disable chance: weaker materials break more often, tower shields
     * (the two-handed variants) a little less often than their material alone would suggest.
     */
    public static float breakChanceMultiplier(ItemStack shield) {
        if (!isSpartanShield(shield)) {
            return 1.0F;
        }

        float multiplier = byDurability(shield.getMaxDamage());
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(shield.getItem());
        if (id != null && id.getPath().contains("tower")) {
            multiplier *= 0.85F;
        }

        return multiplier;
    }

    private static float byDurability(int durability) {
        for (int i = 0; i < DURABILITY_LIMITS.length; i++) {
            if (durability <= DURABILITY_LIMITS[i]) {
                return DURABILITY_MULTIPLIERS[i];
            }
        }

        return DURABILITY_MULTIPLIERS[DURABILITY_MULTIPLIERS.length - 1];
    }
}
