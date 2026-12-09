package top.ribs.scguns.common.headshot;

import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import top.ribs.scguns.interfaces.IHeadshotBox;

/**
 * A head box measured from the entity model itself by {@code tools/gen_headshot_boxes.py}.
 *
 * <p>Values are in model pixels: {@code width}/{@code height} as the head cube's size, {@code bottomPx} as its
 * distance above the feet (the renderer's fixed +24 px translation), and {@code forwardPx} as how far in front of
 * the entity centre it hangs (the model's -Z side). The final {@code scale} is the renderer's own
 * {@code scale()} factor, which shrinks a few models - the villager's 0.9375, for example - and babies get the
 * usual half scale on top of it.</p>
 */
public class ModelHeadshotBox<T extends LivingEntity> implements IHeadshotBox<T> {
    private final double widthPx;
    private final double heightPx;
    private final double bottomPx;
    private final double forwardPx;
    private final double modelScale;

    public ModelHeadshotBox(double widthPx, double heightPx, double bottomPx, double forwardPx, double modelScale) {
        this.widthPx = widthPx;
        this.heightPx = heightPx;
        this.bottomPx = bottomPx;
        this.forwardPx = forwardPx;
        this.modelScale = modelScale;
    }

    @Nullable
    @Override
    public AABB getHeadshotBox(T entity) {
        if (entity == null) {
            return null;
        }

        double factor = this.modelScale * (entity.isBaby() ? 0.5 : 1.0);
        double halfWidth = this.widthPx * factor / 32.0;
        double bottom = this.bottomPx * factor / 16.0;
        double top = bottom + this.heightPx * factor / 16.0;
        AABB box = new AABB(-halfWidth, bottom, -halfWidth, halfWidth, top, halfWidth);

        double forward = this.forwardPx * factor / 16.0;
        if (Math.abs(forward) > 1.0E-4) {
            box = box.move(Vec3.directionFromRotation(0.0F, entity.yBodyRot).scale(forward));
        }

        return box;
    }

    @NotNull
    @Override
    public String toString() {
        return "ModelHeadshotBox[w=" + this.widthPx + ", h=" + this.heightPx + ", bottom=" + this.bottomPx
            + ", forward=" + this.forwardPx + ", scale=" + this.modelScale + "]";
    }
}
