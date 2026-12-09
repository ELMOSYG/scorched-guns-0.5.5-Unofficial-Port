package top.ribs.scguns.common.headshot;

import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/**
 * A rotated box that shrinks with the entity's baby scale, the way {@link ChildHeadshotBox} does for humanoids.
 *
 * <p>{@link RotatedHeadshotBox} (and {@link NoChildRotatedHeadshotBox}) assume one adult shape, so a baby hoglin
 * still got the full adult head box and read as a giant hit area. Scaling the whole box about the feet-centre
 * origin handles the head size, the height above the feet and the forward offset in one go.</p>
 */
public class ChildRotatedHeadshotBox<T extends LivingEntity> extends RotatedHeadshotBox<T> {
    private final double childScale;

    public ChildRotatedHeadshotBox(double headSize, double headYOffset, double headZOffset,
                                   boolean rotatePitch, boolean rotateYaw, double childScale) {
        super(headSize, headYOffset, headZOffset, rotatePitch, rotateYaw);
        this.childScale = childScale;
    }

    public ChildRotatedHeadshotBox(double headWidth, double headHeight, double headYOffset, double headZOffset,
                                   boolean rotatePitch, boolean rotateYaw, double childScale) {
        super(headWidth, headHeight, headYOffset, headZOffset, rotatePitch, rotateYaw);
        this.childScale = childScale;
    }

    @Nullable
    @Override
    public AABB getHeadshotBox(T entity) {
        AABB headBox = super.getHeadshotBox(entity);
        if (headBox == null || !entity.isBaby()) {
            return headBox;
        }

        return new AABB(
            headBox.minX * this.childScale,
            headBox.minY * this.childScale,
            headBox.minZ * this.childScale,
            headBox.maxX * this.childScale,
            headBox.maxY * this.childScale,
            headBox.maxZ * this.childScale
        );
    }
}
