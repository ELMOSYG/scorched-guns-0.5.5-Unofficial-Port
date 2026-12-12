package top.ribs.scguns.entity.throwable;

// The third argument of createExplosion is forceNone: passing true skipped the griefing config entirely, so
// enableBlockRemovalOnExplosions never had any effect on gun-fired grenades. The config now decides, as it already
// did for thrown grenades.

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import top.ribs.scguns.common.Gun;
import top.ribs.scguns.entity.projectile.ProjectileEntity;
import top.ribs.scguns.item.GunItem;

public class GrenadeEntity extends ProjectileEntity {
   public GrenadeEntity(EntityType<? extends ProjectileEntity> entityType, Level world) {
      super(entityType, world);
   }

   public GrenadeEntity(EntityType<? extends ProjectileEntity> entityType, Level world, LivingEntity shooter, ItemStack weapon, GunItem item, Gun modifiedGun) {
      super(entityType, world, shooter, weapon, item, modifiedGun);
   }

   @Override
   protected void onHitEntity(Entity entity, Vec3 hitVec, Vec3 startVec, Vec3 endVec, boolean headshot) {
      if (!this.level().isClientSide()) {
         this.setPos(hitVec.x, hitVec.y, hitVec.z);
      }
      createExplosion(this, this.getDamage() / 5.0F, false);
   }

   @Override
   protected void onHitBlock(BlockState state, BlockPos pos, Direction face, double x, double y, double z) {
      if (!this.level().isClientSide()) {
         this.setPos(x, y, z);
      }
      createExplosion(this, this.getDamage() / 5.0F, false);
   }

   @Override
   public void onExpired() {
      createExplosion(this, this.getDamage() / 5.0F, false);
   }
}
