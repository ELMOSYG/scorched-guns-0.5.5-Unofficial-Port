package top.ribs.scguns.network.message;


import top.ribs.scguns.util.NbtHelper;
import com.mrcrayfish.framework.api.network.MessageContext;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import top.ribs.scguns.common.AmmoContext;
import top.ribs.scguns.common.Gun;
import top.ribs.scguns.common.ReloadType;
import top.ribs.scguns.init.ModSyncedDataKeys;
import top.ribs.scguns.item.GunItem;
import top.ribs.scguns.network.PacketHandler;
import top.ribs.scguns.util.GunAmmo;

public class C2SMessageSwapAmmo {
   public C2SMessageSwapAmmo() {
      super();
   }

   public void encode(C2SMessageSwapAmmo message, FriendlyByteBuf buffer) {
   }

   public C2SMessageSwapAmmo decode(FriendlyByteBuf buffer) {
      return new C2SMessageSwapAmmo();
   }

   public void handle(C2SMessageSwapAmmo message, MessageContext context) {
      context.execute(
         () -> {
            ServerPlayer player = context.getPlayer().map(p -> (ServerPlayer) p).orElse(null);
            if (player != null) {
               ItemStack heldItem = player.getMainHandItem();
               if (heldItem.getItem() instanceof GunItem gunItem) {
                  Gun modifiedGun = gunItem.getModifiedGun(heldItem);
                  Gun.General general = modifiedGun.getGeneral();
                  if (!general.allowsAmmoChange()) {
                     player.sendSystemMessage(Component.translatable("message.scguns.ammo_swap.not_supported").withStyle(ChatFormatting.RED), true);
                  } else if (general.getAvailableAmmoTypes().isEmpty()) {
                     player.sendSystemMessage(Component.translatable("message.scguns.ammo_swap.no_types").withStyle(ChatFormatting.RED), true);
                  } else {
                     int currentAmmo = GunAmmo.get(heldItem);
                     if (currentAmmo > 0 && !player.isCreative()) {
                        Item currentAmmoItem = modifiedGun.getProjectile(heldItem).getItem();

                        assert currentAmmoItem != null;

                        ItemStack ammoStack = new ItemStack(currentAmmoItem, currentAmmo);
                        if (!player.getInventory().add(ammoStack)) {
                           player.drop(ammoStack, false);
                        }
                     }

                     GunAmmo.setOrCreate(heldItem, 0);
                     PacketHandler.getPlayChannel().sendToPlayer(() -> player, new S2CMessageUpdateAmmo(0));
                     // Bound after the magazine write, which re-installed the component: the gun-state
                     // writes below (the new ammo type, the reload flags) must go into the live tag.
                     CompoundTag tag = NbtHelper.getOrCreateTag(heldItem);
                     int currentIndex = general.getCurrentAmmoTypeIndex();
                     int nextIndex = (currentIndex + 1) % general.getAvailableAmmoTypes().size();
                     CompoundTag gunTag = tag.getCompound("Gun");
                     CompoundTag generalTag = gunTag.getCompound("General");
                     generalTag.putInt("CurrentAmmoTypeIndex", nextIndex);
                     gunTag.put("General", generalTag);
                     tag.put("Gun", gunTag);
                     // Do not mutate modifiedGun.getGeneral(): when the stack has no per-stack Gun
                     // tag, getModifiedGun() returns the shared stock definition, and changing its
                     // index would make every other stack of this gun read the new ammo type too.
                     // The stack's own NBT is the source of truth for getProjectile(ItemStack) and
                     // getModifiedGun() rebuilds its cached copy from that NBT.
                     String ammoType = general.getAvailableAmmoTypes().get(nextIndex);
                     String displayName = ammoType;
                     if (ammoType.contains(":")) {
                        displayName = ammoType.substring(ammoType.indexOf(":") + 1);
                     }

                     displayName = displayName.replace("_", " ");
                     String[] words = displayName.split(" ");
                     StringBuilder titleCase = new StringBuilder();

                     for (String word : words) {
                        if (!word.isEmpty()) {
                           titleCase.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1).toLowerCase()).append(" ");
                        }
                     }

                     Component statusMessage = Component.translatable("message.scguns.ammo_swap.changed")
                        .withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(titleCase.toString().trim()).withStyle(ChatFormatting.YELLOW));
                     player.sendSystemMessage(statusMessage, true);
                     AmmoContext ammoContext = Gun.findAmmo(player, modifiedGun.getProjectile(heldItem).getItem());
                     if (!ammoContext.stack().isEmpty() || player.isCreative()) {
                        ModSyncedDataKeys.RELOADING.setValue(player, true);
                        // Fetch a fresh writable tag here. Earlier code kept the tag read before
                        // Gun.findAmmo() -> getProjectile(ItemStack): that used to re-install
                        // CustomData and orphan this tag, so these flags never reached the stack
                        // (and the swap/reload animation never started). Keep this independent of
                        // anything that might have replaced the component since the index write.
                        CompoundTag reloadTag = NbtHelper.getTagForWrite(heldItem);
                        if (reloadTag != null) {
                           reloadTag.putBoolean("IsReloading", true);
                           reloadTag.putBoolean("scguns:IsReloading", true);
                           if (modifiedGun.getReloads().getReloadType() == ReloadType.MANUAL) {
                              reloadTag.putBoolean("IsManualReload", true);
                              reloadTag.putString("scguns:ReloadState", "NONE");
                           } else {
                              reloadTag.putBoolean("InCriticalReloadPhase", true);
                           }
                        }

                        PacketHandler.getPlayChannel().sendToPlayer(() -> player, new S2CMessageReload(true));
                     }
                  }
               }
            }
         }
      );
      context.setHandled(true);
   }
}
