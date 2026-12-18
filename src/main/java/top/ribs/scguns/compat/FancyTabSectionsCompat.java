package top.ribs.scguns.compat;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredItem;
import net.mcexpanded.fancytabsections.FancyTabSections;
import net.mcexpanded.fancytabsections.Section.SectionColored;
import top.ribs.scguns.init.ModItems;
import top.ribs.scguns.item.GunItem;
import top.ribs.scguns.util.GunAmmo;

/**
 * Optional Fancy Tab Sections (fancytabsections) integration for the Scorched Guns creative tab.
 *
 * <p>FTS replaces the tab's display-items generator when sections are registered for that tab,
 * so this class re-registers all 140 guns in blueprint-family sections. Each stack is built with
 * the same full-magazine data as {@code CreativeTabHelper.addItemWithFullAmmo}, just lazily via
 * a supplier so it is resolved when the creative tab is built rather than during mod construction.</p>
 *
 * <p>Only loaded when fancytabsections is present on the client; see {@code ScorchedGuns}.</p>
 */
public final class FancyTabSectionsCompat {
   private static final ResourceLocation GUN_TAB = ResourceLocation.fromNamespaceAndPath("scguns", "scorched_guns_tab");

   private FancyTabSectionsCompat() {
   }

   public static void register() {
      // ---- antique_blueprint (12 guns) ----
      SectionColored antique = section("blueprint_antique", "antique_blueprint", ModItems.ANTIQUE_BLUEPRINT, 0xFF6B4A2C);
      addGun(antique, ModItems.FLINTLOCK_PISTOL);
      addGun(antique, ModItems.HANDCANNON);
      addGun(antique, ModItems.MUSKET);
      addGun(antique, ModItems.BLUNDERBUSS);
      addGun(antique, ModItems.DOUBLET);
      addGun(antique, ModItems.REPEATING_MUSKET);
      addGun(antique, ModItems.LONGARM);
      addGun(antique, ModItems.FENCER_CARABINE);
      addGun(antique, ModItems.FENCER_THUMPER);
      addGun(antique, ModItems.LASER_MUSKET);
      addGun(antique, ModItems.PLASMABUSS);
      addGun(antique, ModItems.TESLOCK_RIFLE);
      register(antique);

      // ---- frontier_blueprint (11 guns) ----
      // Frontier — includes kiln_gun, which the Frontier blueprint page lists as a lore-only entry
      // (BlueprintScreen.LORE_ONLY_ITEMS; it has no gun-bench recipe).
      SectionColored frontier = section("blueprint_frontier", "frontier_blueprint", ModItems.FRONTIER_BLUEPRINT, 0xFF5C6B39);
      addGun(frontier, ModItems.PAX);
      addGun(frontier, ModItems.WINNIE);
      addGun(frontier, ModItems.WINNIE_MILLEND);
      addGun(frontier, ModItems.RED_RAYDAR);
      addGun(frontier, ModItems.CALLWELL_CONVERSION);
      addGun(frontier, ModItems.CALLWELL);
      addGun(frontier, ModItems.CALLWELL_TERMINAL);
      addGun(frontier, ModItems.SAKETINI);
      addGun(frontier, ModItems.SAKETINI_IRONPORT);
      addGun(frontier, ModItems.BIG_BORE);
      addGun(frontier, ModItems.KILN_GUN);
      register(frontier);

      // ---- copper_blueprint (11 guns) ----
      // Rust Ridge (copper) — includes scrapper (gun-bench recipe id uses the older scrap_sidearm name).
      SectionColored copper = section("blueprint_copper", "copper_blueprint", ModItems.COPPER_BLUEPRINT, 0xFF8F4A2A);
      addGun(copper, ModItems.SCRAPPER);
      addGun(copper, ModItems.RUSTY_GNAT);
      addGun(copper, ModItems.UMAX_PISTOL);
      addGun(copper, ModItems.MAKESHIFT_RIFLE);
      addGun(copper, ModItems.BOOMSTICK);
      addGun(copper, ModItems.BRUISER);
      addGun(copper, ModItems.LLR_DIRECTOR);
      addGun(copper, ModItems.BIRDFEEDER);
      addGun(copper, ModItems.WHISTLER);
      addGun(copper, ModItems.BLOOPER);
      addGun(copper, ModItems.ARC_WORKER);
      register(copper);

      // ---- iron_blueprint (18 guns) ----
      // Federal (iron) — includes iron_javelin (gun-bench recipe id uses the older iron_javeline name).
      SectionColored iron = section("blueprint_iron", "iron_blueprint", ModItems.IRON_BLUEPRINT, 0xFF3E5C78);
      addGun(iron, ModItems.DEFENDER_PISTOL);
      addGun(iron, ModItems.TRENCHUR);
      addGun(iron, ModItems.GREASER_SMG);
      addGun(iron, ModItems.M3_CARABINE);
      addGun(iron, ModItems.M3_MARKSMAN);
      addGun(iron, ModItems.COMBAT_SHOTGUN);
      addGun(iron, ModItems.VENTURI);
      addGun(iron, ModItems.IRON_JAVELIN);
      addGun(iron, ModItems.IRON_SPEAR);
      addGun(iron, ModItems.AUVTOMAG);
      addGun(iron, ModItems.PULSAR);
      addGun(iron, ModItems.GYROJET_PISTOL);
      addGun(iron, ModItems.BRAWLER);
      addGun(iron, ModItems.CRUSADER);
      addGun(iron, ModItems.MK43_RIFLE);
      addGun(iron, ModItems.TRIQUETRA);
      addGun(iron, ModItems.ROCKET_RIFLE);
      addGun(iron, ModItems.ULTRA_KNIGHT_HAWK);
      register(iron);

      // ---- ocean_blueprint (7 guns) ----
      SectionColored ocean = section("blueprint_ocean", "ocean_blueprint", ModItems.OCEAN_BLUEPRINT, 0xFF1F5B64);
      addGun(ocean, ModItems.FLOUNDERGAT);
      addGun(ocean, ModItems.HYPERBARIA);
      addGun(ocean, ModItems.MARLIN);
      addGun(ocean, ModItems.BOMB_LANCE);
      addGun(ocean, ModItems.HULLBREAKER);
      addGun(ocean, ModItems.SEQUOIA);
      addGun(ocean, ModItems.SPIRULIDA);
      register(ocean);

      // ---- wrecker_blueprint (12 guns) ----
      SectionColored wrecker = section("blueprint_wrecker", "wrecker_blueprint", ModItems.WRECKER_BLUEPRINT, 0xFF7A2E2E);
      addGun(wrecker, ModItems.MOKOVA);
      addGun(wrecker, ModItems.MAK_MKII);
      addGun(wrecker, ModItems.STILETTO);
      addGun(wrecker, ModItems.RAILWORKER);
      addGun(wrecker, ModItems.TURNPIKE);
      addGun(wrecker, ModItems.KILLER_23);
      addGun(wrecker, ModItems.HOMEMAKER);
      addGun(wrecker, ModItems.KALASKAH);
      addGun(wrecker, ModItems.BASKER);
      addGun(wrecker, ModItems.TL_RUNNER);
      addGun(wrecker, ModItems.STIGG);
      addGun(wrecker, ModItems.WHIZZBANGER);
      register(wrecker);

      // ---- diamond_steel_blueprint (21 guns) ----
      SectionColored diamond_steel = section("blueprint_diamond_steel", "diamond_steel_blueprint", ModItems.DIAMOND_STEEL_BLUEPRINT, 0xFF4A3C7A);
      addGun(diamond_steel, ModItems.KRAUSER);
      addGun(diamond_steel, ModItems.SOUL_DRUMMER);
      addGun(diamond_steel, ModItems.VALORA);
      addGun(diamond_steel, ModItems.UPPERCUT);
      addGun(diamond_steel, ModItems.MICINA);
      addGun(diamond_steel, ModItems.PRUSH_GUN);
      addGun(diamond_steel, ModItems.DRILL);
      addGun(diamond_steel, ModItems.DRILL_CONVERSION);
      addGun(diamond_steel, ModItems.LOCKEWOOD);
      addGun(diamond_steel, ModItems.ZILK_45);
      addGun(diamond_steel, ModItems.RG_JIGSAW);
      addGun(diamond_steel, ModItems.NAILER);
      addGun(diamond_steel, ModItems.INERTIAL);
      addGun(diamond_steel, ModItems.MINKSY);
      addGun(diamond_steel, ModItems.MAS_PEDDLER);
      addGun(diamond_steel, ModItems.MAS_55);
      addGun(diamond_steel, ModItems.INQUISITOR);
      addGun(diamond_steel, ModItems.PLASGUN);
      addGun(diamond_steel, ModItems.TRUANT);
      addGun(diamond_steel, ModItems.CYCLONE);
      addGun(diamond_steel, ModItems.SHARD_CULLER);
      register(diamond_steel);

      // ---- treated_brass_blueprint (21 guns) ----
      SectionColored treated_brass = section("blueprint_treated_brass", "treated_brass_blueprint", ModItems.TREATED_BRASS_BLUEPRINT, 0xFF806A2A);
      addGun(treated_brass, ModItems.M22_WALTZ);
      addGun(treated_brass, ModItems.WALTZ_CONVERSION);
      addGun(treated_brass, ModItems.OSGOOD_50);
      addGun(treated_brass, ModItems.GRANDLE_OG);
      addGun(treated_brass, ModItems.GRANDLE);
      addGun(treated_brass, ModItems.COGLOADER);
      addGun(treated_brass, ModItems.GALE);
      addGun(treated_brass, ModItems.JR_WRISTBREAKER);
      addGun(treated_brass, ModItems.JACKHAMMER);
      addGun(treated_brass, ModItems.HOWLER);
      addGun(treated_brass, ModItems.HOWLER_CONVERSION);
      addGun(treated_brass, ModItems.GAUSS_RIFLE);
      addGun(treated_brass, ModItems.LIBERTAS);
      addGun(treated_brass, ModItems.NIAMI);
      addGun(treated_brass, ModItems.HAMMER_GL);
      addGun(treated_brass, ModItems.SPITFIRE);
      addGun(treated_brass, ModItems.GATTALER);
      addGun(treated_brass, ModItems.THUNDERHEAD);
      addGun(treated_brass, ModItems.SCRATCHES);
      addGun(treated_brass, ModItems.CR4K_MINING_LASER);
      addGun(treated_brass, ModItems.DOZIER_RL);
      register(treated_brass);

      // ---- piglin_blueprint (7 guns) ----
      // Piglin — includes blasphemy (empty_blasphemy recipe) and super_shotgun (piglin loot/trade).
      SectionColored piglin = section("blueprint_piglin", "piglin_blueprint", ModItems.PIGLIN_BLUEPRINT, 0xFF7A3A20);
      addGun(piglin, ModItems.BLASPHEMY);
      addGun(piglin, ModItems.PYROCLASTIC_FLOW);
      addGun(piglin, ModItems.FREYR);
      addGun(piglin, ModItems.MANGALITSA);
      addGun(piglin, ModItems.VULCANIC_REPEATER);
      addGun(piglin, ModItems.TROTTERS);
      addGun(piglin, ModItems.SUPER_SHOTGUN);
      register(piglin);

      // ---- deep_dark_blueprint (4 guns) ----
      SectionColored deep_dark = section("blueprint_deep_dark", "deep_dark_blueprint", ModItems.DEEP_DARK_BLUEPRINT, 0xFF253E48);
      addGun(deep_dark, ModItems.WHISPERS);
      addGun(deep_dark, ModItems.ECHOES_2);
      addGun(deep_dark, ModItems.SCULK_RESONATOR);
      addGun(deep_dark, ModItems.FORLORN_HOPE);
      register(deep_dark);

      // ---- end_blueprint (6 guns) ----
      // End — includes raygun (recipe id ray_gun).
      SectionColored end = section("blueprint_end", "end_blueprint", ModItems.END_BLUEPRINT, 0xFF4B2E6B);
      addGun(end, ModItems.CARAPICE);
      addGun(end, ModItems.SHELLURKER);
      addGun(end, ModItems.WEEVIL);
      addGun(end, ModItems.DARK_MATTER);
      addGun(end, ModItems.LONE_WONDER);
      addGun(end, ModItems.RAYGUN);
      register(end);

      // ---- scorched_blueprint (10 guns) ----
      SectionColored scorched = section("blueprint_scorched", "scorched_blueprint", ModItems.SCORCHED_BLUEPRINT, 0xFF7A3420);
      addGun(scorched, ModItems.PRIMA_MATERIA);
      addGun(scorched, ModItems.RAT_KING_AND_QUEEN);
      addGun(scorched, ModItems.LOCUST);
      addGun(scorched, ModItems.STERILIZER);
      addGun(scorched, ModItems.NEWBORN_CYST);
      addGun(scorched, ModItems.EARTHS_CORPSE);
      addGun(scorched, ModItems.FLAYED_GOD);
      addGun(scorched, ModItems.NERVEPINCH);
      addGun(scorched, ModItems.TERRA_INCOGNITA);
      addGun(scorched, ModItems.ASTELLA);
      register(scorched);

   }

   private static SectionColored section(String id, String titleKey, DeferredItem<? extends Item> blueprint, int bannerColor) {
      return new SectionColored(ResourceLocation.fromNamespaceAndPath("scguns", id))
            .setTitle(Component.translatable("item.scguns." + titleKey))
            .setDisplayItem(registryAccess -> new ItemStack(blueprint.get()))
            .setBannerColor(bannerColor)
            .setTextColor(0xFFFFF4DC)
            .setTextShadow(true);
   }

   private static void addGun(SectionColored section, DeferredItem<? extends Item> item) {
      section.add(() -> fullAmmo(item.get()));
   }

   private static ItemStack fullAmmo(Item item) {
      ItemStack stack = new ItemStack(item);
      if (item instanceof GunItem gunItem) {
         GunAmmo.setOrCreate(stack, gunItem.getGun().getReloads().getMaxAmmo());
      }
      return stack;
   }

   private static void register(SectionColored section) {
      FancyTabSections.addSection(GUN_TAB, section);
   }
}
