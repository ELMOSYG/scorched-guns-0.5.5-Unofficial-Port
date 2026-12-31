package top.ribs.scguns;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.EnumValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;
import org.apache.commons.lang3.tuple.Pair;
import top.ribs.scguns.client.SwayType;
import top.ribs.scguns.client.render.crosshair.DotRenderMode;
import top.ribs.scguns.client.screen.ButtonAlignment;

public class Config {
   static final ModConfigSpec clientSpec;
   public static final Config.Client CLIENT;
   static final ModConfigSpec commonSpec;
   public static final Config.Common COMMON;
   static final ModConfigSpec serverSpec;
   public static final Config.Server SERVER;

   public Config() {
      super();
   }

   public static void saveClientConfig() {
      clientSpec.save();
   }

   /**
    * A client-only option read from code that can also run on a <b>server</b> (HANDOFF section 81).
    *
    * <p>The dedicated server never loads {@code scguns-client.toml}, and NeoForge throws for that:
    * {@code ConfigValue.get()} -&gt; {@code getRaw()} -&gt;
    * {@code Preconditions.checkState(loadedConfig != null, "Cannot get config value before config is
    * loaded.")}. Forge 1.20.1 returned the default instead, so 0.5.5 could read a client option from
    * server code harmlessly - which is why the port crashed where the original did not. Inside
    * {@code AIGunEvent.performGunAttack} that throw happened <b>before</b>
    * {@code GunAttackGoal.consumeAmmo}, so a gunner's magazine never went down, the AI never reached its
    * reload branch, and the server died with "Ticking entity".</p>
    *
    * <p>Everything that reads {@link #CLIENT} outside the {@code client} package must go through here;
    * on a client - and in single player, where the client half is loaded in the same JVM - the real value
    * is returned, and on a dedicated server the option's default is, which is what Forge used to
    * return.</p>
    */
   public static <T> T clientOr(ConfigValue<T> value) {
      return clientSpec.isLoaded() ? value.get() : value.getDefault();
   }

   static {
      Pair<Config.Client, ModConfigSpec> clientSpecPair = new Builder().configure(Config.Client::new);
      clientSpec = (ModConfigSpec)clientSpecPair.getRight();
      CLIENT = (Config.Client)clientSpecPair.getLeft();
      Pair<Config.Common, ModConfigSpec> commonSpecPair = new Builder().configure(Config.Common::new);
      commonSpec = (ModConfigSpec)commonSpecPair.getRight();
      COMMON = (Config.Common)commonSpecPair.getLeft();
      Pair<Config.Server, ModConfigSpec> serverSpecPair = new Builder().configure(Config.Server::new);
      serverSpec = (ModConfigSpec)serverSpecPair.getRight();
      SERVER = (Config.Server)serverSpecPair.getLeft();
   }

   public static class AggroMobs {
      public final BooleanValue enabled;
      public final DoubleValue unsilencedRange;
      public final DoubleValue aggroChance;
      public final DoubleValue chainAggroChance;
      public final DoubleValue chainAggroRadius;
      public final ConfigValue<List<? extends String>> exemptEntities;

      public AggroMobs(Builder builder) {
         super();
         builder.comment("Properties relating to mob aggression from gunfire").push("aggro_mobs");
         this.enabled = builder.comment("If true, hostile mobs may become aggressive when guns are fired nearby.").define("enabled", true);
         this.unsilencedRange = builder.comment("Range in which hostile mobs may detect and react to unsilenced gunfire.")
            .defineInRange("unsilencedRange", 20.0, 0.0, Double.MAX_VALUE);
         this.aggroChance = builder.comment("Chance (0.0 to 1.0) that a hostile mob will target the shooter when detecting gunfire.")
            .defineInRange("aggroChance", 0.25, 0.0, 1.0);
         this.chainAggroChance = builder.comment("Chance (0.0 to 1.0) that nearby mobs of the same type will also aggro when one becomes hostile.")
            .defineInRange("chainAggroChance", 0.5, 0.0, 1.0);
         this.chainAggroRadius = builder.comment("Radius in which chain aggro effects can spread to similar mobs.")
            .defineInRange("chainAggroRadius", 8.0, 0.0, 32.0);
         this.exemptEntities = builder.comment(
               "LEGACY: Entities that will not aggro from gunfire. Use the 'scguns:aggro_from_guns' entity tag for better mod compatibility."
            )
            .defineList("exemptMobs", Collections.emptyList(), o -> true);
         builder.pop();
      }
   }

   public static class Blind {
      public final Config.EffectCriteria criteria;
      public final BooleanValue blindMobs;

      public Blind(Builder builder) {
         super();
         builder.comment("Blinding properties of stun grenades").push("blind");
         this.criteria = new Config.EffectCriteria(builder, 15.0, 220, 10, 170.0, 0.75, true);
         this.blindMobs = builder.comment("If true, hostile mobs will be unable to target entities while they are blinded by a stun grenade.")
            .define("blindMobs", true);
         builder.pop();
      }
   }

   public static class Client {
      public final Config.Sounds sounds;
      public final Config.Display display;
      public final Config.Particle particle;
      public final Config.Controls controls;
      public final Config.Experimental experimental;
      public final BooleanValue hideConfigButton;
      public final EnumValue<ButtonAlignment> buttonAlignment;

      // Player-side feel: audio and screen effects. Moved out of the server config, which used to own them.
      public final IntValue alphaOverlay;
      public final IntValue alphaFadeThreshold;
      public final DoubleValue soundPercentage;
      public final IntValue soundFadeThreshold;
      public final DoubleValue ringVolume;
      public final BooleanValue enableCameraRecoil;

      /** Player preference: aim by toggle instead of by holding. Client-side so each player picks their own. */
      public final BooleanValue toggleADS;

      public Client(Builder builder) {
         super();
         builder.push("client");
         this.sounds = new Config.Sounds(builder);
         this.display = new Config.Display(builder);
         this.particle = new Config.Particle(builder);
         this.controls = new Config.Controls(builder);
         this.experimental = new Config.Experimental(builder);
         builder.pop();
         this.hideConfigButton = builder.comment("If enabled, hides the config button from the backpack screen").define("hideConfigButton", false);
         this.buttonAlignment = builder.comment("The alignment of the buttons in the backpack inventory screen")
            .defineEnum("buttonAlignment", ButtonAlignment.RIGHT);
         this.toggleADS = builder.comment(
               "If true, aiming down sights toggles instead of holding the button.",
               "A player preference, so it lives in the client config instead of the server's.")
            .define("toggleADS", false);
         this.alphaOverlay = builder.comment("Transparency of the blinded overlay.")
            .defineInRange("alphaOverlay", 255, 0, 255);
         this.alphaFadeThreshold = builder.comment("Overlay alpha starts fading at this value.")
            .defineInRange("alphaFadeThreshold", 40, 0, Integer.MAX_VALUE);
         this.soundPercentage = builder.comment("Volume multiplier on most sounds while deafened.")
            .defineInRange("soundPercentage", 0.05, 0.0, 1.0);
         this.soundFadeThreshold = builder.comment("Ticks after which the ringing fades out and other sounds fade back in.")
            .defineInRange("soundFadeThreshold", 90, 0, Integer.MAX_VALUE);
         this.ringVolume = builder.comment("Volume of the ringing sound while deafened.")
            .defineInRange("ringVolume", 1.0, 0.0, 1.0);
         this.enableCameraRecoil = builder.comment("If true, firing pushes the camera.")
            .define("enableCameraRecoil", true);
      }
   }

   public static class Common {
      public final Config.Gameplay gameplay;
      public final Config.Network network;
      public final Config.GunnerMobs gunnerMobs;
      public final Config.BayonetCharge bayonetCharge;
      public final Config.AggroMobs aggroMobs;
      public final Config.FleeingMobs fleeingMobs;
         public final Config.StunGrenades stunGrenades;
      public final Config.ProjectileSpread projectileSpread;
      public final Config.Gunsmith Gunsmith;
      public final Config.ExoSuitCores exoSuitCores;
      public final Config.Raids raids;
      public final Config.Compat compat;

      public Common(Builder builder) {
         super();
         builder.push("common");
         this.gameplay = new Config.Gameplay(builder);
         this.network = new Config.Network(builder);
         this.gunnerMobs = new Config.GunnerMobs(builder);
         this.bayonetCharge = new Config.BayonetCharge(builder);
         this.aggroMobs = new Config.AggroMobs(builder);
         this.fleeingMobs = new Config.FleeingMobs(builder);
            this.stunGrenades = new Config.StunGrenades(builder);
         this.projectileSpread = new Config.ProjectileSpread(builder);
         this.Gunsmith = new Config.Gunsmith(builder);
         this.exoSuitCores = new Config.ExoSuitCores(builder);
         this.raids = new Config.Raids(builder);
         this.compat = new Config.Compat(builder);
         builder.pop();
      }
   }

   /**
    * Options for the optional integrations (HANDOFF section 82). They only do anything when the other
    * mod is installed - the values are plain before that, which is why they are not hidden behind a
    * separate config file.
    */
   public static class Compat {
      public final DoubleValue guardGunAccuracy;
      /** Whether a gunshot can disable a shield held by a non-player mob. */
      public final BooleanValue gunsBreakMobShields;
      /** Whether Spartan Shields of stronger materials resist being shot out of a hand. */
      public final BooleanValue spartanShieldMaterialBreakChance;
      public final DoubleValue guardGunMoveSpeed;
      public final DoubleValue guardGunMaxRange;
      public final BooleanValue guardFriendlyFire;
      public final DoubleValue guardFriendlyFireCheckValue;
      public final BooleanValue guardGunCrouchWhenShooting;
      public final BooleanValue guardGunCrouchWhenReloading;

      public Compat(Builder builder) {
         builder.comment("Options for the optional mod integrations").push("compat");
         this.guardGunAccuracy = builder.comment(
               new String[]{
                  "How accurate a Guard Villagers guard is with a scorched gun (higher is more accurate).",
                  "The mod's own gunner mobs use 1.2 (TACTICAL) to 2.5; a guard is a trained shot, so 3.5",
                  "matches the standalone 1.20.1 guard compat this replaces."
               }
            )
            .defineInRange("guard_gun_accuracy", 3.5, 0.1, 10.0);
         // HANDOFF section 82.19. Guard Villagers' own goals walk a guard at 0.6 of its movement speed
         // attribute (Guard$GuardMeleeGoal's constants are 0.6 and 0.65), while the guard gun AI this compat
         // ports asked for 1.0 - the mob's full attribute speed - so an armed guard crossed the village at
         // nearly twice the pace of the same guard holding a sword. The AI now uses Guard Villagers' own two
         // numbers, and this is the multiplier on top of them for players who want a different pace.
         this.gunsBreakMobShields = builder.comment(
               "Allow gunfire to knock a shield out of a non-player mob's hands.",
               "Mobs that raise shields (Guard Villagers guards, skeletons given shields by other mods) often",
               "drive that shield with their own logic, so knocking it away can disturb their AI. Left off by",
               "default; turn it on in packs where mobs holding shields are otherwise unbreakable.")
            .define("guns_break_mob_shields", false);

         this.spartanShieldMaterialBreakChance = builder.comment(
               "Scale a Spartan shield's chance of being shot out of the hand by its material.",
               "Spartan Shields Unofficial builds every shield from a tier, and the only material-dependent",
               "property visible from outside is durability. Its shields run from 104 (wood) to 3750 (refined",
               "obsidian), far above a vanilla shield's 336, so durability is mapped as its own ladder rather than",
               "against tool tiers: wood keeps the gun's full chance, iron lands around half, diamond around a",
               "fifth and obsidian-class almost nothing. Tower shields resist a little more than their material",
               "alone. Off means every Spartan shield uses the gun's plain shield-disable chance.")
            .define("spartan_shield_material_break_chance", true);

         this.guardGunMoveSpeed = builder.comment(
               new String[]{
                  "A multiplier on how fast a Guard Villagers guard moves while fighting with a gun.",
                  "The base is Guard Villagers' own pace (0.6/0.65 of the guard's movement speed attribute);",
                  "lower it if armed guards look like they are sprinting past unarmed ones."
               }
            )
            .defineInRange("guard_gun_move_speed", 1.5, 0.25, 2.0);
            // Positioning and firing are separate decisions: a guard used to shoot the moment anything came
            // into view, while still walking towards it, which made a rifle guard open fire from across the
            // village. Shots are now gated on this distance (and never further than the gun's own ideal range).
            this.guardGunMaxRange = builder.comment(
                new String[]{
                   "How far a Guard Villagers guard will shoot, in blocks.",
                   "The gun's own ideal attack range caps this; lower it to make guards hold their fire until",
                   "the target is closer, or raise it for long-range defenders."
                }
            )
            .defineInRange("guard_gun_max_range", 20.0, 4.0, 64.0);
            // Guard Villagers gates the same behaviour with two config values (FriendlyFire and
            // friendlyFireCheckValue). Mirror both so a pack can tune a guard exactly like the reference.
            this.guardFriendlyFire = builder.comment(
                new String[]{
                   "Whether a Guard Villagers guard holds fire when an ally is in the line of fire.",
                   "It steps aside and tries again instead of shooting through the villager."
                }
            )
            .define("guard_friendly_fire", true);
            this.guardFriendlyFireCheckValue = builder.comment(
                new String[]{
                   "How tightly an ally has to line up with the shot before the guard refuses to fire.",
                   "This is a cosine: 1.0 only matches a perfectly aligned ally, 0.0 is a 90 degree cone.",
                   "Guard Villagers calls the same value friendlyFireCheckValue."
                }
            )
            .defineInRange("guard_friendly_fire_check_value", 0.9, 0.0, 0.9999);
            // Guards have no gun-holding animation of their own (a player arm pose on a mob reads as detached
            // hands), but the vanilla crouch pose is driven by the model and costs nothing, so it is what makes a
            // guard look like it is aiming rather than standing around holding a rifle.
            // The crouch pose pulls a humanoid's arms down, and the gun model with them, so a crouched guard
            // aimed its barrel at the floor. It is off while shooting for that reason and on while reloading,
            // where a lowered muzzle is exactly what the pose should look like.
            this.guardGunCrouchWhenShooting = builder.comment(
                new String[]{
                   "Whether a guard crouches while lining up and firing a gun.",
                   "On by default: in play the crouched guard reads clearly as aiming, provided no arm compensation is",
                   "applied - adding one tilted the barrel into the floor, and inverting it aimed at the sky.",
                   "Purely visual; it does not change speed or hitbox."
                }
            )
            .define("guard_gun_crouch_when_shooting", true);
            this.guardGunCrouchWhenReloading = builder.comment(
                new String[]{
                   "Whether a guard crouches while it reloads a gun.",
                   "On by default: the crouch lowers the muzzle, which reads as reloading rather than aiming."
                }
            )
            .define("guard_gun_crouch_when_reloading", true);
         builder.pop();
      }
   }

   public static class Controls {
      public final DoubleValue aimDownSightSensitivity;
      public final BooleanValue flipControls;

      public Controls(Builder builder) {
         super();
         builder.comment("Properties relating to controls").push("controls");
         this.aimDownSightSensitivity = builder.comment(
               "A value to multiple the mouse sensitivity by when aiming down weapon sights. Go to (Options > Controls > Mouse Settings > ADS Sensitivity) in game to change this!"
            )
            .defineInRange("aimDownSightSensitivity", 0.75, 0.0, 1.0);
         this.flipControls = builder.comment(
               "When enabled, switches the shoot and aim controls of weapons. Due to technical reasons, you won't be able to use offhand items if you enable this setting."
            )
            .define("flipControls", false);
         builder.pop();
      }
   }

   public static class Deafen {
      public final Config.EffectCriteria criteria;
      public final BooleanValue panicMobs;

      public Deafen(Builder builder) {
         super();
         builder.comment("Deafening properties of stun grenades").push("deafen");
         this.criteria = new Config.EffectCriteria(builder, 15.0, 280, 100, 360.0, 0.75, false);
         this.panicMobs = builder.comment("If true, peaceful mobs will panic upon being deafened by a stun grenade.").define("panicMobs", true);
         builder.pop();
      }
   }

   public static class Display {
      public final BooleanValue oldAnimations;
      public final ConfigValue<String> crosshair;
      public final BooleanValue displayGunInfo;
      public final BooleanValue immersiveGunInfo;
      public final BooleanValue cinematicGunEffects;
      public final BooleanValue cooldownIndicator;
      public final BooleanValue weaponSway;
      public final DoubleValue swaySensitivity;
      public final EnumValue<SwayType> swayType;
      public final BooleanValue cameraRollEffect;
      public final DoubleValue cameraRollAngle;
      public final BooleanValue restrictCameraRollToWeapons;
      public final BooleanValue sprintAnimation;
      public final DoubleValue bobbingIntensity;
      public final BooleanValue fireLights;
      public final IntValue bulletTrailRenderDelay;
      /** Horizontal nudge for the ammo readout, in GUI-scaled pixels; positive moves it right. */
      public final IntValue ammoHudOffsetX;
      /** Vertical nudge for the ammo readout; positive moves it down (vanilla subtitles sit bottom centre). */
      public final IntValue ammoHudOffsetY;
      /** Horizontal nudge for Polymorph's recipe selector on the gun bench, in GUI pixels. */
      public final IntValue selectorOffsetX;
      /** Vertical nudge for Polymorph's recipe selector on the gun bench; positive moves it down. */
      public final IntValue selectorOffsetY;
      public final DoubleValue bulletTrailLifeMultiplier;
      public final DoubleValue bulletTrailLengthMultiplier;
      public final BooleanValue puritySeals;
      public final DoubleValue dynamicCrosshairBaseSpread;
      public final DoubleValue dynamicCrosshairSpreadMultiplier;
      public final DoubleValue dynamicCrosshairReactivity;
      public final EnumValue<DotRenderMode> dynamicCrosshairDotMode;
      public final BooleanValue onlyRenderDotWhileAiming;
      public final DoubleValue dynamicCrosshairDotThreshold;
      public final DoubleValue dynamicCrosshairMaxScale;
      public final BooleanValue renderArms;
      public final BooleanValue mobGunUseOverrideModels;
   public final BooleanValue suppressVanillaArmWithGun;
   public final BooleanValue emfSkipPlayerAnimationWithGun;
      public final BooleanValue sightsUseCutout;
      public final BooleanValue enablePerformanceSulfurCloud;
      public final BooleanValue showProgressionMessages;

      public Display(Builder builder) {
         super();
         builder.comment("Configuration for display related options").push("display");
         this.oldAnimations = builder.comment(
               "If true, uses the old animation poses for weapons. This is only for nostalgic reasons and not recommended to switch back."
            )
            .define("oldAnimations", false);
         this.crosshair = builder.comment(
               "The custom crosshair to use for weapons. Go to (Options > Controls > Mouse Settings > Crosshair) in game to change this!"
            )
            .define("crosshair", "scguns:dynamic");
         this.cooldownIndicator = builder.comment("If enabled, renders a cooldown indicator to make it easier to learn when you fire again.",
               "Kept for config compatibility with 0.5.5, but nothing draws it - and 0.5.5 did not either:",
               "its copy built its own GuiGraphics and never flushed it, so the vertices were never submitted",
               "and the bar was invisible in game (HANDOFF section 48). The option is inert here as well.")
            .define("cooldownIndicator", true);
         this.weaponSway = builder.comment(
               "If enabled, the weapon will sway when the player moves their look direction. This does not affect aiming and is only visual."
            )
            .define("weaponSway", true);
         this.swaySensitivity = builder.comment(
               "The sensistivity of the visual weapon sway when the player moves their look direciton. The higher the value the more sway."
            )
            .defineInRange("swaySensitivity", 0.3, 0.0, 1.0);
         this.swayType = builder.comment("The animation to use for sway. Directional follows the camera better while Drag is more immersive")
            .defineEnum("swayType", SwayType.DRAG);
         this.cameraRollEffect = builder.comment("If enabled, the camera will roll when strafing while holding a gun. This creates a more immersive feeling.")
            .define("cameraRollEffect", true);
         this.cameraRollAngle = builder.comment("When Camera Roll Effect is enabled, this is the absolute maximum angle the roll on the camera can approach.")
            .defineInRange("cameraRollAngle", 1.5, 0.0, 45.0);
         this.restrictCameraRollToWeapons = builder.comment("When enabled, the Camera Roll Effect is only applied when holding a weapon.")
            .define("restrictCameraRollToWeapons", true);
         this.sprintAnimation = builder.comment(
               "Enables the sprinting animation on weapons for better immersion. This only applies to weapons that support a sprinting animation."
            )
            .define("sprintingAnimation", true);
         this.displayGunInfo = builder.comment(
               "If enabled, renders a HUD element displaying the gun's ammo count and ammo capacity, as well as pulse weapon charge."
            )
            .define("displayGunInfo", true);
         this.immersiveGunInfo = builder.comment("If enabled, the HUD will display when inspecting the gun.").define("immersiveGunInfo", false);
         this.bobbingIntensity = builder.comment("The intensity of the custom bobbing animation while holding a gun")
            .defineInRange("bobbingIntensity", 1.0, 0.0, 2.0);
         this.cinematicGunEffects = builder.comment("If enabled, enables cinematic camera effects on guns ").define("cinematicGunEffects", true);
         this.fireLights = builder.comment("If enabled, enables light sources when firing guns").define("fireLights", true);
         // HANDOFF 82.13. A shotgun fires up to 26 pellets and every pellet gets its own trail,
         // and the trail is a beam that hangs *behind* its projectile. While the projectile is
         // still at the muzzle that beam therefore starts behind the shooter's own camera and cuts
         // straight across the screen - which is what players report as "the trails block my view".
         // The rule they asked for is simple: do not draw a trail during the first ticks after the
         // shot. 1 tick is the value the player picked after testing it in game: it covers the shot
         // frame itself, where the beam sits right on the camera, without holding the trail back
         // while the projectile is still flying in front of the shooter.
         this.bulletTrailRenderDelay = builder.comment(
               "How many ticks after a shot a bullet trail stays invisible. The trail is drawn behind its projectile, "
                  + "so at the muzzle it would cross the shooter's own camera. 1 covers the shot frame itself; higher "
                  + "values hold the trail back until the projectile has left the shooter well behind."
            )
            .defineInRange("bulletTrailRenderDelay", 1, 0, 40);
         this.bulletTrailLifeMultiplier = builder.comment(
               "How long a bullet trail stays visible, as a multiple of the gun's projectile life, counted from the shot "
                  + "(so it includes the render delay above)."
            )
            .defineInRange("bulletTrailLifeMultiplier", 1.0, 0.05, 2.0);
         this.bulletTrailLengthMultiplier = builder.comment(
               "The length of a drawn bullet trail, as a multiple of its natural length. Lower it if long tracers get in the way."
            )
            .defineInRange("bulletTrailLengthMultiplier", 1.0, 0.1, 4.0);
         this.puritySeals = builder.comment("If enabled, enables purity seals on weapons").define("puritySeals", true);
         this.dynamicCrosshairBaseSpread = builder.comment("The resting size of the Dynamic Crosshair when spread is zero.")
            .defineInRange("dynamicCrosshairBaseSpread", 1.0, 0.0, 5.0);
         this.dynamicCrosshairSpreadMultiplier = builder.comment("The bloom factor of the Dynamic Crosshair when spread increases.")
            .defineInRange("dynamicCrosshairSpreadMultiplier", 1.0, 1.0, 1.5);
         this.dynamicCrosshairReactivity = builder.comment("How reactive the Dynamic Crosshair is to shooting.")
            .defineInRange("dynamicCrosshairReactivity", 2.0, 0.0, 10.0);
         this.dynamicCrosshairDotMode = builder.comment(
               "The rendering mode used for the Dynamic Crosshair's center dot. At Min Spread will only render the dot when gun spread is stable."
            )
            .defineEnum("dynamicCrosshairDotMode", DotRenderMode.AT_MIN_SPREAD);
         this.onlyRenderDotWhileAiming = builder.comment(
               "If true, the Dynamic Crosshair's center dot will only render while aiming. Obeys dynamicCrosshairDotMode, and has no effect when mode is set to Never."
            )
            .define("onlyRenderDotWhileAiming", true);
         this.dynamicCrosshairDotThreshold = builder.comment(
               "The threshold of spread (including modifiers) below which the Dynamic Crosshair's center dot is rendered. Affects the At Min Spread and Threshold modes only."
            )
            .defineInRange("dynamicCrosshairDotThreshold", 0.8, 0.0, 90.0);
         this.dynamicCrosshairMaxScale = builder.comment("The maximum scale factor for the dynamic crosshair when spread is high")
            .defineInRange("dynamicCrosshairMaxScale", 8.0, 1.0, 20.0);
         this.renderArms = builder.comment("If true, renders the player's arms when holding a gun").define("renderArms", true);
         this.mobGunUseOverrideModels = builder.comment(
               "Use the lightweight static third-person gun models for non-player mobs holding a gun instead of their full animated GeckoLib renderer. Fixes heavy mob ItemInHandLayer frame time in large packs (all built-in guns have a static override model). Set false to restore the fully animated guns on mobs."
            )
            .define("mobGunUseOverrideModels", true);
         // Off gives the arm back to the renderer. Needed when another mod (an animation compat, for instance) draws
         // the first-person arm itself: cancelling renderPlayerArm would hide theirs as well as ours.
         // The blunt approach that actually holds: while a gun is held, EMF does not animate the player at all, so the
         // vanilla pose chain runs untouched and the gun's own pose simply works. Switching this off falls back to
         // reapplying the pose after EMF has animated.
         this.emfSkipPlayerAnimationWithGun = builder.comment(
               "If true, Entity Model Features skips player animation while a gun is held, so the gun pose is never"
                  + " overridden. Turn off to keep the model pack animating and only reapply the pose afterwards."
            )
            .define("emfSkipPlayerAnimationWithGun", true);
         this.suppressVanillaArmWithGun = builder.comment(
               "If true, the gun model draws the first-person arm and the renderer's own arm is suppressed."
                  + " Turn this off when another mod draws the first-person arm for Scorched Guns."
            )
            .define("suppressVanillaArmWithGun", true);
         this.sightsUseCutout = builder.comment(
               "Draw the 3D sight and attachment models with alpha-cutout rendering instead of translucent"
                  + " blending. Shader packs draw translucent models in a separate pass that does not"
                  + " occlude, which makes sights show the world through them; cutout keeps them solid. Turn"
                  + " this on if you use shaders and see that. Off by default, because cutout makes the"
                  + " scope lens read as solid rather than softly translucent.")
            .define("sightsUseCutout", false);
         this.enablePerformanceSulfurCloud = builder.comment(
               "If true, enables a performance mode for the sulfur smoke particle which reduces the max number of particles."
            )
            .define("enablePerformanceSulfurCloud", false);
         this.showProgressionMessages = builder.comment("If enabled, shows messages when unlocking new gun tiers and raid levels")
            // 移植有意偏离 0.5.5：原本默认 false，玩家反馈"等级提升没有任何提示"（HANDOFF 40）。
         .define("showProgressionMessages", true);
      this.ammoHudOffsetX = builder.comment("Horizontal offset of the ammo readout on screen, in GUI pixels")
         .defineInRange("ammo_hud_offset_x", -50, -1000, 1000);
      this.ammoHudOffsetY = builder.comment("Vertical offset of the ammo readout on screen, in GUI pixels.\nMove it up (negative) if it sits under the subtitles")
         .defineInRange("ammo_hud_offset_y", 0, -1000, 1000);
      this.selectorOffsetX = builder.comment("Horizontal offset of Polymorph's recipe selector on the gun bench")
         .defineInRange("polymorph_selector_offset_x", 0, -1000, 1000);
      this.selectorOffsetY = builder.comment("Vertical offset of Polymorph's recipe selector on the gun bench")
         .defineInRange("polymorph_selector_offset_y", -5, -1000, 1000);
         builder.pop();
      }
   }

   public static class EffectCriteria {
      public final DoubleValue radius;
      public final IntValue durationMax;
      public final IntValue durationMin;
      public final DoubleValue angleEffect;
      public final DoubleValue angleAttenuationMax;
      public final BooleanValue raytraceOpaqueBlocks;

      public EffectCriteria(
         Builder builder, double radius, int durationMax, int durationMin, double angleEffect, double angleAttenuationMax, boolean raytraceOpaqueBlocks
      ) {
         super();
         builder.push("effect_criteria");
         this.radius = builder.comment("Grenade must be no more than this many meters away to have an effect.")
            .defineInRange("radius", radius, 0.0, Double.MAX_VALUE);
         this.durationMax = builder.comment(
               "Effect will have this duration (in ticks) if the grenade is directly at the player's eyes while looking directly at it."
            )
            .defineInRange("durationMax", durationMax, 0, Integer.MAX_VALUE);
         this.durationMin = builder.comment(
               "Effect will have this duration (in ticks) if the grenade is the maximum distance from the player's eyes while looking directly at it."
            )
            .defineInRange("durationMin", durationMin, 0, Integer.MAX_VALUE);
         this.angleEffect = builder.comment(
               "Angle between the eye/looking direction and the eye/grenade direction must be no more than half this many degrees to have an effect."
            )
            .defineInRange("angleEffect", angleEffect, 0.0, 360.0);
         this.angleAttenuationMax = builder.comment(
               "After duration is attenuated by distance, it will be further attenuated depending on the angle (in degrees) between the eye/looking direction and the eye/grenade direction. This is done by multiplying it by 1 (no attenuation) if the angle is 0; and by this value if the angle is the maximum within the angle of effect."
            )
            .defineInRange("angleAttenuationMax", angleAttenuationMax, 0.0, 1.0);
         this.raytraceOpaqueBlocks = builder.comment(
               "If true, the effect is only applied if the line between the eyes and the grenade does not intersect any non-liquid blocks with an opacity greater than 0."
            )
            .define("raytraceOpaqueBlocks", raytraceOpaqueBlocks);
         builder.pop();
      }
   }

   public static class ExoSuitCores {
      public final IntValue basicCoreCapacity;
      public final IntValue advancedCoreCapacity;
      public final IntValue eliteCoreCapacity;

      public ExoSuitCores(Builder builder) {
         super();
         builder.comment("Properties relating to ExoSuit Core capacities").push("exosuit_cores");
         this.basicCoreCapacity = builder.comment("Energy capacity for Basic ExoSuit Core").defineInRange("basicCoreCapacity", 30000, 1000, 100000);
         this.advancedCoreCapacity = builder.comment("Energy capacity for Advanced ExoSuit Core").defineInRange("advancedCoreCapacity", 60000, 1000, 100000);
         this.eliteCoreCapacity = builder.comment("Energy capacity for Elite ExoSuit Core").defineInRange("eliteCoreCapacity", 70000, 1000, 100000);
         builder.pop();
      }
   }

   public static class Experimental {
      public Experimental(Builder builder) {
         super();
         builder.comment("Experimental options").push("experimental");
         builder.pop();
      }
   }

   public static class FleeingMobs {
      public final BooleanValue enabled;
      public final DoubleValue silencedRange;
      public final DoubleValue unsilencedRange;
      public final ConfigValue<List<? extends String>> fleeingEntities;

      public FleeingMobs(Builder builder) {
         super();
         builder.comment("Properties relating to mob fleeing").push("fleeing_mobs");
         this.enabled = builder.comment("If true, nearby mobs will flee from the firing of guns.").define("enabled", true);
         this.unsilencedRange = builder.comment("Any mobs within a sphere of this radius will flee from the shooter of an unsilenced gun.")
            .defineInRange("unsilencedRange", 20.0, 0.0, Double.MAX_VALUE);
         this.silencedRange = builder.comment("Any mobs within a sphere of this radius will flee from the shooter of a silenced gun.")
            .defineInRange("silencedRange", 5.0, 0.0, Double.MAX_VALUE);
         this.fleeingEntities = builder.comment(
               "LEGACY: Additional entities that will flee from gunshots. Animals are automatically detected. Use the 'scguns:fleeing_from_guns' entity tag instead for better mod compatibility."
            )
            .defineList("fleeingEntities", Arrays.asList("minecraft:villager"), o -> o instanceof String);
         builder.pop();
      }
   }

   public static class Gameplay {
      public final Config.Griefing griefing;
      public final BooleanValue enableFirePlacement;
      public final BooleanValue enableGunDamage;
      public final BooleanValue enableAttachmentDamage;
      /** When false the mob trap dumps its whole contents at once, the way 0.5.5 did. */
      public final BooleanValue mobTrapSpawnsInWaves;
      public final BooleanValue spawnCasings;
      public final DoubleValue guanoDecayChance;
      public final BooleanValue hitDebugLog;
      public final BooleanValue blueprintOnlyProgression;
      public final DoubleValue growBoundingBoxAmount;
      public final BooleanValue enableHeadShots;
      public final DoubleValue headShotDamageMultiplier;
      public final BooleanValue mobGunCrits;
      public final BooleanValue mobGunHeadshots;
      public final BooleanValue ignoreLeaves;
      public final DoubleValue knockbackStrength;
      public final BooleanValue improvedHitboxes;
      /** When true, collateral rounds keep piercing every entity on the whole flight (0.5.5 behaviour). */
      public final BooleanValue legacyCollateralPiercing;
      public final DoubleValue enemyBulletDamage;
      public final DoubleValue ammoBoxCapacityMultiplier;
      public final IntValue energyProductionRate;
      public final BooleanValue drawAnimation;
      public final DoubleValue globalDamageMultiplier;
      public final DoubleValue globalTurretDamageMultiplier;
      public final BooleanValue disableVillagerSpawning;
      public final DoubleValue dissidentSpawnChance;
      public final BooleanValue enableAutoReload;
      public final BooleanValue enableSculkPurification;
      public final IntValue playerGunfireVolume;
      public final IntValue mobGunfireVolume;
      public final DoubleValue mobFireRateMultiplier;
      public final DoubleValue mobBurstDelayMultiplier;
      public final DoubleValue mobGunDamageMultiplier;
      public final DoubleValue maidGunDamageMultiplier;
      public final DoubleValue cogBeaconSpawnChance;
      public final DoubleValue physicsStructureImpulse;
      public final DoubleValue physicsStructureMaxSpeed;
      public final DoubleValue physicsStructureMaxSpin;

      public Gameplay(Builder builder) {
         super();
         builder.comment("Properties relating to gameplay").push("gameplay");
         this.griefing = new Config.Griefing(builder);
         this.drawAnimation = builder.comment("If true, enables the draw animation for weapons").define("drawAnimation", true);
         this.ammoBoxCapacityMultiplier = builder.comment("Multiplier to adjust the capacity of all ammo boxes.")
            .defineInRange("ammoBoxCapacityMultiplier", 1.0, 0.1, 100.0);
         this.enableGunDamage = builder.comment("If true, guns will be damageable and can break, coward if you toggle this").define("enableGunDamage", true);
         this.enableAttachmentDamage = builder.comment("If true, gun attachments will be damageable and can break, also a coward")
            .define("enableAttachmentDamage", true);
         this.mobTrapSpawnsInWaves = builder.comment(
               "If true, the mob trap releases its stored mobs one at a time and only disappears once they are all dead.",
               "Set to false to restore the original behaviour: the whole list spawns at once and the block vanishes immediately.")
            .define("mobTrapSpawnsInWaves", true);
         this.spawnCasings = builder.comment("Set to false to disable the spawning of casing items when firing guns.").define("gameplay.spawnCasings", true);
         this.guanoDecayChance = builder.comment(
               "Chance per random tick that one layer of bat guano decays (the last layer removes the block). 0 disables decay entirely.",
               "With vanilla randomTickSpeed 3, the default 0.25 is roughly one layer every 4-5 minutes; 8 layers therefore clear in about half an hour instead of sitting in caves forever."
            )
            .defineInRange("guanoDecayChance", 0.25, 0.0, 1.0);
         this.hitDebugLog = builder.comment(
               "If true, write SCGUNS-HIT / SCGUNS-BLOOD-SRC projectile hit diagnostics at DEBUG level (when debug logging is enabled). Default false: these lines used to spam the debug log on every hit."
            )
            .define("hitDebugLog", false);
         this.blueprintOnlyProgression = builder.comment(
               "If true (default), gun tiers only advance from blueprints the player obtains; picking up, crafting or carrying a gun no longer raises the tier.",
               "This protects early-game pacing from a lucky high-tier gun find. Set false to restore the original gun-item tier tags."
            )
            .define("blueprintOnlyProgression", true);
         this.physicsStructureImpulse = builder.comment(
               "How hard a Scorched Guns projectile shoves a physics structure (Sable sub-level) it hits.",
               "The value is measured in PLAYER PUNCHES: 1.0 means a 10-damage round pushes exactly like an",
               "empty-handed punch, 0.5 half as hard, 2.0 twice as hard. The impulse is applied at the point",
               "of impact, so shots also make the structure spin. Set to 0 to disable the reaction entirely",
               "(shots then behave exactly like they do without a physics mod)."
            )
            .defineInRange("physicsStructureImpulse", 1.0, 0.0, 100.0);
         this.physicsStructureMaxSpeed = builder.comment(
               "Speed limit (blocks/second) that gunfire may push a physics structure up to. Together with a",
               "per-hit cap this is what keeps a burst of fire from launching a contraption out of the world.",
               "One punch adds about 0.26 blocks/second to a 242-unit-mass structure, so without this limit",
               "sustained automatic fire would keep accelerating it forever."
            )
            .defineInRange("physicsStructureMaxSpeed", 4.0, 0.0, 100.0);
         this.physicsStructureMaxSpin = builder.comment(
               "Spin limit (radians/second) that gunfire may give a physics structure. Sable's punch -",
               "and therefore this mod - applies its force at the shooter's own position, so a long shot",
               "has a long lever arm; without a limit a distant shot would spin a light structure",
               "violently even though its push is capped. The induced spin is computed from the",
               "structure's own inertia tensor, so this only ever binds outside punch range."
            )
            .defineInRange("physicsStructureMaxSpin", 3.0, 0.0, 100.0);
         this.growBoundingBoxAmount = builder.comment(
               "The extra amount to expand an entity's bounding box when checking for projectile collision. Setting this value higher will make it easier to hit entities Defaults to 0.0 in this port: upstream expands every entity hit box by 0.3 blocks, which reads as the shot hitting air (the round already carries its own radius)."
            )
            .defineInRange("growBoundingBoxAmount", 0.0, 0.0, 1.0);
         this.enableHeadShots = builder.comment(
               "Enables the check for head shots for players. Projectiles that hit the head of a player will have increased damage."
            )
            .define("enableHeadShots", true);
         this.headShotDamageMultiplier = builder.comment("The value to multiply the damage by if projectile hit the players head")
            .defineInRange("headShotDamageMultiplier", 1.25, 1.0, Double.MAX_VALUE);
         this.mobGunCrits = builder.comment(
               "Allow non-player shooters (mobs, maids, guards) to roll gun critical hits. Default true restores the 0.5.5 behaviour; set false to restrict critical hits to players."
            )
            .define("mobGunCrits", true);
         this.mobGunHeadshots = builder.comment(
               "Allow non-player shooters to score headshots and receive the headshot damage bonus. Default true restores the 0.5.5 behaviour; set false to restrict headshots to players. enableHeadShots must also be true."
            )
            .define("mobGunHeadshots", true);
         this.ignoreLeaves = builder.comment("If true, projectiles will ignore leaves when checking for collision").define("ignoreLeaves", true);
         this.knockbackStrength = builder.comment(
               "Sets the strength of knockback when shot by a bullet projectile. Knockback must be enabled for this to take effect. If value is equal to zero, knockback will use default minecraft value"
            )
            .defineInRange("knockbackStrength", 0.15, 0.0, 1.0);
         this.legacyCollateralPiercing = builder.comment(
               "If false, the collateral (\"piercing round\") enchantment behaves like vanilla's Piercing enchantment:",
               "the round passes through at most 2 + level entities (level I = 3, II = 4, III = 5) and is then spent, and an entity is never hit twice.",
               "If true, the old behaviour stays: the round keeps flying and hits every entity on its path until it",
               "reaches a block or leaves the world. Turn it on for packs that rely on the old line-clearing shot."
            )
            .define("legacyCollateralPiercing", false);
         this.improvedHitboxes = builder.comment(
               "If true, improves the accuracy of weapons by considering the ping of the player. This has no affect on singleplayer. This will add a little overhead if enabled."
            )
            .define("improvedHitboxes", false);
         this.enemyBulletDamage = builder.comment("Damage dealt by the Enemy Guns").defineInRange("enemyBulletDamage", 4.5, 0.0, Double.MAX_VALUE);
         this.energyProductionRate = builder.comment("Energy produced per tick by the Polar Generator. Adjust this value to balance the generator's output.")
            .defineInRange("energyProductionRate", 50, 1, Integer.MAX_VALUE);
            this.globalDamageMultiplier = builder.comment(
               "Global multiplier for all gun damage. 1.0 = normal damage, 0.5 = half damage, 2.0 = double damage. Affects all projectile damage from guns."
            )
            .defineInRange("globalDamageMultiplier", 1.0, 0.01, 100.0);
         this.globalTurretDamageMultiplier = builder.comment(
               "Global multiplier for all turret gun damage. 1.0 = normal damage, 0.5 = half damage, 2.0 = double damage. Affects all projectile damage from turrets."
            )
            .defineInRange("globalTurretDamageMultiplier", 1.0, 0.01, 100.0);
         this.disableVillagerSpawning = builder.comment(
               "If true, the Brass Mask ritual will never spawn villagers. When disabled, it will spawn Dissidents instead based on the spawn chance below."
            )
            .define("disableVillagerSpawning", false);
         this.dissidentSpawnChance = builder.comment(
               "When villager spawning is disabled, this is the chance (0.0 to 1.0) that a Dissident will spawn. If a Dissident doesn't spawn, nothing will be created from the ritual."
            )
            .defineInRange("dissidentSpawnChance", 0.1, 0.0, 1.0);
         this.enableAutoReload = builder.comment("If true, guns will automatically start reloading when fired with an empty magazine if ammo is available")
            .define("enableAutoReload", true);
         this.enableFirePlacement = builder.comment("If true, allows flamethrowers to place fire on blocks").define("enableFirePlacement", true);
         this.enableSculkPurification = builder.comment("If true, allows flamethrowers weapons to purify sculk blocks").define("enableSculkPurification", true);
         this.playerGunfireVolume = builder.comment("The volume for Player Gunfire. Default is 8").defineInRange("playerGunfireVolume", 8, 1, 10);
         this.mobGunfireVolume = builder.comment("The volume for Mob Gunfire. Default is 8").defineInRange("mobGunfireVolume", 8, 1, 10);
         this.mobFireRateMultiplier = builder.comment(
               "Global multiplier for mob fire rate. 1.0 = normal speed, 0.5 = faster (half delay), 2.0 = slower (double delay). Lower values = faster shooting."
            )
            .defineInRange("mobFireRateMultiplier", 1.0, 0.1, 5.0);
         this.mobBurstDelayMultiplier = builder.comment(
               "Multiplier for delay between bursts. Higher = longer delays between bursts. 1.0 = normal, 2.0 = double delay."
            )
            .defineInRange("mobBurstDelayMultiplier", 1.0, 0.1, 5.0);
         this.mobGunDamageMultiplier = builder.comment(
               "Global multiplier for mob gun damage. 1.0 = normal damage, 0.5 = half damage, 2.0 = double damage. Affects all projectile damage from mobs."
            )
            .defineInRange("mobGunDamageMultiplier", 1.0, 0.01, 100.0);
         this.maidGunDamageMultiplier = builder.comment(
               "Damage multiplier for Touhou Little Maid gunfire, independent of the normal mob gun difficulty penalty.",
               "1.0 = the gun's listed damage, 0.75 = 75% damage. Applies to maid projectiles and beam guns; does not affect melee attacks."
            )
            .defineInRange("maidGunDamageMultiplier", 0.75, 0.01, 100.0);
         this.cogBeaconSpawnChance = builder.comment(
               "Chance (0.0 to 1.0) that Cog enemies will spawn a Signal Beacon on death. Set to 0.0 to disable beacon spawning from Cog deaths."
            )
            .defineInRange("cogBeaconSpawnChance", 0.15, 0.0, 1.0);
         builder.pop();
      }
   }

   public static class Griefing {
      public final BooleanValue enableBlockRemovalOnExplosions;
      public final BooleanValue enableMobExplosionBlockRemoval;
   public final IntValue maxBlocksPerExplosion;
      public final BooleanValue enableGlassBreaking;
      public final BooleanValue fragileBlockDrops;
      public final DoubleValue fragileBaseBreakChance;
      public final BooleanValue setFireToBlocks;
      public final BooleanValue enableBlockBreaking;
      public final BooleanValue enableBeamMining;

      public Griefing(Builder builder) {
         super();
         builder.comment("Properties related to gun griefing").push("griefing");
         this.enableBlockRemovalOnExplosions = builder.comment("If enabled, allows block removal on explosions")
            .define("enableBlockRemovalOnExplosions", false);
         this.enableMobExplosionBlockRemoval = builder.comment(
               "If enabled, allows block removal on explosions from mob weapons. Only applies if enableBlockRemovalOnExplosions is also true"
            )
            .define("enableMobExplosionBlockRemoval", false);
         // Every destroyed block costs a block update, a light update and a chunk resend. A radius-7 rocket can take
         // out well over a thousand blocks, which in a heavy pack reads as a two-second freeze. The cap keeps the
         // visible result but bounds the work; 0 means no cap.
         this.maxBlocksPerExplosion = builder.comment(
               "Upper limit on how many blocks one explosion may destroy. Lower it if big rockets freeze the server;"
                  + " 0 removes the limit."
            )
            .defineInRange("maxBlocksPerExplosion", 0, 0, 8192);
         this.enableGlassBreaking = builder.comment("If enabled, allows guns to shoot out glass and other fragile objects").define("enableGlassBreaking", true);
         this.fragileBlockDrops = builder.comment("If enabled, fragile blocks will drop their loot when broken").define("fragileBlockDrops", true);
         this.fragileBaseBreakChance = builder.comment(
               "The base chance that a fragile block is broken when impacted by a bullet. The hardness of a block will scale this value; the harder the block, the lower the final calculated chance will be."
            )
            .defineInRange("fragileBlockBreakChance", 1.0, 0.0, 1.0);
         this.setFireToBlocks = builder.comment("If true, allows guns enchanted with Fire Starter to light and spread fires on blocks")
            .define("setFireToBlocks", true);
         this.enableBlockBreaking = builder.comment("If true, allows heavy rounds to break blocks").define("enableBlockBreaking", true);
         this.enableBeamMining = builder.comment("If true, allows beam weapons to mine blocks").define("enableBeamMining", true);
         builder.pop();
      }
   }

   public static class GunnerMobs {
      public final BooleanValue gunnerMobSpawning;
      public final DoubleValue gunnerSpawnChance;
      public final BooleanValue scaleToDifficulty;
      public final BooleanValue eliteSpawning;
      public final DoubleValue eliteChance;
      public final DoubleValue mobGunMinDurability;
      public final DoubleValue mobGunMaxDurability;
      /** Off by default: mobs a structure placed keep the equipment that structure gave them. */
      public final BooleanValue armStructureSpawns;
      /** On by default: a gunner may replace a vanilla weapon (sword, axe, bow, crossbow) with its gun. */
      public final BooleanValue replaceVanillaWeapons;
      /** Off by default: a gunner may replace anything it holds, including other mods' weapons. */
      public final BooleanValue replaceExistingWeapons;
      /** Off by default: a gunner only gets armour in slots that are empty. */
      public final BooleanValue replaceExistingArmor;

      public GunnerMobs(Builder builder) {
         super();
         builder.comment("Gun Mob Spawning Configuration").push("gunner_config");
         this.gunnerMobSpawning = builder.comment("If enabled, mobs will have a chance to spawn with guns.").define("gunnerMobSpawning", true);
         this.gunnerSpawnChance = builder.comment(
               new String[]{
                  "Base chance for progression-based gunner mobs to spawn (0.0 = never, 1.0 = always).",
                  "This is the spawn chance on NORMAL difficulty. Thematic mobs use their own config."
               }
            )
            .defineInRange("gunnerSpawnChance", 0.3, 0.0, 1.0);
         this.scaleToDifficulty = builder.comment(
               new String[]{"If enabled, spawn chances scale with game difficulty.", "PEACEFUL: 50% of base chance, EASY: 75%, NORMAL: 100%, HARD: 150%"}
            )
            .define("scaleToDifficulty", true);
         this.eliteSpawning = builder.comment("If enabled, gunner mobs will have a chance to spawn as Elites with better armor.").define("eliteSpawning", true);
         this.eliteChance = builder.comment(
               new String[]{"Base chance for Elite Gunners to spawn (0.0 = never, 1.0 = always).", "This is the spawn chance on NORMAL difficulty."}
            )
            .defineInRange("eliteChance", 0.2, 0.0, 1.0);
         this.mobGunMinDurability = builder.comment(
               new String[]{
                  "The fraction of its durability a spawned gunner's gun has left, at minimum.",
                  "A mob gun used to spawn at full durability, so every gun taken off a gunner was factory new.",
                  "The mod's own equipment files (data/scguns/entity/equipment/*.json) use 0.2 - 0.6 for the same job."
               }
            )
            .defineInRange("mobGunMinDurability", 0.2, 0.0, 1.0);
         this.mobGunMaxDurability = builder.comment("The fraction a spawned gunner's gun has left, at maximum")
            .defineInRange("mobGunMaxDurability", 0.6, 0.0, 1.0);
         this.armStructureSpawns = builder.comment(
               new String[]{
                  "If false, a mob that a structure placed with its own equipment is never turned into a gunner.",
                  "Structure mods fill chests, patrols, mages' towers and so on with hand-picked gear; handing such a",
                  "mob a gun replaces what the author put there, even when the item itself comes from vanilla.",
                  "Natural spawns, spawners, raids and patrols are unaffected."
               }
            )
            .define("armStructureSpawns", false);
         this.replaceVanillaWeapons = builder.comment(
               new String[]{
                  "If true, a gunner may replace a vanilla weapon - a sword, axe, bow or crossbow - with its gun.",
                  "This is what lets vindicators, pillagers, piglins and zombified piglins become gunners: they always",
                  "spawn holding one of those, so an 'empty hand only' rule would leave them unarmed forever.",
                  "Only items from the minecraft namespace are replaced; a weapon from another mod is left alone."
               }
            )
            .define("replaceVanillaWeapons", true);
         this.replaceExistingWeapons = builder.comment(
               new String[]{
                  "If true, a gunner replaces whatever it holds, including other mods' weapons, and the",
                  "replaceVanillaWeapons rule is ignored. Off by default: the old behaviour handed a gun to every",
                  "tagged mob regardless of what it was holding, so another mod's structure mob - a mage tower",
                  "vindicator with a quest sword, for example - lost its own weapon to a gun.",
                  "Turn it on for the old 'every gunner gets a gun' behaviour."
               }
            )
            .define("replaceExistingWeapons", false);
         this.replaceExistingArmor = builder.comment(
               new String[]{
                  "If false, a gunner only receives armour in slots that are empty, so it never overwrites the armour",
                  "another mod gave the mob. Turn it on to let gunner armour replace existing pieces."
               }
            )
            .define("replaceExistingArmor", false);
         builder.pop();
      }
   }

   /**
    * Every parameter of the bayonet charge (HANDOFF section 82.32).
    *
    * <p>This section is the mechanic's own home. The charge used to be defined by constants inside
    * {@code MeleeAttackHandler} - three damage scaling factors, two grace periods, an AoE radius, a wall check
    * and so on - and the player judged the mechanic poor and asked for a config section to change it in. So
    * each of those numbers is an option here now, with the value the code used to hard-code as its default:
    * tuning the charge is a config edit, and a change to how it works belongs in this section rather than
    * spread through the handler.</p>
    *
    * <p>Common, not server: the charge is decided server side, but a single-player world reads the same file,
    * and the client half of it (the animation) is driven by a synced key, so nothing here is client-only.</p>
    */
   public static class BayonetCharge {
      public final BooleanValue enabled;
      public final BooleanValue requireSprintToStart;
      /** Off by default: the original area charge stays the shipped mechanic (HANDOFF section 82.34). */
      public final BooleanValue singleTargetStab;
      public final DoubleValue damageRadius;
      public final DoubleValue hitRadius;
      /** Total cone angle in front of the player's view that the charge judges hits in. */
      public final DoubleValue hitAngleDegrees;
      public final IntValue damageIntervalTicks;
      public final DoubleValue damageScalingLevel1;
      public final DoubleValue damageScalingLevel2;
      public final DoubleValue damageScalingLevel3;
      public final BooleanValue executeEnabled;
      public final DoubleValue executeHealthThreshold;
      public final BooleanValue knockPlayerBackOnHit;
      public final BooleanValue endChargeOnHit;
      public final IntValue knockbackGraceTicks;
      public final IntValue sprintLossToleranceTicks;
      public final DoubleValue minimumForwardSpeed;
      public final BooleanValue wallImpactEnabled;
      public final IntValue wallImpactCooldownTicks;
      public final DoubleValue wallCheckDistance;
      public final DoubleValue wallCheckSpreadDegrees;

      public BayonetCharge(Builder builder) {
         super();
         builder.comment("Bayonet charge (the sprinting bayonet attack, 'banzai')").push("bayonet_charge");
         this.enabled = builder.comment(
               new String[]{
                  "If false, the charge is off: pressing melee with a bayonet fitted does an ordinary bayonet",
                  "stab instead. This is the switch to build a different mechanic behind."
               }
            )
            .define("enabled", true);
         this.requireSprintToStart = builder.comment(
               "If true, a charge only starts while sprinting. The charge's own wall impacts can still drop the",
               "sprint flag mid-charge; that is handled by sprintLossToleranceTicks, not by this."
            )
            .define("requireSprintToStart", true);
         this.damageRadius = builder.comment("Radius, in blocks, in which the charge looks for targets to hit")
            .defineInRange("damageRadius", 1.5, 0.0, 8.0);
         this.hitRadius = builder.comment("Radius, in blocks, in which a found target is actually damaged and knocked back")
            .defineInRange("hitRadius", 2.5, 0.0, 8.0);
         this.hitAngleDegrees = builder.comment(
               "Total width of the cone in front of the player's view that the charge hits in, in degrees.",
               "35 is the tuned default; the charge only judges targets inside that field ahead of the player.")
            .defineInRange("hitAngleDegrees", 35.0, 1.0, 180.0);
         this.damageIntervalTicks = builder.comment("Ticks between two damage passes of a running charge")
            .defineInRange("damageIntervalTicks", 15, 1, 400);
         this.singleTargetStab = builder.comment(
               new String[]{
                  "OFF (the default) keeps the original charge: every pass damages everything within hitRadius,",
                  "and the damage is scaled by the player's speed (the damageScalingLevel options below).",
                  "ON switches to the single target thrust: one enemy, the gun's own melee damage with no speed",
                  "scaling, the player thrown back off it, and a hostile mob below executeHealthThreshold is",
                  "executed outright. See HANDOFF section 82.33 for that mechanic."
               }
            )
            .define("singleTargetStab", false);
         this.damageScalingLevel1 = builder.comment(
               new String[]{
                  "Speed damage scaling per bayonet banzai level (1, 2, 3), used by the original area charge:",
                  "damage multiplier = 1.0 + speed * factor. singleTargetStab ignores these on purpose - that",
                  "mechanic deals the gun's own melee damage."
               }
            )
            .defineInRange("damageScalingLevel1", 3.0, 0.0, 100.0);
         this.damageScalingLevel2 = builder.comment("Speed damage scaling for banzai level 2")
            .defineInRange("damageScalingLevel2", 5.5, 0.0, 100.0);
         this.damageScalingLevel3 = builder.comment("Speed damage scaling for banzai level 3")
            .defineInRange("damageScalingLevel3", 7.0, 0.0, 100.0);
         this.executeEnabled = builder.comment(
               "If true, stabbing a hostile mob whose health is below executeHealthThreshold kills it outright.",
               "Only applies in singleTargetStab mode")
            .define("executeEnabled", true);
         this.executeHealthThreshold = builder.comment(
               "Health (not hearts) below which a stab executes a hostile mob. Vanilla mobs sit at 8 to 20,",
               "so 15 executes the weak half of the hostile roster and never touches anything healthy."
               )
            .defineInRange("executeHealthThreshold", 15.0, 0.0, 200.0);
         this.knockPlayerBackOnHit = builder.comment(
               "If true, a successful stab throws the player back the way the wall impact does - the charge's",
               "own recoil, so running something through costs the player their momentum")
            .define("knockPlayerBackOnHit", true);
         this.endChargeOnHit = builder.comment(
               "If true, a successful stab ends the charge. Off lets a player keep charging and stab repeatedly")
            .define("endChargeOnHit", true);
         this.knockbackGraceTicks = builder.comment(
               "Ticks after a wall impact during which the sprint check is skipped, so the charge survives its",
               "own knockback. Must outlast vanilla's 7 tick sprint re-acquire delay to be worth anything."
            )
            .defineInRange("knockbackGraceTicks", 10, 0, 200);
         this.sprintLossToleranceTicks = builder.comment(
               "How long a charge survives without the sprint flag while the player is still running forward",
               "before it ends. Vanilla drops that flag on every block collision, in water and when the food",
               "bar empties, so treating the first missing tick as the end of the charge ended charges at the",
               "first wall."
            )
            .defineInRange("sprintLossToleranceTicks", 20, 0, 600);
         this.minimumForwardSpeed = builder.comment(
               "Blocks per tick of forward motion that still counts as running. A sprinting player moves about",
               "0.28 and a walking one about 0.2; below this the charge ends."
            )
            .defineInRange("minimumForwardSpeed", 0.1, 0.0, 1.0);
         this.wallImpactEnabled = builder.comment(
               "If true, running a charge into a wall knocks the player back and plays the impact effect")
            .define("wallImpactEnabled", true);
         this.wallImpactCooldownTicks = builder.comment("Ticks between two wall impact reactions")
            .defineInRange("wallImpactCooldownTicks", 20, 0, 400);
         this.wallCheckDistance = builder.comment("How far ahead of the eyes, in blocks, the charge looks for a wall")
            .defineInRange("wallCheckDistance", 1.0, 0.1, 8.0);
         this.wallCheckSpreadDegrees = builder.comment(
               "Half-angle of the wall check's fan, in degrees. The rays sit at 0, a third, two thirds and all",
               "of this spread either side, so 30 reproduces the original 0, 10, 20, 30 degree rays."
            )
            .defineInRange("wallCheckSpreadDegrees", 30.0, 0.0, 90.0);
         builder.pop();
      }
   }

   public static class Gunsmith {
      public Gunsmith(Builder builder) {
         super();
         builder.comment("Properties relating to gunsmith").push("gunsmith");
         builder.pop();
      }
   }

   public static class Network {
      public final DoubleValue projectileTrackingRange;

      public Network(Builder builder) {
         super();
         builder.comment("Properties relating to network").push("network");
         this.projectileTrackingRange = builder.comment(
               "The distance players need to be within to be able to track new projectiles trails. Higher values means you can see projectiles from that start from further away."
            )
            .defineInRange("projectileTrackingRange", 200.0, 1.0, Double.MAX_VALUE);
         builder.pop();
      }
   }

   public static class Particle {
      public final IntValue bulletHoleLifeMin;
      public final IntValue bulletHoleLifeMax;
      public final DoubleValue bulletHoleFadeThreshold;
      public final BooleanValue enableBlood;
      public final IntValue bloodParticleCount;
      public final IntValue bloodParticleMax;
      /** Cap on blood droplets the client spawns in one tick, across every hit that tick. */
      public final IntValue bloodParticleBudgetPerTick;
      public final DoubleValue bloodParticleSpread;
      public final DoubleValue bloodParticleSpeed;
      public final BooleanValue bloodDebugLog;
      public final BooleanValue ignoreEnchantedMuzzleFlash;
      public final DoubleValue impactParticleDistance;
      public final BooleanValue enableWaterImpactParticles;
      public final BooleanValue enableLavaImpactParticles;

      public Particle(Builder builder) {
         super();
         builder.comment("Properties relating to particles").push("particle");
         this.bulletHoleLifeMin = builder.comment("The minimum duration in ticks before bullet holes will disappear")
            .defineInRange("bulletHoleLifeMin", 150, 0, Integer.MAX_VALUE);
         this.bulletHoleLifeMax = builder.comment("The maximum duration in ticks before bullet holes will disappear")
            .defineInRange("bulletHoleLifeMax", 200, 0, Integer.MAX_VALUE);
         this.bulletHoleFadeThreshold = builder.comment(
               "The percentage of the maximum life that must pass before particles begin fading away. 0 makes the particles always fade and 1 removes facing completely"
            )
            .defineInRange("bulletHoleFadeThreshold", 0.98, 0.0, 1.0);
         this.enableBlood = builder.comment("If true, blood will will spawn from entities that are hit from a projectile").define("enableBlood", true);
         this.bloodParticleCount = builder.comment(
               new String[]{
                  "How many blood droplets a hit throws out.",
                  "All of them used to spawn at the exact hit point, so they left as one clump and read as blood",
                  "appearing on the ground rather than spattering off the target."
               }
            )
            .defineInRange("bloodParticleCount", 12, 1, 64);
            this.bloodParticleMax = builder.comment(
                  new String[]{
                     "Upper limit on blood droplets from a single hit when damage-scaled blood is active.",
                     "The count starts at bloodParticleCount and grows by three droplets per two damage dealt,",
                     "so this caps what one big hit can throw and keeps it from turning into a lag spike."
                  }
               )
               .defineInRange("bloodParticleMax", 50, 1, 256);
         this.bloodParticleBudgetPerTick = builder.comment(
               new String[]{
                  "How many blood droplets the client may spawn in a single tick, counting every hit of that tick.",
                  "A piercing round that hits five mobs at once used to throw five full bursts in one tick, which",
                  "is what showed up as a particle-engine stall. The per-hit count and cap are unchanged; this only",
                  "limits the sum. 0 removes the cap."
               }
            )
            .defineInRange("bloodParticleBudgetPerTick", 250, 0, 1024);
         this.bloodParticleSpread = builder.comment("Radius in blocks the droplets are scattered over when they spawn")
            .defineInRange("bloodParticleSpread", 0.15, 0.0, 1.0);
         this.bloodParticleSpeed = builder.comment(
               new String[]{
                  "Multiplier on how hard the droplets are thrown.",
                  "1.0 is 0.5.5's own motion to the value - the speed 1.20.1 has - so anything below it is weaker",
                  "than the original and anything above it is stronger. 0 makes the droplets drop straight down."
               }
            )
            .defineInRange("bloodParticleSpeed", 0.5, 0.0, 4.0);
         this.bloodDebugLog = builder.comment(
               new String[]{
                  "Log every blood droplet to latest.log: where the packet spawned it, the velocity it was given,",
                  "its position and onGround state every four ticks, and the sprite and alpha it drew with.",
                  "This is how a report of \"the blood looks wrong\" gets answered with numbers instead of guesses,",
                  "so it is off by default - it writes thousands of lines per fight."
               }
            )
            .define("bloodDebugLog", false);
            this.ignoreEnchantedMuzzleFlash = builder.comment(
               new String[]{
                  "Keep the muzzle flash texture unchanged when the gun is enchanted.",
                  "Enchanted guns use a different flash texture; turn this on to always draw the gun's normal one."
               }
            )
            .define("ignoreEnchantedMuzzleFlash", false);
         this.impactParticleDistance = builder.comment("The maximum distance impact particles can be seen from the player")
            .defineInRange("impactParticleDistance", 32.0, 0.0, 64.0);
         this.enableWaterImpactParticles = builder.comment("If true, particles will spawn when projectiles impact water")
            .define("enableWaterImpactParticles", true);
         this.enableLavaImpactParticles = builder.comment("If true, particles will spawn when projectiles impact lava")
            .define("enableLavaImpactParticles", true);
         builder.pop();
      }
   }

   public static class ProjectileSpread {
      public final IntValue spreadThreshold;
      public final IntValue maxCount;

      public ProjectileSpread(Builder builder) {
         super();
         builder.comment("Properties relating to projectile spread").push("projectile_spread");
         this.spreadThreshold = builder.comment(
               "The amount of time in milliseconds before logic to apply spread is skipped. The value indicates a reasonable amount of time before a weapon is considered stable again."
            )
            .defineInRange("spreadThreshold", 300, 0, 1000);
         this.maxCount = builder.comment(
               "The amount of times a player has to shoot within the spread threshold before the maximum amount of spread is applied. Setting the value higher means it will take longer for the spread to be applied."
            )
            .defineInRange("maxCount", 10, 1, Integer.MAX_VALUE);
         builder.pop();
      }
   }

   public static class Raids {
      public final BooleanValue raidsEnabled;
      public final DoubleValue nightlyRaidChance;
      public final IntValue minDaysBetweenRaids;
      public final IntValue raidTimeoutMinutes;

      public Raids(Builder builder) {
         super();
         builder.comment("Mini-Raid Configuration").push("raids");
         this.raidsEnabled = builder.comment("If enabled, mini-raids can spawn at night based on player progression.").define("raidsEnabled", true);
         this.nightlyRaidChance = builder.comment(
               new String[]{
                  "Chance each night for a raid to spawn near a valid player (0.0 = never, 1.0 = always).",
                  "Set to 0.0 to effectively disable raids without turning off the system entirely."
               }
            )
            .defineInRange("nightlyRaidChance", 0.2, 0.0, 1.0);
         this.minDaysBetweenRaids = builder.comment(
               new String[]{
                  "Minimum number of days that must pass between natural raid spawns.",
                  "Set to 0 to allow raids every night (if chance succeeds).",
                  "Set to 1 to allow raids every other night.",
                  "Set to 2 or higher to space out raids further."
               }
            )
            .defineInRange("minDaysBetweenRaids", 2, 0, 100);
         this.raidTimeoutMinutes = builder.comment(
               new String[]{"Time in minutes before a raid automatically fails if the boss is not defeated.", "Default: 10 minutes"}
            )
            .defineInRange("raidTimeoutMinutes", 20, 0, 60);
         builder.pop();
      }
   }

   public static class Server {
      public final DoubleValue gunShotMaxDistance;
      public final DoubleValue reloadMaxDistance;
      public final IntValue cooldownThreshold;
      public final Config.Server.Experimental experimental;
      public final BooleanValue bloodFromAnyDamage;

      public Server(Builder builder) {
         super();
         builder.push("server");
         this.bloodFromAnyDamage = builder.comment(
            "Blood particles from damage that did not come from a Scorched Guns projectile: melee, bows,",
            "and a player's pets. Only hits of at least 0.5 damage, and only players within 32 blocks, are",
            "told about it.")
            .define("bloodFromAnyDamage", false);
         builder.comment("Stun Grenade related properties").push("grenade");
         builder.pop();
         builder.comment("Audio properties").push("audio");
         this.gunShotMaxDistance = builder.comment("The maximum distance weapons can be heard by players.")
            .defineInRange("gunShotMaxDistance", 100.0, 0.0, Double.MAX_VALUE);
         this.reloadMaxDistance = builder.comment("The maximum distance reloading can be heard by players.")
            .defineInRange("reloadMaxDistance", 24.0, 0.0, Double.MAX_VALUE);
         builder.pop();
         this.cooldownThreshold = builder.comment(
               "The maximum amount of cooldown time remaining before the server will accept another shoot packet from a client. This allows for a litle slack since the server may be lagging"
            )
            .defineInRange("cooldownThreshold", 0, 75, 1000);
         this.experimental = new Config.Server.Experimental(builder);
         builder.pop();
      }

      public static class Experimental {
         public final BooleanValue forceDyeableAttachments;

         public Experimental(Builder builder) {
            super();
            builder.push("experimental");
            this.forceDyeableAttachments = builder.comment(
                  "Forces all attachments to be dyeable regardless if they have an affect on the model. This is useful if your server uses custom models for attachments and the models have dyeable elements"
               )
               .define("forceDyeableAttachments", false);
            builder.pop();
         }
      }
   }

   public static class Sounds {
      public final BooleanValue playSoundWhenHeadshot;
      public final ConfigValue<String> headshotSound;
      public final BooleanValue playSoundWhenCritical;
      public final ConfigValue<String> criticalSound;
      public final IntValue hitSoundDelayTicks;
      public final DoubleValue hitSoundVolume;
      public final DoubleValue hitSoundPitch;
      public final DoubleValue impactSoundDistance;
      public final DoubleValue gunSoundVolume;

      public Sounds(Builder builder) {
         super();
         builder.comment("Control sounds triggered by guns").push("sounds");
         this.playSoundWhenHeadshot = builder.comment("If true, a sound will play when you successfully hit a headshot on a entity with a gun")
            .define("playSoundWhenHeadshot", true);
         this.headshotSound = builder.comment("The sound to play when a headshot occurs")
            .define("headshotSound", "minecraft:entity.player.attack.knockback");
         this.playSoundWhenCritical = builder.comment("If true, a sound will play when you successfully hit a critical on a entity with a gun")
            .define("playSoundWhenCritical", true);
         this.criticalSound = builder.comment("The sound to play when a critical occurs").define("criticalSound", "minecraft:entity.player.attack.crit");
         this.hitSoundDelayTicks = builder.comment(
               "Ticks to wait before playing a hit sound. The gun's own fire sounds are long (about 1 s on average, 3.8 s for a carbine), so a hit sound played in the same tick as the shot is masked by it and reads as no feedback at all. 0 plays it immediately")
            .defineInRange("hitSoundDelayTicks", 3, 0, 20);
         this.hitSoundVolume = builder.comment(
               "Volume of hit sounds. The gunshot itself starts at 1.0, so a hit sound at equal volume is the one that loses; above 1.0 makes it stand out")
            .defineInRange("hitSoundVolume", 2.0, 0.0, 8.0);
         this.hitSoundPitch = builder.comment(
               "Pitch of hit sounds, on top of a small random spread. Above 1.0 lifts the click above the gunshot's frequency band, which is what makes it audible under a long fire sound")
            .defineInRange("hitSoundPitch", 1.8, 0.5, 2.0);
         this.impactSoundDistance = builder.comment("The maximum distance impact sounds from bullet can be heard")
            .defineInRange("impactSoundDistance", 32.0, 0.0, 32.0);
         this.gunSoundVolume = builder.comment(
               "Client-side volume multiplier for Scorched Guns gun sounds (shots, pre-fire and reloads) from every shooter.",
               "1.0 = original volume, 0.7 = 70%, 0.0 = silent. Only affects this client."
            )
            .defineInRange("gunSoundVolume", 0.7, 0.0, 2.0);
         builder.pop();
      }
   }

   public static class StunGrenades {
      public final Config.Blind blind;
      public final Config.Deafen deafen;

      public StunGrenades(Builder builder) {
         super();
         builder.comment("Properties relating to stun grenades").push("stun_grenades");
         this.blind = new Config.Blind(builder);
         this.deafen = new Config.Deafen(builder);
         builder.pop();
      }
   }
}
