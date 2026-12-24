package top.ribs.scguns.common;

import net.minecraft.util.RandomSource;

/**
 * Shared burst cadence for non-player gun AI (maid compat, Guard Villagers compat).
 *
 * <p>Automatic and other non-{@code burst}-mode guns fire a short 3-8 shot burst and then pause
 * 10-20 ticks instead of holding the trigger forever. Guns authored with
 * {@code fireMode = scguns:burst} keep their own {@code burstAmount} and {@code burstCooldown},
 * with a random 10-20 tick extra pause so the cadence does not become perfectly metronomic.</p>
 *
 * <p>The returned pause is an <b>additional</b> delay: callers add it to the last shot's normal fire
 * cooldown so the pause begins only after that cooldown has finished. Taking {@code max(rate, pause)}
 * made the pause disappear on slow semi-automatic guns whose fire interval was already longer than it.</p>
 */
public final class GunBurstPolicy {
   public static final int BURST_MIN = 3;
   public static final int BURST_MAX = 8;
   public static final int PAUSE_MIN = 10;
   public static final int PAUSE_MAX = 20;
   public static final int EXTRA_PAUSE_MIN = 10;
   public static final int EXTRA_PAUSE_MAX = 20;

   private GunBurstPolicy() {
   }

   public static boolean isBurstMode(Gun gun) {
      if (gun == null || gun.getGeneral() == null) {
         return false;
      }
      FireMode mode = gun.getGeneral().getFireMode();
      return mode != null && FireMode.BURST.id().equals(mode.id());
   }

   /** Number of shots in the next burst. BURST guns use their authored size when it is positive. */
   public static int nextBurstSize(Gun gun, RandomSource random) {
      return nextBurstSize(gun, random, BURST_MIN, BURST_MAX);
   }

   /**
    * Configurable variant used by the maid compat. BURST guns still keep their authored size; all
    * other fire modes use the inclusive {@code minShots..maxShots} range.
    */
   public static int nextBurstSize(Gun gun, RandomSource random, int minShots, int maxShots) {
      if (isBurstMode(gun) && gun.getGeneral().getBurstAmount() > 0) {
         return gun.getGeneral().getBurstAmount();
      }
      int low = Math.max(1, Math.min(minShots, maxShots));
      int high = Math.max(1, Math.max(minShots, maxShots));
      return low + random.nextInt(high - low + 1);
   }

   /**
    * Ticks to pause after the last shot of a burst. BURST guns use their authored cooldown plus
    * the default 10-20 tick extra; all other modes use a plain random 10-20 tick pause.
    */
   public static int pauseAfterBurst(Gun gun, RandomSource random) {
      return pauseAfterBurst(gun, random, PAUSE_MIN, PAUSE_MAX);
   }

   /**
    * Configurable variant used by the maid compat: the inclusive pause range is used both as the
    * pause after an ordinary burst and as the extra pause added to an authored BURST cooldown.
    */
   public static int pauseAfterBurst(Gun gun, RandomSource random, int minPause, int maxPause) {
      int low = Math.max(0, Math.min(minPause, maxPause));
      int high = Math.max(0, Math.max(minPause, maxPause));
      int pause = low + random.nextInt(high - low + 1);
      if (isBurstMode(gun) && gun.getGeneral().getBurstCooldown() > 0) {
         return gun.getGeneral().getBurstCooldown() + pause;
      }
      return pause;
   }
}
