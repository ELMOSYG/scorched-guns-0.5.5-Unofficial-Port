package com.scg2tlm.elmomod.compat;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.scg2tlm.elmomod.compat.task.MaidSC2GunShootTask;
import com.scg2tlm.elmomod.compat.task.TaskSC2GunAttack;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 枪手工作模式退出时清理它留下的“战斗状态”。
 *
 * <p>枪手任务会读 {@code ATTACK_TARGET}、临时改工作范围（restriction）并写自己的走位记忆。TLM 的
 * {@code refreshBrain} 会复制脑内记忆（{@code copyWithoutBehaviors}），所以这些状态在切换工作模式后
 * 可能被弓/弩任务的脑继承：弓兵会把旧目标当成已经锁定的敌人，绕开自己的正常索敌；如果扩圈标记恰好
 * 还没归还，还会按枪手的交战范围来走位，看起来就是“贴脸射击”。</p>
 *
 * <p>这里只清 <b>枪手任务自己留下</b> 的状态，不修改、也不取消 TLM 的弓/弩行为。清理放在每 tick
 * 的 HEAD，且只在“上一 tick 是枪手任务，这一 tick 不是”时触发一次；因此新任务开始后的第一个 AI
 * tick 看到的是一张干净的脑，而不是半份枪手战斗状态。</p>
 */
public final class GunnerTaskLifecycle {
    private static final Map<EntityMaid, ResourceLocation> PREVIOUS_TASK = new WeakHashMap<>();

    private GunnerTaskLifecycle() {
    }

    /** 由 EntityMaid#tick 的 HEAD 注入调用（服务端）。 */
    public static void observe(EntityMaid maid) {
        ResourceLocation current = maid.getTask().getUid();
        ResourceLocation previous = PREVIOUS_TASK.put(maid, current);
        if (TaskSC2GunAttack.UID.equals(previous) && !TaskSC2GunAttack.UID.equals(current)) {
            Sc2NativeAi.detach(maid, "离开枪手工作模式");
            MaidSC2GunShootTask.onLeaveGunnerTask(maid);
        }
    }
}
