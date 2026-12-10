package top.ribs.scguns.util;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.LootContext;
import net.neoforged.fml.ModList;
import top.ribs.scguns.entity.projectile.BeowulfProjectileEntity;
import top.ribs.scguns.entity.projectile.GibbsRoundProjectileEntity;
import top.ribs.scguns.entity.projectile.turret.TurretProjectileEntity;

/**
 * The extra looting that a few projectiles grant their kills.
 *
 * <p>Upstream 0.5.5 registered a Forge {@code LootingLevelEvent} handler per projectile class and added a flat
 * looting level: {@code +3} for the Beowulf round, {@code +4} for the Gibbs round and for turret fire.
 * NeoForge 21.1 has no such event. The port used to approximate the bonus in {@code LivingDropsEvent} by growing
 * dropped stacks, which is not the same thing and could duplicate items (a stack forced past its limit splits on
 * pickup); that handler is gone.</p>
 *
 * <p>What replaces it: both vanilla consumers of Looting - {@code EnchantedCountIncreaseFunction} (drop count) and
 * {@code LootItemRandomChanceWithEnchantedBonusCondition} (rare drop chance) - read the level from
 * {@code LootContextParams.ATTACKING_ENTITY}'s weapon. {@link top.ribs.scguns.mixin.common.LivingEntityLootBonusMixin}
 * records the killing projectile for the duration of {@code LivingEntity#dropFromLootTable}, and
 * {@link top.ribs.scguns.mixin.common.EnchantedCountIncreaseFunctionMixin} plus
 * {@link top.ribs.scguns.mixin.common.LootItemRandomChanceWithEnchantedBonusConditionMixin} add this bonus to the
 * level those two functions see. The loot tables then decide what that means, exactly as upstream did.</p>
 */
public final class ProjectileLootingHelper {
    /** Beowulf rounds behave like three levels of Looting. */
    public static final int BEOWULF_LOOTING_LEVEL = 3;

    /** Gibbs rounds (and turret fire, which reuses this constant) behave like four levels. */
    public static final int GIBBS_LOOTING_LEVEL = 4;

    /**
     * Mod id of the addon that patches the vanilla looting-level calculation and calls
     * {@link #applyProjectileLootingBonus} itself. While it is present this helper's own bonus stays at zero, so the
     * bonus is not counted twice.
     */
    private static final String LEVEL_PATCHING_ADDON = "tepox_scguns_enchantments";

    /** Bonus in effect for the loot computation currently running on this thread; 0 outside one. */
    private static final ThreadLocal<Integer> ACTIVE_BONUS = new ThreadLocal<>();

    /** The value {@link #ACTIVE_BONUS} had before the current nested loot table, restored by {@link #endLoot}. */
    private static final ThreadLocal<Integer> PREVIOUS_BONUS = new ThreadLocal<>();

    private static Boolean addonPatchesLevels;

    private ProjectileLootingHelper() {
    }

    /** The looting bonus the given killing projectile grants, or {@code 0} for everything else. */
    public static int lootingBonusFor(Entity killer) {
        if (killer instanceof BeowulfProjectileEntity) {
            return BEOWULF_LOOTING_LEVEL;
        }

        if (killer instanceof GibbsRoundProjectileEntity) {
            return GIBBS_LOOTING_LEVEL;
        }

        return killer instanceof TurretProjectileEntity ? GIBBS_LOOTING_LEVEL : 0;
    }

    /**
     * Raises a looting level when the killing blow came from one of this mod's projectiles.
     *
     * <p>This is the method the level-patching addon mixins into, so its name and signature are part of the public
     * surface: keep them. It returns {@code level} unchanged for every other enchantment or when the damage did not
     * come from one of our projectiles.</p>
     */
    public static int applyProjectileLootingBonus(net.minecraft.core.Holder<Enchantment> enchantment, LootContext context, int level) {
        if (enchantment == null || !enchantment.is(Enchantments.LOOTING)) {
            return level;
        }

        DamageSource damageSource = context.getParamOrNull(net.minecraft.world.level.storage.loot.parameters.LootContextParams.DAMAGE_SOURCE);
        if (damageSource == null) {
            return level;
        }

        int bonus = lootingBonusFor(damageSource.getDirectEntity());
        return bonus > 0 ? level + bonus : level;
    }

    /** Called from the mixin at the head of {@code LivingEntity#dropFromLootTable}. */
    public static void beginLoot(DamageSource source) {
        PREVIOUS_BONUS.set(ACTIVE_BONUS.get());

        int bonus = patchesLevelsItself() ? 0 : lootingBonusFor(source == null ? null : source.getDirectEntity());
        ACTIVE_BONUS.set(bonus);
    }

    /** Called from the same mixin at the return of {@code LivingEntity#dropFromLootTable}. */
    public static void endLoot() {
        ACTIVE_BONUS.set(PREVIOUS_BONUS.get());
        PREVIOUS_BONUS.remove();
    }

    /** Extra looting levels the loot computation currently on this thread should see. */
    public static int activeBonus() {
        Integer bonus = ACTIVE_BONUS.get();
        return bonus == null ? 0 : bonus;
    }

    private static boolean patchesLevelsItself() {
        if (addonPatchesLevels == null) {
            addonPatchesLevels = ModList.get().isLoaded(LEVEL_PATCHING_ADDON);
        }

        return addonPatchesLevels;
    }
}
