package top.ribs.scguns.client.render.gun.animated;

import top.ribs.scguns.Config;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import top.ribs.scguns.item.animated.AnimatedGunItem;

public class AttachmentRenderer extends GeoRenderLayer<AnimatedGunItem> {
   protected ItemStack currentItemStack;
   private static ResourceLocation model_resource = null;
   private static ResourceLocation texture_resource = null;
   private static ItemStack itemStack = null;

   public AttachmentRenderer(GeoRenderer entityRendererIn) {
      super(entityRendererIn);
   }

   public void updateAttachment(ItemStack attachmentStack) {
      itemStack = attachmentStack;
      // 0.5.5 built the path from Item#toString. 1.21 changed that to the full registry
      // name ("scguns:long_scope"), which is not a valid resource path, so the attachment
      // model and texture were never found. The working 1.21.1 port takes the namespace
      // and path from the registry key instead, which resolves to the same files 0.5.5
      // shipped (geo/item/attachment/<path>.geo.json, textures/animated/attachment/<path>.png).
      ResourceLocation attachmentId = BuiltInRegistries.ITEM.getKey(attachmentStack.getItem());
      String attachmentPath = attachmentId.getPath();
      ResourceLocation model = ResourceLocation.fromNamespaceAndPath(attachmentId.getNamespace(),
         "geo/item/attachment/" + attachmentPath + ".geo.json");
      ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(attachmentId.getNamespace(),
         "textures/animated/attachment/" + attachmentPath + ".png");

      // Not every attachment has a GeckoLib model: stocks are plain item models and the gun's own geo carries a
      // built-in bone for them. Rendering such an item through this layer asked for a geo file that does not exist,
      // and GeckoLib answers a missing geo with its placeholder model - the purple/black block seen on krauser and
      // soul_drummer in third person (their attachment data lists a stock slot, which is why this ran at all).
      // Only take over when both files really ship; otherwise the built-in bone is used as before.
      if (!this.resourceExists(model) || !this.resourceExists(texture)) {
         model_resource = null;
         texture_resource = null;
         return;
      }

      model_resource = model;
      texture_resource = texture;
   }

   /** Whether a client resource (geo model or texture) actually exists in the loaded packs. */
   private boolean resourceExists(ResourceLocation location) {
      return Minecraft.getInstance().getResourceManager().getResource(location).isPresent();
   }

   public void renderForBone(
      PoseStack poseStack,
      AnimatedGunItem animatable,
      GeoBone bone,
      RenderType renderType,
      MultiBufferSource bufferSource,
      VertexConsumer buffer,
      float partialTick,
      int packedLight,
      int packedOverlay
   ) {
      if (model_resource != null && texture_resource != null && itemStack != null) {
         // 1.20.1: Item.toString() was the registry path. 1.21 returns "scguns:<path>",
         // which as a full-match regex never matches a bone name.
         ResourceLocation heldItemId = BuiltInRegistries.ITEM.getKey(itemStack.getItem());
         String heldItemPath = heldItemId == null ? "" : heldItemId.getPath();
         AnimatedGunModel focusModel = new AnimatedGunModel(model_resource);
         ResourceLocation focusModelModelResource = model_resource;
         // entityCutoutNoCull, not entityTranslucent. With Iris shaders the translucent pass is drawn
         // separately and does not occlude, so a scope's solid body let the world show through it ("seeing
         // through the sight"). Cutout keeps alpha-tested pixels writing depth, which suits these models:
         // their alpha is essentially 0 or 255 apart from anti-aliased edges. The scope's full-screen overlay
         // and vignette are drawn elsewhere and stay blended - they are soft gradients and alpha testing would
         // destroy them.
         // Translucent blending is what vanilla expects (the scope lens is a soft gradient), but shader
         // packs draw entity translucency in a separate pass that does not occlude, so the sight's solid body
         // lets the world through. Cutout keeps alpha-tested pixels writing depth and fixes that, at the cost of
         // the lens reading as solid - so it is opt-in rather than the default.
         RenderType focusModelRenderLayer = Config.CLIENT.display.sightsUseCutout.get()
            ? RenderType.entityCutoutNoCull(texture_resource)
            : RenderType.entityTranslucent(texture_resource);
         if (bone.getName().matches("attachment_bone") && !bone.getName().matches(heldItemPath) && itemStack != null) {
            this.getRenderer()
               .reRender(
                  focusModel.getBakedModel(focusModelModelResource),
                  poseStack,
                  bufferSource,
                  animatable,
                  focusModelRenderLayer,
                  bufferSource.getBuffer(focusModelRenderLayer),
                  partialTick,
                  packedLight,
                  OverlayTexture.NO_OVERLAY,
                  // GeckoLib 4.6+ takes one packed ARGB colour instead of four floats.
                  FastColor.ARGB32.colorFromFloat(1.0F, 1.0F, 1.0F, 1.0F)
               );
         }
      }
   }
}
