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
        Player shooterPlayer = rootPlayer(shooter);
        Player targetPlayer = rootPlayer(target);
        if (shooterPlayer == null || targetPlayer == null || shooterPlayer == targetPlayer) {
            return false;
        }
        return FTBTeamsCompat.arePlayersInSameTeam(shooterPlayer.getUUID(), targetPlayer.getUUID());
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
        Player targetPlayer = rootPlayer(target);
        if (targetPlayer == null || targetPlayer.getUUID().equals(ownerId)) {
            return false;
        }
        return FTBTeamsCompat.arePlayersInSameTeam(ownerId, targetPlayer.getUUID());
    }

    /** Resolve the root player through projectile owner and OwnableEntity ownership links. */
    private static Player rootPlayer(Entity entity) {
        Entity current = entity;
        for (int depth = 0; depth < 8 && current != null; depth++) {
            if (current instanceof Player player) {
                return player;
            }
            if (current instanceof Projectile projectile) {
                Entity owner = projectile.getOwner();
                if (owner == null || owner == current) {
                    return null;
                }
                current = owner;
                continue;
            }
            if (current instanceof OwnableEntity ownable) {
                LivingEntity owner = ownable.getOwner();
                if (owner == null || owner == current) {
                    return null;
                }
                current = owner;
                continue;
            }
            return null;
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
        Entity current = entity;
        for (int depth = 0; depth < 8 && current != null; depth++) {
            if (current instanceof Player) {
                return true;
            }
            if (!(current instanceof OwnableEntity ownable)) {
                return false;
            }
            LivingEntity owner = ownable.getOwner();
            if (owner == null || owner == current) {
                return false;
            }
            current = owner;
        }
        return false;
    }
}
