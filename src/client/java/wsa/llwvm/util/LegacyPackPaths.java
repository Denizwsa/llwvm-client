package wsa.llwvm.util;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;

/**
 * 1.8-era resource pack path translation. Pre-1.13 packs keep the old layout
 * ({@code textures/blocks/}, {@code textures/items/}) and many old texture
 * names ({@code grass_side.png}, {@code planks_oak.png}, {@code wool_colored_*},
 * ...). A legacy pack is wrapped so its lookups are translated, and the
 * resource manager falls back legacy->modern so 1.8 models that reference
 * {@code blocks/...} still resolve against modern vanilla.
 */
public final class LegacyPackPaths {
   /** 1.8 block texture name (no folder) -> modern name. */
   private static final Map<String, String> BLOCK_RENAMES = new HashMap<>();
   /** 1.8 item texture path under textures/items (no folder) -> modern path under textures/item. */
   private static final Map<String, String> ITEM_RENAMES = new HashMap<>();
   private static final Map<String, String> BLOCK_REVERSE = new HashMap<>();
   private static final Map<String, String> ITEM_REVERSE = new HashMap<>();

   private LegacyPackPaths() {
      BLOCK_RENAMES.put("cobblestone_mossyOLD", "mossy_cobblestone");
      BLOCK_RENAMES.put("planks_oakOLD", "oak_planks");
      BLOCK_RENAMES.put("comparator_off", "comparator");
      BLOCK_RENAMES.put("deadbush", "dead_bush");
      BLOCK_RENAMES.put("dirt_podzol_side", "podzol_side");
      BLOCK_RENAMES.put("dirt_podzol_top", "podzol_top");
      BLOCK_RENAMES.put("endframe_eye", "end_portal_frame_eye");
      BLOCK_RENAMES.put("endframe_side", "end_portal_frame_side");
      BLOCK_RENAMES.put("endframe_top", "end_portal_frame_top");
      BLOCK_RENAMES.put("farmland_dry", "farmland");
      BLOCK_RENAMES.put("farmland_wet", "farmland_moist");
      BLOCK_RENAMES.put("fire_layer_0", "fire_0");
      BLOCK_RENAMES.put("fire_layer_1", "fire_1");
      BLOCK_RENAMES.put("flower_allium", "allium");
      BLOCK_RENAMES.put("flower_blue_orchid", "blue_orchid");
      BLOCK_RENAMES.put("flower_dandelion", "dandelion");
      BLOCK_RENAMES.put("flower_houstonia", "azure_bluet");
      BLOCK_RENAMES.put("flower_oxeye_daisy", "oxeye_daisy");
      BLOCK_RENAMES.put("flower_paeonia", "peony");
      BLOCK_RENAMES.put("flower_rose", "poppy");
      BLOCK_RENAMES.put("flower_tulip_orange", "orange_tulip");
      BLOCK_RENAMES.put("flower_tulip_pink", "pink_tulip");
      BLOCK_RENAMES.put("flower_tulip_red", "red_tulip");
      BLOCK_RENAMES.put("flower_tulip_white", "white_tulip");
      BLOCK_RENAMES.put("ice_packed", "packed_ice");
      BLOCK_RENAMES.put("itemframe_background", "item_frame");
      BLOCK_RENAMES.put("leaves_dark_oak", "dark_oak_leaves");
      BLOCK_RENAMES.put("log_dark_oak", "dark_oak_log");
      BLOCK_RENAMES.put("mob_spawner", "spawner");
      BLOCK_RENAMES.put("mushroom_block_skin_brown", "brown_mushroom_block");
      BLOCK_RENAMES.put("mushroom_block_skin_red", "red_mushroom_block");
      BLOCK_RENAMES.put("mushroom_block_skin_stem", "mushroom_stem");
      BLOCK_RENAMES.put("mushroom_brown", "brown_mushroom");
      BLOCK_RENAMES.put("mushroom_red", "red_mushroom");
      BLOCK_RENAMES.put("noteblock", "note_block");
      BLOCK_RENAMES.put("piston_stop_sticky", "piston_bottom");
      BLOCK_RENAMES.put("piston_top_normal", "piston_top");
      BLOCK_RENAMES.put("quartz_block_chiseled_top", "chiseled_quartz_block_top");
      BLOCK_RENAMES.put("quartz_ore", "nether_quartz_ore");
      BLOCK_RENAMES.put("rail_activator_powered", "activator_rail_on");
      BLOCK_RENAMES.put("rail_detector_powered", "detector_rail_on");
      BLOCK_RENAMES.put("rail_golden_powered", "powered_rail_on");
      BLOCK_RENAMES.put("rail_normal_turned", "rail_corner");
      BLOCK_RENAMES.put("red_sandstone_carved", "red_sandstone");
      BLOCK_RENAMES.put("red_sandstone_smooth", "smooth_red_sandstone");
      BLOCK_RENAMES.put("sandstone_carved", "sandstone");
      BLOCK_RENAMES.put("sandstone_smooth", "smooth_sandstone");
      BLOCK_RENAMES.put("sponge_wet", "wet_sponge");
      BLOCK_RENAMES.put("stone_andesite", "andesite");
      BLOCK_RENAMES.put("stone_andesite_smooth", "polished_andesite");
      BLOCK_RENAMES.put("stone_diorite", "diorite");
      BLOCK_RENAMES.put("stone_diorite_smooth", "polished_diorite");
      BLOCK_RENAMES.put("stone_granite", "granite");
      BLOCK_RENAMES.put("stone_granite_smooth", "polished_granite");
      BLOCK_RENAMES.put("stonebrick_carved", "chiseled_stone_bricks");
      BLOCK_RENAMES.put("tallgrass", "tall_grass_top");
      BLOCK_RENAMES.put("torch_on", "torch");
      BLOCK_RENAMES.put("trip_wire", "tripwire");
      BLOCK_RENAMES.put("trip_wire_source", "tripwire_hook");
      BLOCK_RENAMES.put("waterlily", "lily_pad");
      BLOCK_RENAMES.put("web", "cobweb");
      BLOCK_RENAMES.put("redstone_lamp_off", "redstone_lamp");
      BLOCK_RENAMES.put("repeater_off", "repeater");
      BLOCK_RENAMES.put("redstone_dot", "redstone_dust_dot");
      BLOCK_RENAMES.put("redstone_dust_cross_overlay", "redstone_dust_overlay");
      BLOCK_RENAMES.put("redstone_ew", "redstone_dust_line0");
      BLOCK_RENAMES.put("melon_stem_connected", "melon_stem");
      BLOCK_RENAMES.put("melon_stem_disconnected", "melon_stem");
      BLOCK_RENAMES.put("pumpkin_stem_connected", "pumpkin_stem");
      BLOCK_RENAMES.put("pumpkin_stem_disconnected", "pumpkin_stem");
      BLOCK_RENAMES.put("sapling_acacia", "acacia_sapling");
      BLOCK_RENAMES.put("sapling_birch", "birch_sapling");
      BLOCK_RENAMES.put("sapling_jungle", "jungle_sapling");
      BLOCK_RENAMES.put("sapling_oak", "oak_sapling");
      BLOCK_RENAMES.put("sapling_roofed_oak", "dark_oak_sapling");
      BLOCK_RENAMES.put("sapling_spruce", "spruce_sapling");
      BLOCK_RENAMES.put("carrots_stage_0", "carrots_stage0");
      BLOCK_RENAMES.put("carrots_stage_1", "carrots_stage1");
      BLOCK_RENAMES.put("carrots_stage_2", "carrots_stage2");
      BLOCK_RENAMES.put("carrots_stage_3", "carrots_stage3");
      BLOCK_RENAMES.put("potatoes_stage_0", "potatoes_stage0");
      BLOCK_RENAMES.put("potatoes_stage_1", "potatoes_stage1");
      BLOCK_RENAMES.put("potatoes_stage_2", "potatoes_stage2");
      BLOCK_RENAMES.put("potatoes_stage_3", "potatoes_stage3");
      BLOCK_RENAMES.put("wheat_stage_0", "wheat_stage0");
      BLOCK_RENAMES.put("wheat_stage_1", "wheat_stage1");
      BLOCK_RENAMES.put("wheat_stage_2", "wheat_stage2");
      BLOCK_RENAMES.put("wheat_stage_3", "wheat_stage3");
      BLOCK_RENAMES.put("wheat_stage_4", "wheat_stage4");
      BLOCK_RENAMES.put("wheat_stage_5", "wheat_stage5");
      BLOCK_RENAMES.put("wheat_stage_6", "wheat_stage6");
      BLOCK_RENAMES.put("wheat_stage_7", "wheat_stage7");
      BLOCK_RENAMES.put("nether_wart_stage_0", "nether_wart_stage0");
      BLOCK_RENAMES.put("nether_wart_stage_1", "nether_wart_stage1");
      BLOCK_RENAMES.put("nether_wart_stage_2", "nether_wart_stage2");
      BLOCK_RENAMES.put("cocoa_stage_0", "cocoa_stage0");
      BLOCK_RENAMES.put("cocoa_stage_1", "cocoa_stage1");
      BLOCK_RENAMES.put("cocoa_stage_2", "cocoa_stage2");
      BLOCK_RENAMES.put("door_acacia_upper", "acacia_door_top");
      BLOCK_RENAMES.put("door_acacia_lower", "acacia_door_bottom");
      BLOCK_RENAMES.put("door_birch_upper", "birch_door_top");
      BLOCK_RENAMES.put("door_birch_lower", "birch_door_bottom");
      BLOCK_RENAMES.put("door_dark_oak_upper", "dark_oak_door_top");
      BLOCK_RENAMES.put("door_dark_oak_lower", "dark_oak_door_bottom");
      BLOCK_RENAMES.put("door_jungle_upper", "jungle_door_top");
      BLOCK_RENAMES.put("door_jungle_lower", "jungle_door_bottom");
      BLOCK_RENAMES.put("door_spruce_upper", "spruce_door_top");
      BLOCK_RENAMES.put("door_spruce_lower", "spruce_door_bottom");
      BLOCK_RENAMES.put("door_wood_upper", "oak_door_top");
      BLOCK_RENAMES.put("door_wood_lower", "oak_door_bottom");
      BLOCK_RENAMES.put("glass_white", "white_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_white", "white_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_orange", "orange_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_orange", "orange_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_magenta", "magenta_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_magenta", "magenta_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_light_blue", "light_blue_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_light_blue", "light_blue_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_yellow", "yellow_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_yellow", "yellow_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_lime", "lime_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_lime", "lime_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_pink", "pink_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_pink", "pink_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_gray", "gray_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_gray", "gray_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_silver", "light_gray_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_silver", "light_gray_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_cyan", "cyan_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_cyan", "cyan_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_purple", "purple_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_purple", "purple_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_blue", "blue_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_blue", "blue_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_brown", "brown_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_brown", "brown_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_green", "green_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_green", "green_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_red", "red_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_red", "red_stained_glass_pane_top");
      BLOCK_RENAMES.put("glass_black", "black_stained_glass");
      BLOCK_RENAMES.put("glass_pane_top_black", "black_stained_glass_pane_top");
      BLOCK_RENAMES.put("double_plant_fern_bottom", "large_fern_bottom");
      BLOCK_RENAMES.put("double_plant_fern_top", "large_fern_top");
      BLOCK_RENAMES.put("double_plant_grass_bottom", "tall_grass_bottom");
      BLOCK_RENAMES.put("double_plant_grass_top", "tall_grass_top");
      BLOCK_RENAMES.put("double_plant_paeonia_bottom", "peony_bottom");
      BLOCK_RENAMES.put("double_plant_paeonia_top", "peony_top");
      BLOCK_RENAMES.put("double_plant_rose_bottom", "rose_bush_bottom");
      BLOCK_RENAMES.put("double_plant_rose_top", "rose_bush_top");
      BLOCK_RENAMES.put("double_plant_sunflower_bottom", "sunflower_bottom");
      BLOCK_RENAMES.put("double_plant_sunflower_top", "sunflower_top");
      BLOCK_RENAMES.put("double_plant_sunflower_back", "sunflower_back");
      BLOCK_RENAMES.put("double_plant_sunflower_front", "sunflower_front");
      BLOCK_RENAMES.put("double_plant_syringa_bottom", "lilac_bottom");
      BLOCK_RENAMES.put("double_plant_syringa_top", "lilac_top");
      ITEM_RENAMES.put("banner_base", "banner");
      ITEM_RENAMES.put("door_acacia", "acacia_door");
      ITEM_RENAMES.put("door_birch", "birch_door");
      ITEM_RENAMES.put("door_dark_oak", "dark_oak_door");
      ITEM_RENAMES.put("door_iron", "iron_door");
      ITEM_RENAMES.put("door_jungle", "jungle_door");
      ITEM_RENAMES.put("door_spruce", "spruce_door");
      ITEM_RENAMES.put("door_wood", "oak_door");
      ITEM_RENAMES.put("fireball", "fire_charge");
      ITEM_RENAMES.put("fireworks", "firework_rocket");
      ITEM_RENAMES.put("fireworks_charge", "firework_star");
      ITEM_RENAMES.put("fireworks_charge_overlay", "firework_star_overlay");
      ITEM_RENAMES.put("fish_clownfish_raw", "tropical_fish");
      ITEM_RENAMES.put("fish_cod_cooked", "cooked_cod");
      ITEM_RENAMES.put("fish_cod_raw", "cod");
      ITEM_RENAMES.put("fish_pufferfish_raw", "pufferfish");
      ITEM_RENAMES.put("fish_salmon_cooked", "cooked_salmon");
      ITEM_RENAMES.put("fish_salmon_raw", "salmon");
      ITEM_RENAMES.put("fishing_rod_uncast", "fishing_rod");
      ITEM_RENAMES.put("gold_horse_armor", "golden_horse_armor");
      ITEM_RENAMES.put("map_filled_markings", "filled_map_markings");
      ITEM_RENAMES.put("minecart_chest", "chest_minecart");
      ITEM_RENAMES.put("minecart_command_block", "command_block_minecart");
      ITEM_RENAMES.put("minecart_furnace", "furnace_minecart");
      ITEM_RENAMES.put("minecart_hopper", "hopper_minecart");
      ITEM_RENAMES.put("minecart_normal", "minecart");
      ITEM_RENAMES.put("minecart_tnt", "tnt_minecart");
      ITEM_RENAMES.put("potion_bottle_drinkable", "potion_bottle_empty");
      ITEM_RENAMES.put("potion_bottle_splash", "splash_potion_bottle");
      ITEM_RENAMES.put("quiver", "bow");
      ITEM_RENAMES.put("redstone_dust", "redstone");
      ITEM_RENAMES.put("seeds_melon", "melon_seeds");
      ITEM_RENAMES.put("seeds_pumpkin", "pumpkin_seeds");
      ITEM_RENAMES.put("seeds_wheat", "wheat_seeds");
      ITEM_RENAMES.put("spider_eye_fermented", "fermented_spider_eye");
      ITEM_RENAMES.put("wooden_armorstand", "armor_stand");
      ITEM_RENAMES.put("dye_powder_white", "white_dye");
      ITEM_RENAMES.put("dye_powder_orange", "orange_dye");
      ITEM_RENAMES.put("dye_powder_magenta", "magenta_dye");
      ITEM_RENAMES.put("dye_powder_light_blue", "light_blue_dye");
      ITEM_RENAMES.put("dye_powder_yellow", "yellow_dye");
      ITEM_RENAMES.put("dye_powder_lime", "lime_dye");
      ITEM_RENAMES.put("dye_powder_pink", "pink_dye");
      ITEM_RENAMES.put("dye_powder_gray", "gray_dye");
      ITEM_RENAMES.put("dye_powder_silver", "light_gray_dye");
      ITEM_RENAMES.put("dye_powder_cyan", "cyan_dye");
      ITEM_RENAMES.put("dye_powder_purple", "purple_dye");
      ITEM_RENAMES.put("dye_powder_blue", "blue_dye");
      ITEM_RENAMES.put("dye_powder_brown", "brown_dye");
      ITEM_RENAMES.put("dye_powder_green", "green_dye");
      ITEM_RENAMES.put("dye_powder_red", "red_dye");
      ITEM_RENAMES.put("dye_powder_black", "black_dye");
   }

   static {
      BLOCK_RENAMES.put("grass_side", "grass_block_side");
      BLOCK_RENAMES.put("grass_top", "grass_block_top");
      BLOCK_RENAMES.put("grass_side_overlay", "grass_block_side_overlay");
      BLOCK_RENAMES.put("grass_side_snowed", "grass_block_snow");
      BLOCK_RENAMES.put("stonebrick", "stone_bricks");
      BLOCK_RENAMES.put("stonebrick_cracked", "cracked_stone_bricks");
      BLOCK_RENAMES.put("stonebrick_mossy", "mossy_stone_bricks");
      BLOCK_RENAMES.put("brick", "bricks");
      BLOCK_RENAMES.put("clay_hardened", "terracotta");
      BLOCK_RENAMES.put("planks_oak", "oak_planks");
      BLOCK_RENAMES.put("planks_spruce", "spruce_planks");
      BLOCK_RENAMES.put("planks_birch", "birch_planks");
      BLOCK_RENAMES.put("planks_jungle", "jungle_planks");
      BLOCK_RENAMES.put("planks_acacia", "acacia_planks");
      BLOCK_RENAMES.put("planks_big_oak", "dark_oak_planks");
      BLOCK_RENAMES.put("log_oak", "oak_log");
      BLOCK_RENAMES.put("log_oak_top", "oak_log_top");
      BLOCK_RENAMES.put("log_spruce", "spruce_log");
      BLOCK_RENAMES.put("log_spruce_top", "spruce_log_top");
      BLOCK_RENAMES.put("log_birch", "birch_log");
      BLOCK_RENAMES.put("log_birch_top", "birch_log_top");
      BLOCK_RENAMES.put("log_jungle", "jungle_log");
      BLOCK_RENAMES.put("log_jungle_top", "jungle_log_top");
      BLOCK_RENAMES.put("log_acacia", "acacia_log");
      BLOCK_RENAMES.put("log_acacia_top", "acacia_log_top");
      BLOCK_RENAMES.put("log_big_oak", "dark_oak_log");
      BLOCK_RENAMES.put("log_big_oak_top", "dark_oak_log_top");
      BLOCK_RENAMES.put("leaves_oak", "oak_leaves");
      BLOCK_RENAMES.put("leaves_spruce", "spruce_leaves");
      BLOCK_RENAMES.put("leaves_birch", "birch_leaves");
      BLOCK_RENAMES.put("leaves_jungle", "jungle_leaves");
      BLOCK_RENAMES.put("leaves_acacia", "acacia_leaves");
      BLOCK_RENAMES.put("leaves_big_oak", "dark_oak_leaves");
      BLOCK_RENAMES.put("door_wood_upper", "oak_door_top");
      BLOCK_RENAMES.put("door_wood_lower", "oak_door_bottom");
      BLOCK_RENAMES.put("door_spruce_upper", "spruce_door_top");
      BLOCK_RENAMES.put("door_spruce_lower", "spruce_door_bottom");
      BLOCK_RENAMES.put("door_birch_upper", "birch_door_top");
      BLOCK_RENAMES.put("door_birch_lower", "birch_door_bottom");
      BLOCK_RENAMES.put("door_jungle_upper", "jungle_door_top");
      BLOCK_RENAMES.put("door_jungle_lower", "jungle_door_bottom");
      BLOCK_RENAMES.put("door_acacia_upper", "acacia_door_top");
      BLOCK_RENAMES.put("door_acacia_lower", "acacia_door_bottom");
      BLOCK_RENAMES.put("door_dark_oak_upper", "dark_oak_door_top");
      BLOCK_RENAMES.put("door_dark_oak_lower", "dark_oak_door_bottom");
      BLOCK_RENAMES.put("slime", "slime_block");
      BLOCK_RENAMES.put("nether_brick", "nether_bricks");
      BLOCK_RENAMES.put("red_sandstone_normal", "red_sandstone");
      BLOCK_RENAMES.put("sandstone_normal", "sandstone");
      BLOCK_RENAMES.put("hardened_clay", "terracotta");
      String[] old = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
         "silver", "cyan", "purple", "blue", "brown", "green", "red", "black"};
      String[] now = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
         "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
      for (int i = 0; i < old.length; i++) {
         BLOCK_RENAMES.put("wool_colored_" + old[i], now[i] + "_wool");
         BLOCK_RENAMES.put("stained_glass_" + old[i], now[i] + "_stained_glass");
         BLOCK_RENAMES.put("stained_glass_pane_top_" + old[i], now[i] + "_stained_glass_pane_top");
         BLOCK_RENAMES.put("hardened_clay_stained_" + old[i], now[i] + "_terracotta");
         BLOCK_RENAMES.put("concrete_" + old[i], now[i] + "_concrete");
      }

      ITEM_RENAMES.put("cooked_fished", "cooked_cod");
      ITEM_RENAMES.put("fish", "cod");
      ITEM_RENAMES.put("reeds", "sugar_cane");
      ITEM_RENAMES.put("speckled_melon", "glistering_melon_slice");
      ITEM_RENAMES.put("netherbrick", "nether_brick");
      ITEM_RENAMES.put("melon", "melon_slice");
      ITEM_RENAMES.put("wood_sword", "wooden_sword");
      ITEM_RENAMES.put("wood_pickaxe", "wooden_pickaxe");
      ITEM_RENAMES.put("wood_axe", "wooden_axe");
      ITEM_RENAMES.put("wood_shovel", "wooden_shovel");
      ITEM_RENAMES.put("wood_hoe", "wooden_hoe");
      ITEM_RENAMES.put("gold_sword", "golden_sword");
      ITEM_RENAMES.put("gold_pickaxe", "golden_pickaxe");
      ITEM_RENAMES.put("gold_axe", "golden_axe");
      ITEM_RENAMES.put("gold_shovel", "golden_shovel");
      ITEM_RENAMES.put("gold_hoe", "golden_hoe");
      BLOCK_RENAMES.put("anvil_base", "anvil");
      BLOCK_RENAMES.put("cobblestone_mossy", "mossy_cobblestone");
      BLOCK_RENAMES.put("stone_slab", "smooth_stone_slab");
      BLOCK_RENAMES.put("stone_slab_top", "smooth_stone_slab_top");
      BLOCK_RENAMES.put("stone_slab_side", "smooth_stone_slab_side");
      BLOCK_RENAMES.put("quartz_block_top", "quartz_block_top");
      BLOCK_RENAMES.put("quartz_block_side", "quartz_block_side");
      BLOCK_RENAMES.put("quartz_block_bottom", "quartz_block_bottom");
      BLOCK_RENAMES.put("quartz_block_chiseled", "chiseled_quartz_block");
      BLOCK_RENAMES.put("quartz_block_lines_top", "quartz_pillar_top");
      BLOCK_RENAMES.put("quartz_block_lines", "quartz_pillar_side");
      BLOCK_RENAMES.put("sandstone_bottom", "sandstone_bottom");
      BLOCK_RENAMES.put("sandstone_top", "sandstone_top");
      BLOCK_RENAMES.put("sandstone_side", "sandstone_side");
      BLOCK_RENAMES.put("red_sandstone_bottom", "red_sandstone_bottom");
      BLOCK_RENAMES.put("red_sandstone_top", "red_sandstone_top");
      BLOCK_RENAMES.put("red_sandstone_normal", "red_sandstone");
      BLOCK_RENAMES.put("hay_block_side", "hay_block_side");
      BLOCK_RENAMES.put("hay_block_top", "hay_block_top");
      BLOCK_RENAMES.put("hay_block_end", "hay_block_end");
      BLOCK_RENAMES.put("melon_top", "melon_top");
      BLOCK_RENAMES.put("melon_side", "melon_side");
      BLOCK_RENAMES.put("melon_end", "melon_end");
      BLOCK_RENAMES.put("pumpkin_top", "pumpkin_top");
      BLOCK_RENAMES.put("pumpkin_side", "pumpkin_side");
      BLOCK_RENAMES.put("pumpkin_face_off", "carved_pumpkin");
      BLOCK_RENAMES.put("pumpkin_face_on", "jack_o_lantern");
      BLOCK_RENAMES.put("bed_feet_end", "bed_feet_end");
      BLOCK_RENAMES.put("bed_head_end", "bed_head_end");
      BLOCK_RENAMES.put("bed_feet_top", "bed_feet_top");
      BLOCK_RENAMES.put("bed_head_top", "bed_head_top");
      BLOCK_RENAMES.put("bed_feet_side", "bed_feet_side");
      BLOCK_RENAMES.put("bed_head_side", "bed_head_side");
      BLOCK_RENAMES.put("furnace_front_off", "furnace_front");
      BLOCK_RENAMES.put("furnace_front_on", "furnace_front_on");
      BLOCK_RENAMES.put("furnace_side", "furnace_side");
      BLOCK_RENAMES.put("furnace_top", "furnace_top");
      BLOCK_RENAMES.put("crafting_table_top", "crafting_table_top");
      BLOCK_RENAMES.put("crafting_table_side", "crafting_table_side");
      BLOCK_RENAMES.put("crafting_table_front", "crafting_table_front");
      BLOCK_RENAMES.put("chest_front", "chest_front");
      BLOCK_RENAMES.put("chest_side", "chest_side");
      BLOCK_RENAMES.put("chest_top", "chest_top");
      BLOCK_RENAMES.put("chest_bottom", "chest_bottom");
      BLOCK_RENAMES.put("tnt_side", "tnt_side");
      BLOCK_RENAMES.put("tnt_top", "tnt_top");
      BLOCK_RENAMES.put("tnt_bottom", "tnt_bottom");
      BLOCK_RENAMES.put("bookshelf", "bookshelf");
      BLOCK_RENAMES.put("glass", "glass");
      BLOCK_RENAMES.put("glowstone", "glowstone");
      BLOCK_RENAMES.put("torch", "torch");
      BLOCK_RENAMES.put("redstone_torch_on", "redstone_torch");
      BLOCK_RENAMES.put("redstone_torch_off", "redstone_torch_off");
      BLOCK_RENAMES.put("rail_normal", "rail");
      BLOCK_RENAMES.put("rail_golden", "powered_rail");
      BLOCK_RENAMES.put("rail_detector", "detector_rail");
      BLOCK_RENAMES.put("rail_activator", "activator_rail");
      BLOCK_RENAMES.put("prismarine_rough", "prismarine");
      BLOCK_RENAMES.put("prismarine_dark", "dark_prismarine");
      BLOCK_RENAMES.put("prismarine_bricks", "prismarine_bricks");
      BLOCK_RENAMES.put("sea_lantern", "sea_lantern");
      BLOCK_RENAMES.put("end_stone", "end_stone");
      BLOCK_RENAMES.put("end_stone_bricks", "end_stone_bricks");
      BLOCK_RENAMES.put("purpur_block", "purpur_block");
      BLOCK_RENAMES.put("purpur_pillar", "purpur_pillar");
      BLOCK_RENAMES.put("dark_oak_planks", "dark_oak_planks");
      BLOCK_RENAMES.put("nether_brick", "nether_bricks");
      BLOCK_RENAMES.put("nether_brick_fence", "nether_brick_fence");
      BLOCK_RENAMES.put("cobblestone_wall", "cobblestone_wall");
      BLOCK_RENAMES.put("mossy_cobblestone_wall", "mossy_cobblestone_wall");
      BLOCK_RENAMES.put("double_stone_slab", "smooth_stone_slab");
      BLOCK_RENAMES.put("double_stone_slab2", "red_sandstone_slab");
      BLOCK_RENAMES.put("stone_slab2_top", "red_sandstone_slab_top");
      BLOCK_RENAMES.put("stone_slab2_side", "red_sandstone_slab_side");
      BLOCK_RENAMES.put("door_iron_upper", "iron_door_top");
      BLOCK_RENAMES.put("door_iron_lower", "iron_door_bottom");
      BLOCK_RENAMES.put("trapdoor", "oak_trapdoor");
      BLOCK_RENAMES.put("lever", "lever");
      BLOCK_RENAMES.put("stone_button", "stone_button");
      BLOCK_RENAMES.put("wool_colored_white", "white_wool");
      BLOCK_RENAMES.put("wool_colored_silver", "light_gray_wool");
      BLOCK_RENAMES.put("snow", "snow");
      BLOCK_RENAMES.put("snow_side", "snow");
      BLOCK_RENAMES.put("ice", "ice");
      BLOCK_RENAMES.put("packed_ice", "packed_ice");
      BLOCK_RENAMES.put("lava_still", "lava_still");
      BLOCK_RENAMES.put("water_still", "water_still");
      BLOCK_RENAMES.put("portal", "nether_portal");
      BLOCK_RENAMES.put("reeds", "sugar_cane");
      BLOCK_RENAMES.put("cactus_side", "cactus_side");
      BLOCK_RENAMES.put("cactus_top", "cactus_top");
      BLOCK_RENAMES.put("cactus_bottom", "cactus_bottom");
      ITEM_RENAMES.put("apple_golden", "golden_apple");
      ITEM_RENAMES.put("apple", "apple");
      ITEM_RENAMES.put("beef_cooked", "cooked_beef");
      ITEM_RENAMES.put("beef_raw", "beef");
      ITEM_RENAMES.put("chicken_cooked", "cooked_chicken");
      ITEM_RENAMES.put("chicken_raw", "chicken");
      ITEM_RENAMES.put("porkchop_cooked", "cooked_porkchop");
      ITEM_RENAMES.put("porkchop_raw", "porkchop");
      ITEM_RENAMES.put("mutton_cooked", "cooked_mutton");
      ITEM_RENAMES.put("mutton_raw", "mutton");
      ITEM_RENAMES.put("rabbit_cooked", "cooked_rabbit");
      ITEM_RENAMES.put("rabbit_raw", "rabbit");
      ITEM_RENAMES.put("fish_cooked", "cooked_cod");
      ITEM_RENAMES.put("fish_raw", "cod");
      ITEM_RENAMES.put("salmon_cooked", "cooked_salmon");
      ITEM_RENAMES.put("salmon_raw", "salmon");
      ITEM_RENAMES.put("clownfish_raw", "tropical_fish");
      ITEM_RENAMES.put("pufferfish_raw", "pufferfish");
      ITEM_RENAMES.put("book_normal", "book");
      ITEM_RENAMES.put("book_enchanted", "enchanted_book");
      ITEM_RENAMES.put("book_writable", "writable_book");
      ITEM_RENAMES.put("book_written", "written_book");
      ITEM_RENAMES.put("bucket_empty", "bucket");
      ITEM_RENAMES.put("bucket_lava", "lava_bucket");
      ITEM_RENAMES.put("bucket_water", "water_bucket");
      ITEM_RENAMES.put("bucket_milk", "milk_bucket");
      ITEM_RENAMES.put("bow_standby", "bow");
      ITEM_RENAMES.put("bow_pulling_0", "bow_pulling_0");
      ITEM_RENAMES.put("bow_pulling_1", "bow_pulling_1");
      ITEM_RENAMES.put("bow_pulling_2", "bow_pulling_2");
      ITEM_RENAMES.put("carrot", "carrot");
      ITEM_RENAMES.put("carrot_golden", "golden_carrot");
      ITEM_RENAMES.put("potato", "potato");
      ITEM_RENAMES.put("potato_baked", "baked_potato");
      ITEM_RENAMES.put("potato_poisonous", "poisonous_potato");
      ITEM_RENAMES.put("melon", "melon_slice");
      ITEM_RENAMES.put("melon_speckled", "glistering_melon_slice");
      ITEM_RENAMES.put("cookie", "cookie");
      ITEM_RENAMES.put("bread", "bread");
      ITEM_RENAMES.put("coal", "coal");
      ITEM_RENAMES.put("charcoal", "charcoal");
      ITEM_RENAMES.put("diamond", "diamond");
      ITEM_RENAMES.put("emerald", "emerald");
      ITEM_RENAMES.put("iron_ingot", "iron_ingot");
      ITEM_RENAMES.put("gold_ingot", "gold_ingot");
      ITEM_RENAMES.put("brick", "brick");
      ITEM_RENAMES.put("netherbrick", "nether_brick");
      ITEM_RENAMES.put("clay_ball", "clay_ball");
      ITEM_RENAMES.put("flint", "flint");
      ITEM_RENAMES.put("stick", "stick");
      ITEM_RENAMES.put("string", "string");
      ITEM_RENAMES.put("feather", "feather");
      ITEM_RENAMES.put("gunpowder", "gunpowder");
      ITEM_RENAMES.put("bone", "bone");
      ITEM_RENAMES.put("slimeball", "slime_ball");
      ITEM_RENAMES.put("ender_pearl", "ender_pearl");
      ITEM_RENAMES.put("blaze_rod", "blaze_rod");
      ITEM_RENAMES.put("blaze_powder", "blaze_powder");
      ITEM_RENAMES.put("glowstone_dust", "glowstone_dust");
      ITEM_RENAMES.put("redstone", "redstone");
      ITEM_RENAMES.put("sugar", "sugar");
      ITEM_RENAMES.put("paper", "paper");
      ITEM_RENAMES.put("leather", "leather");
      ITEM_RENAMES.put("rabbit_hide", "rabbit_hide");
      ITEM_RENAMES.put("skull_charcoal", "skeleton_skull");
      ITEM_RENAMES.put("skull_wither", "wither_skeleton_skull");
      ITEM_RENAMES.put("skull_zombie", "zombie_head");
      ITEM_RENAMES.put("skull_creeper", "creeper_head");
      ITEM_RENAMES.put("record_13", "music_disc_13");
      ITEM_RENAMES.put("record_cat", "music_disc_cat");
      ITEM_RENAMES.put("record_blocks", "music_disc_blocks");
      ITEM_RENAMES.put("record_chirp", "music_disc_chirp");
      ITEM_RENAMES.put("record_far", "music_disc_far");
      ITEM_RENAMES.put("record_mall", "music_disc_mall");
      ITEM_RENAMES.put("record_mellohi", "music_disc_mellohi");
      ITEM_RENAMES.put("record_stal", "music_disc_stal");
      ITEM_RENAMES.put("record_strad", "music_disc_strad");
      ITEM_RENAMES.put("record_ward", "music_disc_ward");
      ITEM_RENAMES.put("record_11", "music_disc_11");
      ITEM_RENAMES.put("record_wait", "music_disc_wait");
      ITEM_RENAMES.put("bed", "red_bed");
      ITEM_RENAMES.put("door_wood", "oak_door");
      ITEM_RENAMES.put("boat", "oak_boat");
      ITEM_RENAMES.put("sign", "oak_sign");
      ITEM_RENAMES.put("chainmail_helmet", "chainmail_helmet");
      ITEM_RENAMES.put("chainmail_chestplate", "chainmail_chestplate");
      ITEM_RENAMES.put("chainmail_leggings", "chainmail_leggings");
      ITEM_RENAMES.put("chainmail_boots", "chainmail_boots");
      ITEM_RENAMES.put("iron_helmet", "iron_helmet");
      ITEM_RENAMES.put("iron_chestplate", "iron_chestplate");
      ITEM_RENAMES.put("iron_leggings", "iron_leggings");
      ITEM_RENAMES.put("iron_boots", "iron_boots");
      ITEM_RENAMES.put("diamond_helmet", "diamond_helmet");
      ITEM_RENAMES.put("diamond_chestplate", "diamond_chestplate");
      ITEM_RENAMES.put("diamond_leggings", "diamond_leggings");
      ITEM_RENAMES.put("diamond_boots", "diamond_boots");
      ITEM_RENAMES.put("gold_helmet", "golden_helmet");
      ITEM_RENAMES.put("gold_chestplate", "golden_chestplate");
      ITEM_RENAMES.put("gold_leggings", "golden_leggings");
      ITEM_RENAMES.put("gold_boots", "golden_boots");
      ITEM_RENAMES.put("leather_helmet", "leather_helmet");
      ITEM_RENAMES.put("leather_chestplate", "leather_chestplate");
      ITEM_RENAMES.put("leather_leggings", "leather_leggings");
      ITEM_RENAMES.put("leather_boots", "leather_boots");
      ITEM_RENAMES.put("map_empty", "map");
      ITEM_RENAMES.put("map_filled", "filled_map");
      ITEM_RENAMES.put("compass", "compass");
      ITEM_RENAMES.put("clock", "clock");
      ITEM_RENAMES.put("spyglass", "spyglass");
      ITEM_RENAMES.put("flint_and_steel", "flint_and_steel");
      ITEM_RENAMES.put("shears", "shears");
      ITEM_RENAMES.put("fishing_rod", "fishing_rod");
      ITEM_RENAMES.put("saddle", "saddle");
      ITEM_RENAMES.put("minecart", "minecart");
      ITEM_RENAMES.put("chest_minecart", "chest_minecart");
      ITEM_RENAMES.put("furnace_minecart", "furnace_minecart");
      ITEM_RENAMES.put("tnt_minecart", "tnt_minecart");
   }

   static {
      for (Map.Entry<String, String> e : BLOCK_RENAMES.entrySet())
         BLOCK_REVERSE.putIfAbsent(e.getValue(), e.getKey());
      for (Map.Entry<String, String> e : ITEM_RENAMES.entrySet())
         ITEM_REVERSE.putIfAbsent(e.getValue(), e.getKey());
   }

   /** Modern id -> 1.8 id (serve an old pack's file to a modern request). */
   public static Identifier toLegacy(Identifier id) {
      if (!"minecraft".equals(id.getNamespace())) {
         return null;
      }
      String path = id.getPath();
      if (path.startsWith("textures/block/") && path.endsWith(".png")) {
         String bare = path.substring("textures/block/".length(), path.length() - 4);
         String legacy = BLOCK_REVERSE.get(bare);
         return Identifier.fromNamespaceAndPath("minecraft", "textures/blocks/" + (legacy != null ? legacy : bare) + ".png");
      }
      if (path.startsWith("textures/item/") && path.endsWith(".png")) {
         String bare = path.substring("textures/item/".length(), path.length() - 4);
         String legacy = ITEM_REVERSE.get(bare);
         return Identifier.fromNamespaceAndPath("minecraft", "textures/items/" + (legacy != null ? legacy : bare) + ".png");
      }
      return null;
   }

   /** 1.8 id -> modern id (resolve old model texture references). */
   public static Identifier toModern(Identifier id) {
      if (!"minecraft".equals(id.getNamespace())) {
         return null;
      }
      String path = id.getPath();
      if (path.startsWith("textures/blocks/") && path.endsWith(".png")) {
         String bare = path.substring("textures/blocks/".length(), path.length() - 4);
         String renamed = BLOCK_RENAMES.get(bare);
         return Identifier.fromNamespaceAndPath("minecraft", "textures/block/" + (renamed != null ? renamed : bare) + ".png");
      }
      if (path.startsWith("textures/items/") && path.endsWith(".png")) {
         String bare = path.substring("textures/items/".length(), path.length() - 4);
         String renamed = ITEM_RENAMES.get(bare);
         return Identifier.fromNamespaceAndPath("minecraft", "textures/item/" + (renamed != null ? renamed : bare) + ".png");
      }
      return null;
   }

   /** Whether a pack root is a pre-1.13 pack (pack_format <= 3). */
   public static boolean isLegacyPackFormat(int packFormat) {
      return packFormat > 0 && packFormat <= 3;
   }



   /** Modern armour equipment path -> 1.8 model/armor path, or null. */
   public static Identifier toLegacyArmor(Identifier id) {
      if (!"minecraft".equals(id.getNamespace()))
         return null;
      String path = id.getPath();
      if (!path.startsWith("textures/entity/equipment/humanoid") || !path.endsWith(".png"))
         return null;
      String layer = path.startsWith("textures/entity/equipment/humanoid_leggings/") ? "2" : "1";
      String mat = path.substring(path.lastIndexOf('/') + 1, path.length() - 4);
      if (mat.endsWith("_overlay"))
         mat = "leather";
      String name = mat + "_layer_" + layer;
      if (mat.equals("leather") && path.endsWith("_overlay.png"))
         name = "leather_overlay_layer_" + layer;
      return Identifier.fromNamespaceAndPath("minecraft", "textures/models/armor/" + name + ".png");
   }

   /** 1.8 model/armor path -> modern equipment path, or null. */
   public static Identifier toModernArmor(Identifier id) {
      if (!"minecraft".equals(id.getNamespace()))
         return null;
      String path = id.getPath();
      if (!path.startsWith("textures/models/armor/") || !path.endsWith(".png"))
         return null;
      String name = path.substring("textures/models/armor/".length(), path.length() - 4);
      boolean overlay = name.startsWith("leather_overlay_layer_");
      if (!name.contains("_layer_"))
         return null;
      String layer = name.substring(name.lastIndexOf('_') + 1);
      String mat = name.substring(0, name.indexOf("_layer_"));
      String folder = layer.equals("2") ? "humanoid_leggings" : "humanoid";
      String modern = mat + (overlay ? "_overlay" : "");
      return Identifier.fromNamespaceAndPath("minecraft", "textures/entity/equipment/" + folder + "/" + modern + ".png");
   }

   /** Translates a legacy model texture reference (e.g. {@code blocks/oak_planks}). */
   public static String toModernModelTexture(String reference) {
      if (reference == null)
         return null;
      if (reference.startsWith("blocks/")) {
         String bare = reference.substring("blocks/".length());
         return "block/" + BLOCK_RENAMES.getOrDefault(bare, bare);
      }
      if (reference.startsWith("items/")) {
         String bare = reference.substring("items/".length());
         return "item/" + ITEM_RENAMES.getOrDefault(bare, bare);
      }
      if (reference.equals("builtin/cube"))
         return "minecraft:block/cube_all";
      return null;
   }
}
