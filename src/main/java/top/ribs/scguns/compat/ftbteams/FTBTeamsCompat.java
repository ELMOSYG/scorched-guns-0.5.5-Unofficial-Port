package top.ribs.scguns.compat.ftbteams;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.neoforged.fml.ModList;

import java.util.UUID;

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
            return api.isManagerLoaded() && api.getManager().arePlayersInSameTeam(first, second);
        } catch (Throwable ignored) {
            // Optional integration: a half-initialised/absent manager must never break turret ticks.
            return false;
        }
    }
}
