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
 * sets its own uses), so this maps that durability onto a multiplier for the gun's shield-disable chance: lower for better material.</p>
 *
 * <p>There is deliberately no class reference into the other mod: the namespace is enough to identify its items,
 * which keeps this file loadable in packs that do not have it (the same reason {@code SablePhysicsBridge} exists for
 * Sable). Nothing here runs unless the blocking shield is actually a Spartan shield.</p>
 */
public final class SpartanShieldsCompat {
    /** Registry namespace of the Spartan Shields Unofficial items. */
    private static final String NAMESPACE = "spartanshieldsunofficial";

    /**
     * Durability brackets, weakest first. The values are this mod's real shield durabilities, not tool-shaped
     * guesses: wood is 104, stone 230, iron 538, diamond 2560, netherite 3554 and refined obsidian 3750, against a
     * vanilla shield's 336. The point is to make Spartan shields <b>hold up better</b> against gunfire than the flat
     * chance does, with the material mattering on top: the weakest shield keeps the gun's full chance (1.0, never
     * worse than a vanilla shield) and every step up the ladder shrugs off more.
     */
    private static final int[] DURABILITY_LIMITS = { 120, 240, 360, 480, 600, 760, 900, 1300, 1800, 2700, 3100, 3400 };
    private static final float[] DURABILITY_MULTIPLIERS = {
        1.0F, 0.9F, 0.8F, 0.7F, 0.58F, 0.5F, 0.42F, 0.34F, 0.27F, 0.2F, 0.16F, 0.13F, 0.1F
    };

    /**
     * Set on first use: is the other mod present at all? The class itself only names vanilla types, so loading it
     * is always safe; this check is what keeps the two lookups below from running in a pack without the mod.
     * {@code ModList.get()} is not touched during class initialisation on purpose - only when the first gunshot
     * actually reaches a blocking shield.
     */
    private static Boolean loaded;

    private SpartanShieldsCompat() {
    }

    private static boolean loaded() {
        if (loaded == null) {
            loaded = net.neoforged.fml.ModList.get().isLoaded(NAMESPACE);
        }

        return loaded;
    }

    /** True when this stack is a shield from Spartan Shields Unofficial. */
    public static boolean isSpartanShield(ItemStack stack) {
        if (!loaded() || stack == null || stack.isEmpty()) {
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
            multiplier *= 0.8F;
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
