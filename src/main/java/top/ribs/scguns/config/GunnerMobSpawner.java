package top.ribs.scguns.config;



import net.minecraft.resources.ResourceLocation;
import top.ribs.scguns.util.NbtHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.EventBusSubscriber.Bus;
import top.ribs.scguns.common.Gun;
import top.ribs.scguns.entity.ai.AIType;
import top.ribs.scguns.entity.ai.GunAttackGoal;
import top.ribs.scguns.entity.player.GunTier;
import top.ribs.scguns.entity.player.PlayerGunProgression;
import top.ribs.scguns.init.ModTags;
import top.ribs.scguns.compat.guardvillagers.GuardGunAttackGoal;
import top.ribs.scguns.compat.guardvillagers.GuardVillagersCompat;
import top.ribs.scguns.entity.ai.MobGunFire;
import top.ribs.scguns.item.GunItem;
import top.ribs.scguns.util.GunCurseUtil;
import top.ribs.scguns.util.MobGunDurability;
import top.ribs.scguns.util.GunAmmo;

@EventBusSubscriber(
   modid = "scguns",
   bus = Bus.GAME
)
public class GunnerMobSpawner {
   public static final ResourceLocation GUN_FOLLOW_RANGE_MODIFIER_UUID = ResourceLocation.fromNamespaceAndPath("scguns", "modifier/" + java.util.UUID.randomUUID());
   /**
    * Vanilla zombie-family types that may still roll a progression gunner, at half the normal
    * progression chance. Zombified piglins and scguns' zombified hornlins are thematic gunners
    * with their own configured chance and are deliberately not in this set.
    */
   private static final Set<EntityType<?>> HALVED_CHANCE_ZOMBIE_GUNNERS = Set.of(
      EntityType.ZOMBIE, EntityType.ZOMBIE_VILLAGER, EntityType.HUSK, EntityType.DROWNED
   );

   public GunnerMobSpawner() {
      super();
   }

   @SubscribeEvent
   public static void onSpecialSpawn(FinalizeSpawnEvent event) {
      if (GunMobValues.enabled) {
         // Vanilla zombies call reinforcements when hurt. Those reinforcements used to roll for a
         // gun again, so each reinforcement could become a fresh gunner and keep the chain going.
         // Reinforcements stay ordinary zombies; naturally spawned zombies can still be gunners
         // (at a halved chance, see below).
         if (event.getSpawnType() == MobSpawnType.REINFORCEMENT) {
            return;
         }

         // A mob a structure (or a command) placed is not fair game: those spawns carry hand-picked gear, and
         // replacing it takes the author's intent away even when the item is vanilla. Natural spawns, spawners,
         // raids and patrols still get gunners as before.
         if (!GunMobValues.armStructureSpawns
            && (event.getSpawnType() == MobSpawnType.STRUCTURE || event.getSpawnType() == MobSpawnType.COMMAND)) {
            return;
         }

         LivingEntity entity = event.getEntity();
         if (entity instanceof PathfinderMob mob) {
            if (entity.getType().is(ModTags.Entities.GUNNER)) {
               GunnerMobConfig.MobGunnerData gunnerData = GunnerMobConfig.getGunnerData(entity.getType());
               if (gunnerData != null) {
                  if (!(entity.getRandom().nextFloat() >= gunnerData.spawnChance())) {
                     mob.addTag("MobGunner");
                     mob.addTag("ThematicGunner");
                  }
               } else {
                  Player nearestPlayer = entity.level().getNearestPlayer(entity, 64.0);
                  if (nearestPlayer != null) {
                     PlayerGunProgression progression = PlayerGunProgression.get(nearestPlayer);
                     List<GunTier> availableTiers = progression.getAvailableMobTiers();
                     boolean hasValidTiers = false;

                     for (GunTier tier : availableTiers) {
                        if (TieredWeaponConfig.hasTierWeapons(tier)) {
                           hasValidTiers = true;
                           break;
                        }
                     }

                     double spawnChance = GunMobValues.getGunnerSpawnChance(entity.level().getDifficulty());
                     if (HALVED_CHANCE_ZOMBIE_GUNNERS.contains(entity.getType())) {
                        spawnChance *= 0.5D;
                     }
                     if (hasValidTiers && (double)entity.getRandom().nextFloat() < spawnChance) {
                        mob.addTag("MobGunner");
                        mob.addTag("ProgressionGunner");
                     }
                  }
               }
            }
         }
      }
   }

   @SubscribeEvent
   public static void onLivingEquipmentChange(LivingEquipmentChangeEvent event) {
      if (event.getEntity() instanceof PathfinderMob mob) {
         ItemStack heldItem = mob.getMainHandItem();
         if (heldItem.getItem() instanceof GunItem) {
            reassessWeaponGoal(mob);
         }
      }
   }

   @SubscribeEvent
   public static void onLivingUpdate(EntityTickEvent.Post event) {
      if (event.getEntity() instanceof PathfinderMob mob) {
         if (mob instanceof AbstractPiglin abstractPiglin && abstractPiglin.level().dimension() == Level.OVERWORLD && abstractPiglin.tickCount % 20 == 0) {
            ItemStack helmet = abstractPiglin.getItemBySlot(EquipmentSlot.HEAD);
            if (helmet.is(ModTags.Items.GAS_MASK)) {
               abstractPiglin.setImmuneToZombification(true);
            } else {
               abstractPiglin.setImmuneToZombification(false);
            }
         }

         // A guard's equipment arrives with its loot table, which can land on the same tick or a tick after the
         // entity joins the level. Re-check the first two seconds so a gun the loot table handed out still gets
         // its AI whatever the ordering was.
         if (mob.tickCount <= 40 && mob.tickCount % 5 == 0 && GuardVillagersCompat.isGuard(mob)
            && mob.getMainHandItem().getItem() instanceof GunItem && !hasGunAttackGoal(mob)) {
            reassessWeaponGoal(mob);
         }

         if (mob.tickCount < 2) {
            ItemStack heldItem = mob.getMainHandItem();
            if (GunMobValues.enabled) {
               if (mob.getTags().contains("MobGunner") && !(heldItem.getItem() instanceof GunItem)) {
                  // Empty hands always qualify. Vanilla weapons qualify too: a vindicator's axe, a
                  // pillager's crossbow and a piglin's sword are what those mobs spawn with, so an
                  // empty-hand-only rule would keep them from ever becoming gunners. Other mods' weapons
                  // are left alone, which is what stopped a mage tower vindicator losing its own blade.
                  if (canTakeGunOver(heldItem)) {
                     if (mob.getTags().contains("ThematicGunner")) {
                        equipThematicGun(mob);
                     } else if (mob.getTags().contains("ProgressionGunner")) {
                        equipProgressionGun(mob);
                     }
                  }
               }
               // Guards are no longer armed from code; a guard holding a gun (from Guard Villagers'
               // equipment loot table, a player, or a command) only needs its gun AI, which is what
               // this branch adds. The gun itself is never put back once it is gone.



               if (mob.getMainHandItem().getItem() instanceof GunItem) {
                  reassessWeaponGoal(mob);
               }
            }
         }
      }
   }

   /**
    * Whether a gun may take the place of {@code heldItem}.
    *
    * <p>Empty hands always qualify. Vanilla weapons qualify while {@code replaceVanillaWeapons} is on: a
    * vindicator's axe, a pillager's crossbow and a piglin's sword are what those mobs spawn with, so an
    * empty-hand-only rule kept them from ever becoming gunners. Items from other mods stay untouched, which is
    * what stopped a mage tower vindicator from losing its own quest blade. {@code replaceExistingWeapons}
    * overrides both rules for packs that want the old behaviour.</p>
    */
   private static boolean canTakeGunOver(ItemStack heldItem) {
      if (GunMobValues.replaceExistingWeapons || heldItem.isEmpty()) {
         return true;
      }

      if (!GunMobValues.replaceVanillaWeapons) {
         return false;
      }

      return heldItem.getItem().builtInRegistryHolder().key().location().getNamespace().equals("minecraft");
   }
   private static void equipThematicGun(PathfinderMob mob) {
      GunnerMobConfig.MobGunnerData gunnerData = GunnerMobConfig.getGunnerData(mob.getType());
      if (gunnerData != null) {
         Item gun = gunnerData.getRandomWeapon(mob.getRandom());
         if (gun == null) {
            return;
         }

         AIType aiType = AIType.values()[mob.getRandom().nextInt(AIType.values().length)];
         boolean elite = (double)mob.getRandom().nextFloat() < GunMobValues.eliteChance && GunMobValues.elitesEnabled;
         int aiLevel = gunnerData.aiDifficulty() + (elite ? 1 : 0);
         if (elite) {
            mob.addTag("EliteGunner");
            mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
         } else {
            // weapon_drop_chance was parsed out of gunner_mobs.json and then never applied (HANDOFF
            // section 82): every thematic gunner dropped its gun at the vanilla mob rate instead of the
            // configured one. Elites above keep 0.0 on purpose - their gun never drops.
            mob.setDropChance(EquipmentSlot.MAINHAND, gunnerData.weaponDropChance());
         }

         for (GunnerMobConfig.ArmorPiece armorPiece : gunnerData.allowedArmor()) {
            if (mob.getRandom().nextFloat() < armorPiece.spawnChance()) {
               String var9 = armorPiece.slot();

               EquipmentSlot slot = switch (var9) {
                  case "head" -> EquipmentSlot.HEAD;
                  case "chest" -> EquipmentSlot.CHEST;
                  case "legs" -> EquipmentSlot.LEGS;
                  case "feet" -> EquipmentSlot.FEET;
                  default -> null;
               };
               if (slot != null && (GunMobValues.replaceExistingArmor || mob.getItemBySlot(slot).isEmpty())) {
                  mob.setItemSlot(slot, new ItemStack(armorPiece.item()));
               }
            }
         }

         if (!mob.level().isClientSide && !hasGunAttackGoal(mob)) {
            ItemStack modifiedGun = createModifiedGun(mob, gun);
            // A guard gets the guard goal, not the raider one: reloading, firing range, the friendly-fire test and the
            // aiming pose all live in GuardGunAttackGoal, and the raider goal reads its magazine from the gun's NBT -
            // which a gun handed out by an equipment loot table does not carry, so it refilled instantly and the guard
            // never visibly reloaded.
            if (GuardVillagersCompat.isGuard(mob)) {
               mob.goalSelector.addGoal(2, new GuardGunAttackGoal<>(mob, modifiedGun, aiLevel, GuardVillagersCompat.accuracy()));
            } else {
               mob.goalSelector.addGoal(2, new GunAttackGoal<>(mob, modifiedGun, 1.2F, aiType, aiLevel));
            }
            mob.addTag("GunAttackAssigned");
         }

         ItemStack modifiedGun = createModifiedGun(mob, gun);
         GunCurseUtil.applyCurseIfRoll(modifiedGun, mob.getRandom());
                  if (!(mob.getMainHandItem().getItem() instanceof GunItem)
            && canTakeGunOver(mob.getMainHandItem())) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, modifiedGun);
         }
         extendFollowRange(mob);
      }
   }

   private static void equipProgressionGun(PathfinderMob mob) {
      Player nearestPlayer = mob.level().getNearestPlayer(mob, 64.0);
      if (nearestPlayer != null) {
         PlayerGunProgression progression = PlayerGunProgression.get(nearestPlayer);
         List<GunTier> availableTiers = progression.getAvailableMobTiers();
         if (!availableTiers.isEmpty()) {
            boolean isElite = (double)mob.getRandom().nextFloat() < GunMobValues.eliteChance && GunMobValues.elitesEnabled;
            List<GunTier> validTiers = new ArrayList<>();

            for (GunTier tier : availableTiers) {
               if (isElite) {
                  if (EliteTierConfig.hasEliteData(tier)) {
                     validTiers.add(tier);
                  }
               } else if (TieredWeaponConfig.hasTierWeapons(tier)) {
                  validTiers.add(tier);
               }
            }

            if (!validTiers.isEmpty()) {
               float rand = mob.getRandom().nextFloat();
               GunTier selectedTier;
               if (rand < 0.6F) {
                  int index = mob.getRandom().nextInt(Math.max(1, validTiers.size() / 2));
                  selectedTier = validTiers.get(index);
               } else if (rand < 0.9F && validTiers.size() > 1) {
                  int midStart = validTiers.size() / 3;
                  int midEnd = validTiers.size() * 2 / 3;
                  if (midEnd <= midStart) {
                     midEnd = midStart + 1;
                  }

                  if (midEnd >= validTiers.size()) {
                     midEnd = validTiers.size() - 1;
                  }

                  int index = midStart + mob.getRandom().nextInt(midEnd - midStart + 1);
                  selectedTier = validTiers.get(index);
               } else {
                  int index = Math.max(0, validTiers.size() - 1 - mob.getRandom().nextInt(Math.max(1, validTiers.size() / 3)));
                  selectedTier = validTiers.get(index);
               }

               Item gun;
               if (isElite) {
                  EliteTierConfig.EliteData eliteData = EliteTierConfig.getEliteData(selectedTier);
                  if (eliteData == null) {
                     return;
                  }

                  gun = eliteData.getRandomWeapon(mob.getRandom());
                  if (gun == null) {
                     return;
                  }

                  mob.addTag("EliteGunner");
                  mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);

                  for (EliteTierConfig.ArmorPiece armorPiece : eliteData.armor()) {
                     if (mob.getRandom().nextFloat() < armorPiece.chance()) {
                        String var13 = armorPiece.slot();

                        EquipmentSlot slot = switch (var13) {
                           case "head" -> EquipmentSlot.HEAD;
                           case "chest" -> EquipmentSlot.CHEST;
                           case "legs" -> EquipmentSlot.LEGS;
                           case "feet" -> EquipmentSlot.FEET;
                           default -> null;
                        };
                        if (slot != null && (GunMobValues.replaceExistingArmor || mob.getItemBySlot(slot).isEmpty())) {
                           mob.setItemSlot(slot, new ItemStack(armorPiece.item()));
                        }
                     }
                  }
               } else {
                  gun = TieredWeaponConfig.getRandomWeaponForTier(selectedTier, mob.getRandom());
                  if (gun == null) {
                     return;
                  }
               }

               AIType aiType = AIType.values()[mob.getRandom().nextInt(AIType.values().length)];
               int aiLevel = 2 + (isElite ? 1 : 0);
               if (!mob.level().isClientSide && !hasGunAttackGoal(mob)) {
                  ItemStack modifiedGun = createModifiedGun(mob, gun);
                  mob.goalSelector.addGoal(2, new GunAttackGoal<>(mob, modifiedGun, 1.2F, aiType, aiLevel));
                  mob.addTag("GunAttackAssigned");
               }

               ItemStack modifiedGun = createModifiedGun(mob, gun);
               GunCurseUtil.applyCurseIfRoll(modifiedGun, mob.getRandom());
                        if (!(mob.getMainHandItem().getItem() instanceof GunItem)
            && canTakeGunOver(mob.getMainHandItem())) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, modifiedGun);
         }
               extendFollowRange(mob);
            }
         }
      }
   }

   @SubscribeEvent
   public static void onEntityJoinWorld(EntityJoinLevelEvent event) {
      if (GunMobValues.enabled) {
         if (event.getEntity() instanceof PathfinderMob mob) {
            mob.removeTag("GunAttackAssigned");
            ItemStack heldItem = mob.getMainHandItem();
            if (heldItem.getItem() instanceof GunItem) {
               reassessWeaponGoal(mob);
            } else {
               // Nothing is armed from code any more: guards get their gun from Guard Villagers' equipment
               // loot table (data/guardvillagers/loot_table/entities/guard_armor.json), so there is no second
               // system filling the same hand.
               resetFollowRange(mob);
            }
         }
      }
   }

   /**
    * Whether the mob already has gun AI. The Guard Villagers compat adds
    * {@link GuardGunAttackGoal} instead of {@link GunAttackGoal}, so it has to count here - otherwise
    * {@link #reassessWeaponGoal} would add the hostile raider AI to a guard that already has its own.
    */
   public static boolean hasGunAttackGoal(PathfinderMob mob) {
      return mob.goalSelector.getAvailableGoals().stream().anyMatch(goal -> {
         return goal.getGoal() instanceof GunAttackGoal
            || goal.getGoal() instanceof GuardGunAttackGoal;
      });
   }


   /**
    * Gives a mob its gun AI if it does not have it yet.
    *
    * <p>A goal lives in the in-memory {@code goalSelector}, not in the entity's saved data, so unloading a chunk and
    * coming back leaves a gunner with its vanilla goals again - a zombie walks up and punches, a skeleton draws a bow
    * it does not have. This method runs on join for exactly that reason, so it has to be allowed to repair a raid
    * member as well. It used to return early for anything tagged {@code RaidMember_}, which meant raid henchmen were
    * the one group nothing ever fixed: they lost their AI on the first chunk reload and never got it back.</p>
    *
    * <p>Raid members do record the profile they were spawned with in an {@code AI_<TYPE>} tag, and tags are saved
    * with the entity, so the repaired goal keeps the firing style its raid config asked for instead of a random one.
    * The goal sits at priority 0 because a vanilla mob registers its own attack goal at 2 or later, and equal
    * priorities run in registration order - the vanilla goal is always registered first, so a tie at 2 is a loss.</p>
    */
   public static void reassessWeaponGoal(PathfinderMob mob) {
      if (mob.level().isClientSide || hasGunAttackGoal(mob)) {
         return;
      }

      ItemStack heldItem = mob.getMainHandItem();

      // Mounts and unarmed members carry nothing to shoot with; giving them a gun goal would just leave them
      // standing at range with a sword.
      if (!(heldItem.getItem() instanceof GunItem)) {
         return;
      }
      if (MobGunFire.isOsborneRound(heldItem)) {
         // Osborne-slug guns are disabled for mob shooters (servants, guards and raiders alike).
         resetFollowRange(mob);
         return;
      }

      AIType aiType = AIType.values()[mob.getRandom().nextInt(AIType.values().length)];
      int aiDifficulty = mob.getRandom().nextInt(4) + 1;

      for (String tag : mob.getTags()) {
         if (tag.startsWith("AI_")) {
            try {
               aiType = AIType.valueOf(tag.substring(3));
            } catch (IllegalArgumentException ignored) {
               // An addon may write a profile this build does not know; the random one is a fine fallback.
            }
         }
      }

      if (GuardVillagersCompat.isGuard(mob)) {
         // A guard armed by anything other than this config's data file - a command, another mod, a
         // player handing it a gun - still gets the guard's own gun AI, built from the gun it is
         // actually holding so it fights at that gun's ideal range (HANDOFF section 82.14). It also
         // gets resetFollowRange rather than the raiders' extendFollowRange below: a guard with a
         // 64 block follow range abandons the village it exists to defend (section 82).
         GunnerMobConfig.MobGunnerData guardData = GunnerMobConfig.getGunnerData(mob.getType());
         mob.goalSelector.addGoal(
            2,
            new GuardGunAttackGoal(mob, heldItem, guardData != null ? guardData.aiDifficulty() : 1, GuardVillagersCompat.accuracy())
         );
         mob.addTag("GunAttackAssigned");
         resetFollowRange(mob);
         return;
      }

      mob.goalSelector.addGoal(0, new GunAttackGoal<>(mob, heldItem, 1.2F, aiType, aiDifficulty));
      mob.addTag("GunAttackAssigned");
      extendFollowRange(mob);
   }

   private static ItemStack createModifiedGun(PathfinderMob mob, Item gun) {
      ItemStack gunStack = new ItemStack(gun);
      // `getTagForWrite` returns null for a stack that has no custom data yet, and this stack was just
      // created - so the ammo pre-fill below never ran, and every wild gunner (pillager, vindicator,
      // piglin, ...) carried a gun with no custom data at all (HANDOFF section 81). The mob's own
      // getAmmoCount then read 0, so its first move on acquiring a target was a reload instead of a shot.
      // The two sibling copies of this pattern - RaidManager.createModifiedGun and
      // EntityEquipmentConfig - were fixed in section 13; this third one was missed.
      if (gun instanceof GunItem gunItem) {
         Gun gunModified = gunItem.getModifiedGun(gunStack);
         GunAmmo.setOrCreate(gunStack, mob.getRandom().nextInt(gunModified.getReloads().getMaxAmmo()));
      }

      // A gunner's gun spawns worn, the way the mod's own equipment files already handle it (HANDOFF section
      // 82.31). Every code-driven path - thematic gunners, progression gunners, Guard Villagers guards - handed
      // out a fresh ItemStack, so a gun pried off one of them was factory new, while the JSON-driven mobs
      // (data/scguns/entity/equipment/*.json, 0.2 - 0.6) had always been worn. Firing does not wear a mob's gun
      // either - there is no hurtAndBreak anywhere in the mob fire path - so nothing ever brought it down.
      MobGunDurability.roll(gunStack, mob.getRandom());

      return gunStack;
   }

   public static void extendFollowRange(PathfinderMob mob) {
      if (mob.getAttribute(Attributes.FOLLOW_RANGE) != null) {
         double additionalRange = 64.0 - mob.getAttribute(Attributes.FOLLOW_RANGE).getBaseValue();
         AttributeModifier modifier = new AttributeModifier(GUN_FOLLOW_RANGE_MODIFIER_UUID, additionalRange, Operation.ADD_VALUE);
         if (!mob.getAttribute(Attributes.FOLLOW_RANGE).hasModifier(modifier.id())) {
            mob.getAttribute(Attributes.FOLLOW_RANGE).addPermanentModifier(modifier);
         }
      }
   }

   public static void resetFollowRange(PathfinderMob mob) {
      if (mob.getAttribute(Attributes.FOLLOW_RANGE) != null) {
         mob.getAttribute(Attributes.FOLLOW_RANGE).removeModifier(GUN_FOLLOW_RANGE_MODIFIER_UUID);
      }
   }
}
