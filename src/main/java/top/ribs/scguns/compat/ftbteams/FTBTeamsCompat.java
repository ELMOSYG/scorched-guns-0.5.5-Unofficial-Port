package top.ribs.scguns.compat.ftbteams;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.neoforged.fml.ModList;

import java.util.UUID;
import java.util.Objects;

/**
 * Optional FTB Teams compatibility for turret ally checks.
 *
 * <p>FTB Teams keeps its own party membership (it is not reflected in vanilla scoreboard teams),
 * so {@code owner.isAlliedTo(target)} alone does not protect another player in the same FTB
 * party. Callers must guard with {@link #isLoaded()} before entering this class, following the
 * same lazy class-loading pattern as {@code GuardVillagersCompat}.</p>
 */
public final class FTBTeamsCompat {
    public static final String MOD_ID = "ftbteams";

    private FTBTeamsCompat() {
    }

    /** True when FTB Teams is installed. Call this before touching FTB API types. */
    public static boolean isLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    /**
     * True when both players share the same effective FTB team - a party team for all of its
     * members, or the same personal team for the same player. Two different solo players are
     * in different teams and return false. Returns false if the FTB manager is not ready yet.
     */
    public static boolean arePlayersInSameTeam(UUID first, UUID second) {
        if (first == null || second == null) {
            return false;
        }
        if (first.equals(second)) {
            return true;
        }
        try {
            var api = FTBTeamsAPI.api();
            if (api == null) {
                return false;
            }
            if (api.isManagerLoaded()) {
                return api.getManager().arePlayersInSameTeam(first, second);
            }
            // On a remote client the dedicated-server team manager does not exist; use the synced
            // client team snapshot instead. KnownClientPlayer.teamId() is the effective team id
            // (party team for party members, personal team for solo players), so comparing it gives
            // the same result as TeamManager#arePlayersInSameTeam on the server.
            if (api.isClientManagerLoaded()) {
                var clientManager = api.getClientManager();
                if (clientManager == null || !clientManager.isValid()) {
                    return false;
                }
                var firstPlayer = clientManager.getKnownPlayer(first);
                var secondPlayer = clientManager.getKnownPlayer(second);
                if (firstPlayer.isEmpty() || secondPlayer.isEmpty()) {
                    return false;
                }
                UUID firstTeam = firstPlayer.get().teamId();
                UUID secondTeam = secondPlayer.get().teamId();
                return firstTeam != null && Objects.equals(firstTeam, secondTeam);
            }
        } catch (Throwable ignored) {
            // Optional integration: a half-initialised/absent manager must never break turret ticks.
        }
        return false;
    }

    /**
     * Whether FTB Teams knows this UUID as a player. Server: the TeamManager's known-player map
     * (includes offline players); client: the synced KnownClientPlayer list. Used to recognise an
     * owner UUID that was read from a Goety servant without the owner entity being loaded.
     */
    public static boolean isKnownPlayer(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        try {
            var api = FTBTeamsAPI.api();
            if (api == null) {
                return false;
            }
            if (api.isManagerLoaded()) {
                return api.getManager().getKnownPlayerTeams().containsKey(playerId);
            }
            if (api.isClientManagerLoaded()) {
                var clientManager = api.getClientManager();
                return clientManager != null && clientManager.isValid()
                    && clientManager.getKnownPlayer(playerId).isPresent();
            }
        } catch (Throwable ignored) {
            // Optional integration: never let a half-initialised manager break gameplay logic.
        }
        return false;
    }
}
