package top.ribs.scguns.common.headshot;

import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import top.ribs.scguns.interfaces.IHeadshotBox;

public class DynamicHeadshotBox<T extends LivingEntity> implements IHeadshotBox<T> {
   private static final double DEFAULT_HEAD_SCALE = 0.6;
   private static final double MIN_HEAD_SIZE = 6.0;
   private static final double MAX_HEAD_SIZE = 12.0;

   public DynamicHeadshotBox() {
      super();
   }

   @Nullable
   public AABB getHeadshotBox(T entity) {
      if (entity == null) {
         return null;
      } else {
         double entityWidth = (double)entity.getBbWidth();
         double entityHeight = (double)entity.getBbHeight();
         double eyeHeight = (double)entity.getEyeHeight();
         double baseHeadSize = Math.max(entityWidth, entityHeight * 0.25) * 0.6;
         double headSizePixels = baseHeadSize * 16.0;
         headSizePixels = Math.max(6.0, Math.min(12.0, headSizePixels));
         return getHeadBox(entity, headSizePixels, eyeHeight);
      }
   }

   @NotNull
   private static <T extends LivingEntity> AABB getHeadBox(T entity, double headSizePixels, double eyeHeight) {
      double headSize = headSizePixels * 0.0625;
      double halfHeadSize = headSize / 2.0;
      AABB headBox = new AABB(-halfHeadSize, 0.0, -halfHeadSize, halfHeadSize, headSize, halfHeadSize);

      // A head at eye height works for humanoids and small quadrupeds, but wide-bodied mobs carry their head out
      // in front and below their eyes: the ravager's model puts it around y 0.5..1.75 and about 1.2 blocks
      // ahead, while its eye height is nearly 1.9 - the box used to float above and behind the actual head, which
      // is why those mobs could not be headshot. Wide bodies get pushed forward and down in proportion to how
      // much wider than a player they are.
      double extraWidth = Math.max(0.0, entity.getBbWidth() - 1.0);
      double forward = extraWidth * 1.2;
      double down = extraWidth * 0.9;
      double headBottom = eyeHeight - headSize * 0.2 - down;
      headBox = headBox.move(0.0, headBottom, 0.0);
      if (forward > 0.0) {
         headBox = headBox.move(Vec3.directionFromRotation(0.0F, entity.yBodyRot).scale(forward));
      }
      if (entity.isBaby()) {
         double babyScale = 0.75;
         Vec3 center = headBox.getCenter();
         headBox = new AABB(
            center.x - halfHeadSize * babyScale,
            center.y - headSize * babyScale * 0.5,
            center.z - halfHeadSize * babyScale,
            center.x + halfHeadSize * babyScale,
            center.y + headSize * babyScale * 0.5,
            center.z + halfHeadSize * babyScale
         );
      }

      return headBox;
   }
}
