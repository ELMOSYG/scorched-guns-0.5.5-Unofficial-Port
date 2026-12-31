package top.ribs.scguns.block;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import top.ribs.scguns.init.ModItems;
import top.ribs.scguns.init.ModParticleTypes;
import top.ribs.scguns.Config;

public class BatGuanoLayerBlock extends SnowLayerBlock {
   public BatGuanoLayerBlock(Properties properties) {
      super(properties);
      this.registerDefaultState((BlockState)((BlockState)this.stateDefinition.any()).setValue(LAYERS, 1));
   }

   @Override
   public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state) {
      return new ItemStack((ItemLike)ModItems.BAT_GUANO.get());
   }

   public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean isMoving) {
      super.onPlace(state, world, pos, oldState, isMoving);
      if (!state.is(oldState.getBlock())) {
         world.playSound(null, pos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
      }
   }

   public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
      return super.canSurvive(state, world, pos);
   }

   @Nullable
   public BlockState getStateForPlacement(BlockPlaceContext context) {
      BlockPos pos = context.getClickedPos();
      BlockState blockstate = context.getLevel().getBlockState(pos);
      if (blockstate.is(this)) {
         int layers = (Integer)blockstate.getValue(LAYERS);
         return (BlockState)blockstate.setValue(LAYERS, Math.min(8, layers + 1));
      } else {
         return (BlockState)this.defaultBlockState().setValue(LAYERS, 1);
      }
   }

   protected void createBlockStateDefinition(Builder<Block, BlockState> builder) {
      builder.add(new Property[]{LAYERS});
   }

   /**
    * Natural decay: bat guano layers used to stay in the world forever, so an AFK bat roost slowly
    * covered whole caves. Each random tick removes at most one layer and the last layer removes the
    * block. The block is registered with randomTicks(); guanoDecayChance (0..1) tunes it and 0
    * disables decay. Random ticks only run in loaded, random-ticking chunks, so unloaded areas keep
    * their guano until visited.
    */
   @Override
   public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
      double chance = (Double)Config.COMMON.gameplay.guanoDecayChance.get();
      if (chance <= 0.0 || random.nextDouble() >= chance) {
         return;
      }

      int layers = (Integer)state.getValue(LAYERS);
      if (layers <= 1) {
         level.removeBlock(pos, false);
      } else {
         level.setBlock(pos, (BlockState)state.setValue(LAYERS, layers - 1), 3);
      }
   }

   public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
      if (random.nextInt(10) == 0) {
         double d0 = (double)pos.getX() + 0.5;
         double d1 = (double)pos.getY() + 0.3;
         double d2 = (double)pos.getZ() + 0.5;
         double offsetX = (random.nextDouble() - 0.5) * 0.3;
         double offsetZ = (random.nextDouble() - 0.5) * 0.3;
         double offsetY = random.nextDouble() * 0.1;
         level.addParticle((ParticleOptions)ModParticleTypes.SULFUR_DUST.get(), d0 + offsetX, d1 + offsetY, d2 + offsetZ, 0.0, 0.03, 0.0);
      }
   }
}
