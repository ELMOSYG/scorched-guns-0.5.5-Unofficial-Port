package com.scg2tlm.elmomod.compat;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.scg2tlm.elmomod.SCG2TLMConfig;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/**
 * Remembers when a gunner maid was last hurt, so its gun task can widen the engagement range for a while.
 *
 * <p>Registered explicitly from ExampleMod, not through annotation scanning: the same reason as
 * {@link MaidProjectileHandler} - an annotated class would be loaded even when Touhou Little Maid is absent.</p>
 */
public final class MaidHurtRangeBonusHandler {
    private MaidHurtRangeBonusHandler() {
    }

    public static void onLivingDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof EntityMaid maid) || maid.level().isClientSide()) {
            return;
        }

        int ticks = SCG2TLMConfig.HURT_RANGE_BONUS_TICKS.get();
        if (ticks <= 0 || SCG2TLMConfig.HURT_RANGE_BONUS.get() <= 0.0) {
            return;
        }

        maid.getPersistentData().putLong(SC2GunCompat.HURT_RANGE_UNTIL, maid.level().getGameTime() + ticks);
    }
}
