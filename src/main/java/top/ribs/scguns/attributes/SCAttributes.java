package top.ribs.scguns.attributes;


import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

public class SCAttributes {
   public static final DeferredRegister<Attribute> ATTRIBUTES = DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, "scguns");
   public static final DeferredHolder<Attribute, Attribute> PROJECTILE_SPEED = ATTRIBUTES.register(
      "projectile_speed", () -> new RangedAttribute("attribute.scguns.projectile_speed", 1.0, 0.01, 100.0).setSyncable(true)
   );
   public static final DeferredHolder<Attribute, Attribute> ADDITIONAL_BULLET_DAMAGE = ATTRIBUTES.register(
      "additional_bullet_damage", () -> new RangedAttribute("attribute.scguns.additional_bullet_damage", 0.0, -1000.0, 10000.0).setSyncable(true)
   );
   public static final DeferredHolder<Attribute, Attribute> RELOAD_SPEED = ATTRIBUTES.register(
      "reload_speed", () -> new RangedAttribute("attribute.scguns.reload_speed", 1.0, 0.01, 1000.0).setSyncable(true)
   );
   public static final DeferredHolder<Attribute, Attribute> BULLET_DAMAGE_MULTIPLIER = ATTRIBUTES.register(
      "bullet_damage_multiplier", () -> new RangedAttribute("attribute.scguns.bullet_damage_multiplier", 1.0, 0.0, 1000.0).setSyncable(true)
   );
   public static final DeferredHolder<Attribute, Attribute> SPREAD_MULTIPLIER = ATTRIBUTES.register(
      "spread_multiplier", () -> new RangedAttribute("attribute.scguns.spread_multiplier", 1.0, 0.0, 1000.0).setSyncable(true)
   );
   /** Multiplier applied to bullet and beam damage taken by this entity. Every living entity has it, so a
    * data pack, KubeJS or /attribute can tune it per entity type without any config of ours. */
   public static final DeferredHolder<Attribute, Attribute> BULLET_RESISTANCE = ATTRIBUTES.register(
      "bullet_resistance",
      () -> new RangedAttribute("attribute.scguns.bullet_resistance", 1.0, 0.0, 10.0).setSyncable(true));

   /**
    * Extra chance, 0..1, that a shot jams for this shooter. Added on top of the gun's own {@code jamChance},
    * its attachment modifiers and the durability / Gun Rust rules, so a data pack, KubeJS or {@code /attribute}
    * can make any entity's guns less (or more) reliable without touching item data.
    */
   public static final DeferredHolder<Attribute, Attribute> GUN_JAM_CHANCE = ATTRIBUTES.register(
      "gun_jam_chance",
      () -> new RangedAttribute("attribute.scguns.gun_jam_chance", 0.0, 0.0, 1.0).setSyncable(true));

   public SCAttributes() {
      super();
   }
}
