package top.ribs.scguns.client.render.gun;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import top.ribs.scguns.client.handler.GunRenderingHandler;
import top.ribs.scguns.item.attachment.IAttachment;

/**
 * Temporary diagnostic for the "stock renders as a purple block in third person" report.
 *
 * <p>There are two separate places that draw an attachment in third person: the GeckoLib attachment layer
 * ({@code A}, inside {@code AnimatedGunRenderer}) and the held-item path ({@code B}, inside
 * {@code GunRenderingHandler}). Which one wins differs by gun and display context, and the log lines below say
 * exactly that, once per gun + attachment + type + path, so the report can name the failing path instead of being
 * guessed at. Remove once the stock bug is closed.</p>
 */
public final class AttachmentDebugLog {
    private static final Set<String> SEEN = new HashSet<>();

    private AttachmentDebugLog() {
    }

    public static void log(
        String path,
        ItemStack gun,
        ItemStack attachment,
        IAttachment.Type type,
        Vec3 scale,
        boolean hasOverrideModel,
        boolean geckoModelPresent
    ) {
        String gunId = String.valueOf(BuiltInRegistries.ITEM.getKey(gun.getItem()));
        String attachmentId = String.valueOf(BuiltInRegistries.ITEM.getKey(attachment.getItem()));
        String key = path + '|' + gunId + '|' + attachmentId + '|' + type;
        if (!SEEN.add(key)) {
            return;
        }

        top.ribs.scguns.ScorchedGuns.LOGGER.info(
            "[scguns-attach] path={} gun={} attachment={} type={} scale=({}, {}, {}) overrideModel={} geckoModel={}",
            path, gunId, attachmentId, type, scale.x, scale.y, scale.z, hasOverrideModel, geckoModelPresent
        );
    }

    /** Not used at runtime; keeps the import of the renderer class meaningful for readers. */
    static Class<?> owner() {
        return GunRenderingHandler.class;
    }
}
