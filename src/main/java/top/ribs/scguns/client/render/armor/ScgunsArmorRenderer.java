package top.ribs.scguns.client.render.armor;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

/**
 * Base for the mod's GeckoLib armor renderers, with one fix for villager-shaped wearers.
 *
 * <p>The geo models are authored around a player head: 8 px tall. Guard Villagers' guard head is
 * {@code addBox(-4, -10, -4, 8, 10, 8)} at {@code PartPose.offset(0, 1, 0)} - 10 px tall and one pixel higher -
 * so a player-sized helmet sits on the upper part of it and the face pokes through the armour. Guard Villagers solves
 * this for vanilla armour with its own {@code GuardArmorModel} head cube, which GeckoLib never sees.</p>
 *
 * <p>Rather than build a second set of models, the head bone is simply moved up 2 px, which is where the guard head
 * sits relative to a player's. No stretching: the geo models keep their authored proportions.</p>
 */
public abstract class ScgunsArmorRenderer<T extends Item & GeoItem> extends GeoArmorRenderer<T> {
    /** Pixels up, in model space, that a villager-shaped head sits above a player's. */
    private static final float VILLAGER_HEAD_SHIFT_Y = 2.0F;

    protected ScgunsArmorRenderer(GeoModel<T> model) {
        super(model);
    }

    @Override
    protected void applyBaseTransformations(HumanoidModel<?> baseModel) {
        super.applyBaseTransformations(baseModel);

        if (this.currentSlot != EquipmentSlot.HEAD || this.head == null || !isVillagerHeaded(this.currentEntity)) {
            return;
        }

        this.head.updatePosition(
            this.head.getPosX(),
            this.head.getPosY() + VILLAGER_HEAD_SHIFT_Y,
            this.head.getPosZ()
        );
    }

    /**
     * Villager-shaped wearers: Guard Villagers' guards, plus vanilla villagers should they ever wear armour. Matched by
     * registry name so the class stays loadable without Guard Villagers installed.
     */
    private static boolean isVillagerHeaded(Entity entity) {
        if (entity == null) {
            return false;
        }

        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (id == null) {
            return false;
        }

        return "guardvillagers".equals(id.getNamespace()) || id.getPath().contains("villager");
    }
}
