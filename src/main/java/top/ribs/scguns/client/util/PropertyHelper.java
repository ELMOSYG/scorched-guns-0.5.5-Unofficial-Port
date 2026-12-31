package top.ribs.scguns.client.util;

import com.mrcrayfish.framework.api.client.FrameworkClientAPI;
import com.mrcrayfish.framework.api.serialize.DataArray;
import com.mrcrayfish.framework.api.serialize.DataNumber;
import com.mrcrayfish.framework.api.serialize.DataObject;
import com.mrcrayfish.framework.api.serialize.DataType;
import java.util.Optional;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import top.ribs.scguns.cache.ObjectCache;
import top.ribs.scguns.client.MetaLoader;
import top.ribs.scguns.common.Gun;
import top.ribs.scguns.common.properties.SightAnimation;
import top.ribs.scguns.item.IMeta;
import top.ribs.scguns.item.attachment.IAttachment;
import top.ribs.scguns.item.attachment.IBarrel;
import top.ribs.scguns.item.attachment.IScope;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import top.ribs.scguns.item.animated.AnimatedGunItem;

public final class PropertyHelper {
   public static final String CACHE_KEY = "properties";
   public static final String MODEL_KEY = "scguns:model";
   public static final String WEAPON_KEY = "scguns:weapon";
   public static final String SCOPE_KEY = "scguns:scope";
   public static final String BARREL_KEY = "scguns:barrel";
   public static final Vec3 GUN_DEFAULT_ORIGIN = new Vec3(8.0, 0.0, 8.0);
   public static final Vec3 ATTACHMENT_DEFAULT_ORIGIN = new Vec3(8.0, 8.0, 8.0);
   public static final Vec3 DEFAULT_SCALE = new Vec3(1.0, 1.0, 1.0);
   public static final Vec3 RED = new Vec3(255.0, 0.0, 0.0);

   public PropertyHelper() {
      super();
   }

   public static void resetCache() {
      ObjectCache.getInstance("properties").reset();
   }

   private static DataObject getCustomData(ItemStack stack) {
      return stack.getItem() instanceof IMeta ? MetaLoader.getInstance().getData(stack.getItem()) : FrameworkClientAPI.getOpenModelData(stack, null, null, 0);
   }

   /**
    * The extra first-person hold offset written by {@code /scguns aimcamera idle ...}.
    *
    * <p>Read from {@code scguns:weapon -> idleHold -> offset}, in the same 1/16 model units as everything else here.
    * Zero when the key is absent, so nothing changes for guns that never set it.</p>
    */
   public static Vec3 getIdleHold(ItemStack stack) {
      Vec3 override = readOverride(stack, "idleHold", "offset");
      return override == null ? Vec3.ZERO : override;
   }

   /**
    * Reads a {@code scguns:weapon -> <section> -> <field>} array written by {@code /scguns aimcamera ...}.
    *
    * <p>These live in the stack's plain custom data, which is deliberately separate from the Framework data the
    * renderer normally reads: the command has to write somewhere a client-side lookup can see immediately, and
    * Framework's model data is not writable from a command.</p>
    */
   public static Vec3 readOverride(ItemStack stack, String section, String field) {
      net.minecraft.world.item.component.CustomData custom =
         stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
      if (custom == null) {
         return null;
      }

      net.minecraft.nbt.CompoundTag root = custom.copyTag();
      if (!root.contains("scguns:weapon", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
         return null;
      }

      net.minecraft.nbt.CompoundTag weapon = root.getCompound("scguns:weapon");
      if (!weapon.contains(section, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
         return null;
      }

      net.minecraft.nbt.CompoundTag node = weapon.getCompound(section);
      if (!node.contains(field, net.minecraft.nbt.Tag.TAG_LIST)) {
         return null;
      }

      net.minecraft.nbt.ListTag list = node.getList(field, net.minecraft.nbt.Tag.TAG_DOUBLE);
      return list.size() < 3 ? null : new Vec3(list.getDouble(0), list.getDouble(1), list.getDouble(2));
   }

   public static Vec3 getScopeCamera(ItemStack stack) {
      DataObject customObject = getCustomData(stack);
      if (customObject.has("scguns:scope", DataType.OBJECT)) {
         DataObject scopeObject = customObject.getDataObject("scguns:scope");
         if (scopeObject.has("camera", DataType.ARRAY)) {
            DataArray cameraArray = scopeObject.getDataArray("camera");
            return arrayToVec3(cameraArray, Vec3.ZERO);
         }
      }

      return ATTACHMENT_DEFAULT_ORIGIN;
   }

   public static Vec3 getIronSightCamera(ItemStack stack, Gun modifiedGun, Vec3 gunOrigin) {
      // A live override written by /scguns aimcamera wins over everything: it is the value being tuned right now.
      Vec3 cameraOverride = readOverride(stack, "ironSight", "camera");
      if (cameraOverride != null) {
         return cameraOverride;
      }


      DataObject ironSightObject = getObjectByPath(stack, "scguns:weapon", "ironSight");
      if (ironSightObject.has("camera", DataType.ARRAY)) {
         DataArray cameraArray = ironSightObject.getDataArray("camera");
         return arrayToVec3(cameraArray, Vec3.ZERO);
      } else {
         // Model-driven camera: a gun model can position its own aiming camera with a bone, which is what the
         // other 1.21.1 port does (TaCZ does the same with its camera bones). Checked before the zoom numbers so a
         // re-authored model needs no offset tuning; the numbers below remain the fallback for every gun without
         // such a bone, so nothing that works today can regress.
         Vec3 fromBone = getCameraBone(stack);
         if (fromBone != null) {
            return fromBone;
         }

         Gun.Modules.Zoom zoom = modifiedGun.getModules().getZoom();
         if (zoom != null) {
            double cameraX = 8.0 - modifiedGun.getModules().getZoom().getXOffset();
            double cameraY = modifiedGun.getModules().getZoom().getYOffset();
            double cameraZ = 8.0 - modifiedGun.getModules().getZoom().getZOffset();
            return new Vec3(cameraX, cameraY, cameraZ);
         } else {
            return Vec3.ZERO;
         }
      }
   }

   public static boolean isLegacyIronSight(ItemStack stack) {
      DataObject ironSightObject = getObjectByPath(stack, "scguns:weapon", "ironSight");
      return !ironSightObject.has("camera", DataType.ARRAY);
   }

   public static Vec3 getModelOrigin(ItemStack stack, Vec3 defaultOrigin) {
      DataObject customObject = getCustomData(stack);
      if (customObject.has("scguns:model", DataType.OBJECT)) {
         DataObject modelObject = customObject.getDataObject("scguns:model");
         if (modelObject.has("origin", DataType.ARRAY)) {
            DataArray originArray = modelObject.getDataArray("origin");
            return arrayToVec3(originArray, defaultOrigin);
         }
      }

      return defaultOrigin;
   }

   public static Vec3 getAttachmentPosition(ItemStack stack, Gun modifiedGun, IAttachment.Type type) {
      if (type == IAttachment.Type.SCOPE) {
         Vec3 scopeOverride = readOverride(stack, "scope", "translation");
         if (scopeOverride != null) {
            return scopeOverride;
         }
      }


      DataObject scopeObject = getObjectByPath(stack, "scguns:weapon", "attachments", type.getSerializeKey());
      if (scopeObject.has("translation", DataType.ARRAY)) {
         DataArray translationArray = scopeObject.getDataArray("translation");
         return arrayToVec3(translationArray, Vec3.ZERO);
      } else {
         Gun.ScaledPositioned positioned = modifiedGun.getAttachmentPosition(type);
         if (positioned != null) {
            double displayX = positioned.getXOffset();
            double displayY = positioned.getYOffset();
            double displayZ = positioned.getZOffset();
            return new Vec3(displayX, displayY, displayZ).add(GUN_DEFAULT_ORIGIN);
         } else {
            return Vec3.ZERO;
         }
      }
   }

   public static Vec3 getAttachmentScale(ItemStack weapon, Gun modifiedGun, IAttachment.Type type) {
      DataObject scopeObject = getObjectByPath(weapon, "scguns:weapon", "attachments", type.getSerializeKey());
      if (scopeObject.has("scale", DataType.ARRAY)) {
         DataArray scaleArray = scopeObject.getDataArray("scale");
         return arrayToVec3(scaleArray, DEFAULT_SCALE);
      } else {
         Gun.ScaledPositioned positioned = modifiedGun.getAttachmentPosition(type);
         return positioned != null ? new Vec3(positioned.getScale(), positioned.getScale(), positioned.getScale()) : DEFAULT_SCALE;
      }
   }

   public static boolean hasMuzzleFlash(ItemStack weapon, Gun modifiedGun) {
      DataObject weaponObject = getObjectByPath(weapon, "scguns:weapon");
      return weaponObject.has("muzzleFlash", DataType.OBJECT) || modifiedGun.getDisplay().getFlash() != null;
   }

   public static Vec3 getMuzzleFlashPosition(ItemStack weapon, Gun modifiedGun) {
      if (Gun.hasAttachmentEquipped(weapon, modifiedGun, IAttachment.Type.BARREL)) {
         ItemStack barrelStack = Gun.getAttachment(IAttachment.Type.BARREL, weapon);
         if (barrelStack.getItem() instanceof IBarrel) {
            DataObject barrelObject = getObjectByPath(barrelStack, "scguns:barrel");
            if (barrelObject.has("muzzleFlash", DataType.OBJECT)) {
               DataObject muzzleObject = barrelObject.getDataObject("muzzleFlash");
               DataArray translationArray = muzzleObject.getDataArray("translation");
               Vec3 muzzlePosition = arrayToVec3(translationArray, Vec3.ZERO);
               Vec3 barrelOrigin = getModelOrigin(barrelStack, ATTACHMENT_DEFAULT_ORIGIN);
               Vec3 barrelPosition = getAttachmentPosition(weapon, modifiedGun, IAttachment.Type.BARREL);
               Vec3 barrelScale = getAttachmentScale(weapon, modifiedGun, IAttachment.Type.BARREL);
               return muzzlePosition.subtract(barrelOrigin).multiply(barrelScale).add(barrelPosition);
            }
         }
      }

      DataObject weaponObject = getObjectByPath(weapon, "scguns:weapon");
      if (weaponObject.has("muzzleFlash", DataType.OBJECT)) {
         DataObject muzzleObject = weaponObject.getDataObject("muzzleFlash");
         DataArray translationArray = muzzleObject.getDataArray("translation");
         return arrayToVec3(translationArray, Vec3.ZERO);
      } else {
         Gun.Positioned muzzleFlash = modifiedGun.getDisplay().getFlash();
         if (muzzleFlash != null) {
            double displayX = muzzleFlash.getXOffset();
            double displayY = muzzleFlash.getYOffset();
            double displayZ = muzzleFlash.getZOffset();
            return new Vec3(displayX, displayY, displayZ).add(GUN_DEFAULT_ORIGIN);
         } else {
            return Vec3.ZERO;
         }
      }
   }

   public static Vec3 getMuzzleFlashScale(ItemStack weapon, Gun modifiedGun) {
      DataObject weaponObject = getObjectByPath(weapon, "scguns:weapon");
      if (weaponObject.has("muzzleFlash", DataType.OBJECT)) {
         DataObject muzzleObject = weaponObject.getDataObject("muzzleFlash");
         if (muzzleObject.has("scale", DataType.ARRAY)) {
            DataArray scaleArray = muzzleObject.getDataArray("scale");
            return arrayToVec3(scaleArray, DEFAULT_SCALE);
         } else {
            return DEFAULT_SCALE;
         }
      } else {
         Gun.Display.Flash muzzleFlash = modifiedGun.getDisplay().getFlash();
         if (muzzleFlash != null) {
            double scale = muzzleFlash.getSize();
            return new Vec3(scale, scale, 1.0);
         } else {
            return DEFAULT_SCALE;
         }
      }
   }

   public static boolean isUsingBarrelMuzzleFlash(ItemStack barrel) {
      DataObject customObject = getObjectByPath(barrel, "scguns:barrel");
      return customObject.has("muzzleFlash", DataType.OBJECT);
   }

   public static SightAnimation getSightAnimations(ItemStack weapon, Gun modifiedGun) {
      if (Gun.hasAttachmentEquipped(weapon, modifiedGun, IAttachment.Type.SCOPE)) {
         ItemStack scopeStack = Gun.getScopeStack(weapon);
         if (scopeStack.getItem() instanceof IScope scope) {
            DataObject scopeObject = getObjectByPath(scopeStack, "scguns:scope");
            if (scopeObject.get("sightAnimation") instanceof DataObject sightObject) {
               return objectToSightAnimation(sightObject);
            }
         }
      }

      DataObject customObject = getObjectByPath(weapon, "scguns:weapon", "ironSight");
      return customObject.get("sightAnimation") instanceof DataObject sightObject ? objectToSightAnimation(sightObject) : SightAnimation.DEFAULT;
   }

   public static double getViewportFov(ItemStack weapon, Gun modifiedGun) {
      if (Gun.hasAttachmentEquipped(weapon, modifiedGun, IAttachment.Type.SCOPE)) {
         ItemStack scopeStack = Gun.getScopeStack(weapon);
         DataObject customObject = getObjectByPath(scopeStack, "scguns:scope");
         if (customObject.has("viewportFov", DataType.NUMBER)) {
            return Mth.clamp(customObject.getDataNumber("viewportFov").asDouble(), 1.0, 100.0);
         }
      }

      DataObject customObject = getObjectByPath(weapon, "scguns:weapon", "ironSight");
      return customObject.has("viewportFov", DataType.NUMBER) ? Mth.clamp(customObject.getDataNumber("viewportFov").asDouble(), 1.0, 100.0) : 0.0;
   }

   private static SightAnimation objectToSightAnimation(DataObject object) {
      ObjectCache cache = ObjectCache.getInstance("properties");
      Optional<SightAnimation> cachedValue = cache.get(object.getId());
      return cachedValue.orElseGet(() -> cache.store(object.getId(), () -> {
            SightAnimation.Builder builder = SightAnimation.builder();
            getOptionalString(object, "viewportCurve").ifPresent(s -> builder.setViewportCurve(Easings.byName(s)));
            getOptionalString(object, "sightCurve").ifPresent(s -> builder.setSightCurve(Easings.byName(s)));
            getOptionalString(object, "fovCurve").ifPresent(s -> builder.setFovCurve(Easings.byName(s)));
            getOptionalString(object, "aimTransformCurve").ifPresent(s -> builder.setAimTransformCurve(Easings.byName(s)));
            return builder.build();
         }));
   }

   private static Optional<String> getOptionalString(DataObject src, String key) {
      return src.has(key, DataType.STRING) ? Optional.ofNullable(src.getDataString(key).asString()) : Optional.empty();
   }

   public static DataObject getObjectByPath(ItemStack stack, String... path) {
      DataObject result = getCustomData(stack);

      for (String key : path) {
         if (!result.has(key, DataType.OBJECT)) {
            return DataObject.EMPTY;
         }

         result = result.getDataObject(key);
      }

      return result;
   }

   public static Vec3 arrayToVec3(DataArray array, Vec3 defaultValue) {
      if (array.length() != 3) {
         return defaultValue;
      } else {
         ObjectCache cache = ObjectCache.getInstance("properties");
         Optional<Vec3> cachedValue = cache.get(array.getId());
         return cachedValue.orElseGet(() -> cache.store(array.getId(), () -> {
               if (array.values().stream().allMatch(entry -> entry.getType() == DataType.NUMBER)) {
                  double x = ((DataNumber)array.get(0)).asDouble();
                  double y = ((DataNumber)array.get(1)).asDouble();
                  double z = ((DataNumber)array.get(2)).asDouble();
                  return new Vec3(x, y, z);
               } else {
                  return defaultValue;
               }
            }));
      }
   }

   /** Camera bone names, highest priority first. */
   private static final String[] CAMERA_BONES = {
         "camera_aim", "aim_camera", "iron_sight_camera", "camera"
      };

   private static final Map<String, Vec3> CAMERA_BONE_CACHE = new HashMap<String, Vec3>();

   /** When each cache entry was written, so a re-exported model is picked up without restarting the game. */
      private static final Map<String, Long> CAMERA_BONE_STAMP = new HashMap<String, Long>();

      /** One report per gun id per session: the 1 s cache TTL must not turn a missing bone into log spam. */
      private static final Set<String> CAMERA_BONE_REPORTED = new HashSet<String>();

   private static final long CAMERA_BONE_TTL_MS = 1000L;

   /**
    * The aiming camera position recorded in the gun model, or {@code null} when it has no camera bone.
    *
    * <p>A bone lets the camera follow the model instead of hand-tuned numbers: move the bone in the model and the
    * sight lines up. Anything unreadable returns null, so the zoom fallback still applies.</p>
    */
   private static Vec3 getCameraBone(ItemStack stack) {
      if (!(stack.getItem() instanceof AnimatedGunItem gun)) {
         return null;
      }

      String id = gun.getGunID();
      if (id == null) {
         return null;
      }

      Long stamped = CAMERA_BONE_STAMP.get(id);
      if (stamped != null && CAMERA_BONE_CACHE.containsKey(id)
            && System.currentTimeMillis() - stamped < CAMERA_BONE_TTL_MS) {
         return CAMERA_BONE_CACHE.get(id);
      }

      Vec3 result = null;
      try {
         ResourceLocation location = ResourceLocation.fromNamespaceAndPath("scguns", "geo/item/gun/" + id + ".geo.json");
         var resource = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(location);
         if (resource.isPresent()) {
            try (BufferedReader reader = new BufferedReader(
                  new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8))) {
               JsonObject json = GsonHelper.parse(reader);
               JsonArray geometries = GsonHelper.getAsJsonArray(json, "minecraft:geometry", null);
               if (geometries != null && geometries.size() > 0) {
                  JsonArray bones = GsonHelper.getAsJsonArray(geometries.get(0).getAsJsonObject(), "bones", null);
                  if (bones != null) {
                     for (String wanted : CAMERA_BONES) {
                        for (int i = 0; i < bones.size() && result == null; i++) {
                           JsonObject bone = bones.get(i).getAsJsonObject();
                           if (!wanted.equals(GsonHelper.getAsString(bone, "name", ""))) {
                              continue;
                           }
                           JsonArray pivot = GsonHelper.getAsJsonArray(bone, "pivot", null);
                           if (pivot != null && pivot.size() >= 3) {
                              // The caller subtracts GUN_DEFAULT_ORIGIN from whatever this returns, so a bone
                              // position has to be expressed in that same space: add the origin's x/z back (its y
                              // is zero) and the subtraction leaves exactly the bone pivot.
                              Vec3 origin = GUN_DEFAULT_ORIGIN;
                              // The Y axis runs the other way in a geo file: pivots there are written with the
                              // model's own up as negative (an ordinary gun body sits at about -6.75), while this
                              // offset is consumed in the same space as the zoom fallback, where a larger number
                              // means higher. Using the pivot as-is dropped the aim camera towards the floor.
                              result = new Vec3(pivot.get(0).getAsDouble() + origin.x,
                                                -pivot.get(1).getAsDouble() + origin.y,
                                                pivot.get(2).getAsDouble() + origin.z);
                                 if (CAMERA_BONE_REPORTED.add(id)) {
                                    top.ribs.scguns.ScorchedGuns.LOGGER.info(
                                          "CAMERA BONE HIT: {} -> bone '{}' pivot {}",
                                          id, wanted, result);
                                 }
                           }
                        }
                        if (result != null) {
                           break;
                        }
                     }
                  }
               }
            }
         }
      } catch (Throwable ignored) {
         // No bone camera then; the zoom fallback decides.
      }

      if (result == null && CAMERA_BONE_REPORTED.add(id)) {
         top.ribs.scguns.ScorchedGuns.LOGGER.info(
               "CAMERA BONE MISS: {} -> no {} bone, falling back to zoom offsets",
               id, String.join("/", CAMERA_BONES));
      }

      CAMERA_BONE_CACHE.put(id, result);
      CAMERA_BONE_STAMP.put(id, System.currentTimeMillis());
      return result;
   }
}
