package top.ribs.scguns.util;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Monster;
import net.neoforged.fml.ModList;
import top.ribs.scguns.compat.ftbteams.FTBTeamsCompat;
import top.ribs.scguns.compat.guardvillagers.GuardVillagersCompat;

import java.util.UUID;

/**
 * Shared "is this target an ally of the shooter?" test for redirected gun effects (chain lightning
 * and similar one-to-many effects that do not go through ProjectileEntity.onHitEntity).
 *
 * <p>The direct projectile path already has some friendly-fire rules, but effects that pick extra
 * targets themselves (LightningProjectileEntity.findNextTarget) used to take every nearby living
 * entity. That chained the player's own servants/pets, same-owner Goety servants and same-team
 * allies. This helper resolves ownership chains through OwnableEntity (Goety's Owned servants,
 * TamableAnimal pets, Viventrum, ...), scoreboard teams, Guard Villagers' guard/villager/golem
 * rules, and the old mob rule that a Monster shooter should not hit its own kind.</p>
 */
public final class GunAllyHelper {
   private GunAllyHelper() {
   }

    public static boolean isFriendly(Entity shooter, Entity target) {
        if (shooter == null || target == null || shooter == target) {
            return false;
        }

        if (isFtbTeammate(shooter, target)) {
            return true;
        }

        if (shooter.isAlliedTo(target) || target.isAlliedTo(shooter)) {
            return true;
        }

      // Guards consider their owner, other guards, villagers and iron golems allies.
      if (GuardVillagersCompat.isFriendlyShot(shooter, target)) {
         return true;
      }

      // Resolve ownership chains: a Goety servant's root owner is its player, so the player, the
      // player's other servants, tamed pets and teammates' root owners all resolve to the same
      // owner (or an allied player/team).
      Entity shooterRoot = rootOwner(shooter);
      Entity targetRoot = rootOwner(target);
      if (shooterRoot == targetRoot) {
         return true;
      }
      if (shooterRoot != null && targetRoot != null
         && (shooterRoot.isAlliedTo(targetRoot) || targetRoot.isAlliedTo(shooterRoot))) {
         return true;
      }

      // Preserve the direct-hit mob rule: Monsters and TamableAnimals do not hurt their own kind.
      if ((shooter instanceof Monster || shooter instanceof TamableAnimal)
         && shooter.getType() == target.getType()) {
         return true;
      }

        return false;
    }

    /**
     * True when shooter and target resolve to two different players in the same FTB Teams
     * party/team. Handles a player directly, a projectile owned by a player, Goety servants
     * (OwnableEntity chain) and projectile-owning servants. Returns false when FTB Teams is not
     * installed or either side is not rooted at a player; same-player is not a "teammate" here
     * (own pets/servants are already covered by {@link #isFriendly(Entity, Entity)}).
     */
    public static boolean isFtbTeammate(Entity shooter, Entity target) {
        if (shooter == null || target == null || !ModList.get().isLoaded("ftbteams")) {
            return false;
        }
        UUID shooterOwner = resolveRootOwnerId(shooter);
        UUID targetOwner = resolveRootOwnerId(target);
        if (shooterOwner == null || targetOwner == null || shooterOwner.equals(targetOwner)) {
            return false;
        }
        return FTBTeamsCompat.arePlayersInSameTeam(shooterOwner, targetOwner);
    }

    /**
     * Owner-UUID variant for projectiles whose owner is not currently an online Player entity
     * (e.g. turret rounds whose owner is offline). The target's root player still comes from
     * the OwnableEntity chain; the FTB team manager can answer by UUID for known players.
     */
    public static boolean isFtbTeammate(UUID ownerId, Entity target) {
        if (ownerId == null || target == null || !ModList.get().isLoaded("ftbteams")) {
            return false;
        }
        UUID targetOwner = resolveRootOwnerId(target);
        if (targetOwner == null || targetOwner.equals(ownerId)) {
            return false;
        }
        return FTBTeamsCompat.arePlayersInSameTeam(ownerId, targetOwner);
    }

    /**
     * Resolve the root owner UUID through projectile ownership, OwnableEntity.getOwner(), and
     * owner-UUID accessors. The UUID fallback is important on a remote client: Goety's
     * OwnableEntity.getOwner() uses the synced owner entity id and returns null when that owner is
     * outside the client's entity tracking range, while getOwnerId() (Goety) / getOwnerUUID()
     * (tame animals) still carries the synced UUID. The server can also have the owner offline;
     * the UUID still lets FTB Teams identify the party. Returns null for an unowned entity.
     */
    public static UUID resolveRootOwnerId(Entity entity) {
        Entity current = entity;
        for (int depth = 0; depth < 8 && current != null; depth++) {
            if (current instanceof Player player) {
                return player.getUUID();
            }
            Entity next = null;
            if (current instanceof Projectile projectile) {
                next = projectile.getOwner();
            } else if (current instanceof OwnableEntity ownable) {
                next = ownable.getOwner();
            }
            if (next != null && next != current) {
                current = next;
                continue;
            }
            UUID directOwner = ownerUuidFromAccessors(current);
            if (directOwner != null) {
                return directOwner;
            }
            // Keep parity with rootOwner's Iron's Spells / summoner-API fallback.
            try {
                Object summoner = current.getClass().getMethod("getSummoner").invoke(current);
                if (summoner instanceof Entity entitySummoner && entitySummoner != current) {
                    current = entitySummoner;
                    continue;
                }
            } catch (ReflectiveOperationException | SecurityException ignored) {
                // No summoner API: this is the end of the ownership chain.
            }
            return null;
        }
        return null;
    }

    /** Read a basic owner UUID without needing the owner entity to be loaded. */
    private static UUID ownerUuidFromAccessors(Entity entity) {
        for (String methodName : new String[]{"getOwnerId", "getOwnerUUID"}) {
            try {
                Object value = entity.getClass().getMethod(methodName).invoke(entity);
                if (value instanceof UUID uuid) {
                    return uuid;
                }
            } catch (ReflectiveOperationException | SecurityException ignored) {
                // Try the next conventional accessor.
            }
        }
        return null;
    }

    /**
    * Walks OwnableEntity#getOwner (Goety Owned servants / tamed animals) and optional summoner APIs
    * (Iron's Spells' getSummoner) up to the root owner. Returns the entity itself when unowned.
    */
    public static Entity rootOwner(Entity entity) {
        Entity current = entity;
      for (int depth = 0; depth < 8 && current != null; depth++) {
         Entity next = null;
         if (current instanceof OwnableEntity ownable) {
            LivingEntity owner = ownable.getOwner();
            if (owner != null && owner != current) {
               next = owner;
            }
         }
         if (next == null) {
            try {
               Object summoner = current.getClass().getMethod("getSummoner").invoke(current);
               if (summoner instanceof Entity entitySummoner && entitySummoner != current) {
                  next = entitySummoner;
               }
            } catch (ReflectiveOperationException | SecurityException ignored) {
               // The entity has no summoner API: it is the root owner itself.
            }
         }
         if (next == null) {
            return current;
         }
         current = next;
      }
        return current;
    }

    /**
     * Fast variant used by area-effect traps (e.g. ShockCoil) that do not have a shooter or
     * team context: true when the target itself is a player or is owned, directly or through
     * another owned entity, by a player. Only OwnableEntity is followed here (Goety's Owned
     * servants, tamed animals, etc.); this avoids the reflective getSummoner probe of
     * {@link #rootOwner(Entity)} on every candidate entity during a block-entity tick.
     */
    public static boolean isPlayerOwned(Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity instanceof Player) {
            return true;
        }
        UUID ownerId = resolveRootOwnerId(entity);
        if (ownerId == null) {
            return false;
        }
        // Online/loaded player entity (server or integrated singleplayer authority).
        if (entity.level() != null && entity.level().getPlayerByUUID(ownerId) != null) {
            return true;
        }
        // Offline/far owner: FTB Teams' known-player map carries the team/player data by UUID.
        return ModList.get().isLoaded("ftbteams") && FTBTeamsCompat.isKnownPlayer(ownerId);
    }
}
