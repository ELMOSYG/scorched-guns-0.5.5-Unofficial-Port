package top.ribs.scguns.entity.projectile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import top.ribs.scguns.common.Gun;
import top.ribs.scguns.init.ModParticleTypes;
import top.ribs.scguns.item.GunItem;
import top.ribs.scguns.util.ShieldHelper;

public class RocketEntity extends ProjectileEntity {
   /**
    * Blast radius in blocks. 4.0 is vanilla TNT: the port used to pass 7.0, which is (7/4)^3 - about five times the
    * blocks destroyed per rocket - and turned a single rocket into a crater.
    */
   private static final float ROCKET_EXPLOSION_RADIUS = 4.0F;

   private static final float EXPLOSION_RADIUS = 7.0F;
   private static final float SHIELD_DISABLE_CHANCE = 1.0F;

   public RocketEntity(EntityType<? extends ProjectileEntity> entityType, Level worldIn) {
      super(entityType, worldIn);
   }

   public RocketEntity(EntityType<? extends ProjectileEntity> entityType, Level worldIn, LivingEntity shooter, ItemStack weapon, GunItem item, Gun modifiedGun) {
      super(entityType, worldIn, shooter, weapon, item, modifiedGun);
   }

   @Override
   protected void onProjectileTick() {
      if (this.level().isClientSide) {
         for (int i = 5; i > 0; i--) {
            this.level()
               .addParticle(
                  (ParticleOptions)ModParticleTypes.ROCKET_TRAIL.get(),
                  true,
                  this.getX() - this.getDeltaMovement().x() / (double)i,
                  this.getY() - this.getDeltaMovement().y() / (double)i,
                  this.getZ() - this.getDeltaMovement().z() / (double)i,
                  0.0,
                  0.0,
                  0.0
               );
         }

         if (this.level().random.nextInt(2) == 0) {
            this.level().addParticle(ParticleTypes.SMOKE, true, this.getX(), this.getY(), this.getZ(), 0.0, 0.0, 0.0);
            this.level().addParticle(ParticleTypes.FLAME, true, this.getX(), this.getY(), this.getZ(), 0.0, 0.0, 0.0);
         }
      }
   }

   @Override
   protected void onHitEntity(Entity entity, Vec3 hitVec, Vec3 startVec, Vec3 endVec, boolean headshot) {
      if (entity instanceof Player player) {
         ItemStack mainHandItem = player.getMainHandItem();
         ItemStack offHandItem = player.getOffhandItem();
         boolean isBlockingMainHand = player.isBlocking() && ShieldHelper.isShield(mainHandItem);
         boolean isBlockingOffHand = player.isBlocking() && ShieldHelper.isShield(offHandItem);
         if (isBlockingMainHand || isBlockingOffHand) {
            ItemStack shield = isBlockingMainHand ? mainHandItem : offHandItem;
            InteractionHand hand = isBlockingMainHand ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            player.getCooldowns().addCooldown(shield.getItem(), 100);
            player.stopUsingItem();
            player.level().broadcastEntityEvent(player, (byte)30);
            player.level()
               .playSound(
                  null,
                  player.getX(),
                  player.getY(),
                  player.getZ(),
                  SoundEvents.SHIELD_BREAK,
                  SoundSource.PLAYERS,
                  1.0F,
                  0.8F + player.level().getRandom().nextFloat() * 0.4F
               );
            shield.hurtAndBreak(15, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(player.getUsedItemHand()));
         }
      }

      float exactDamage = this.getDamage();
      // Explode at the contact point, the same place every other round puts its impact effects. Snapping to
      // the target's centre instead made the blast reach targets behind and beside it.
      if (!this.level().isClientSide()) {
         this.setPos(hitVec.x, hitVec.y, hitVec.z);
      }
      createRocketExplosion(this, ROCKET_EXPLOSION_RADIUS, exactDamage, false);
   }

   @Override
   protected void onHitBlock(BlockState state, BlockPos pos, Direction face, double x, double y, double z) {
      float exactDamage = this.getDamage();
      if (!this.level().isClientSide()) {
         this.setPos(x, y, z);
      }
      createRocketExplosion(this, ROCKET_EXPLOSION_RADIUS, exactDamage, false);
   }

   @Override
   public void onExpired() {
      float exactDamage = this.getDamage();
      createRocketExplosion(this, ROCKET_EXPLOSION_RADIUS, exactDamage, false);
   }

   @Override
   public float getDamage() {
      return super.getDamage();
   }
}
