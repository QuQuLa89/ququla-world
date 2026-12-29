package com.ququla89.ququlaworld.workaholic.config

import org.bukkit.Material
import java.util.EnumMap

object WorkaholicCatalog {
    private val EXCLUDED_EXACT_NAMES =
        setOf(
            "AIR",
            "CAVE_AIR",
            "VOID_AIR",
            "BEDROCK",
            "BARRIER",
            "LIGHT",
            "STRUCTURE_BLOCK",
            "STRUCTURE_VOID",
            "JIGSAW",
            "COMMAND_BLOCK",
            "CHAIN_COMMAND_BLOCK",
            "REPEATING_COMMAND_BLOCK",
            "COMMAND_BLOCK_MINECART",
            "DEBUG_STICK",
            "KNOWLEDGE_BOOK",
            "SPAWNER",
            "TRIAL_SPAWNER",
            "VAULT",
            "REINFORCED_DEEPSLATE",
            "BUDDING_AMETHYST",
            "END_PORTAL_FRAME",
            "FARMLAND",
            "DIRT_PATH",
            "PETRIFIED_OAK_SLAB",
            "PLAYER_HEAD",
            "FROGSPAWN",
            "TEST_BLOCK",
            "TEST_INSTANCE_BLOCK",
            // メタデータ依存・他プラグイン予定競合系
            "POTION",
            "SPLASH_POTION",
            "LINGERING_POTION",
            "TIPPED_ARROW",
            "ENCHANTED_BOOK",
            "WRITTEN_BOOK",
            "WRITABLE_BOOK",
            "FIREWORK_ROCKET",
            "FIREWORK_STAR",
            "FILLED_MAP",
            "SUSPICIOUS_STEW",
            "OMINOUS_BOTTLE",
            "GOAT_HORN",
            "CHORUS_PLANT",
            "SUSPICIOUS_SAND",
            "SUSPICIOUS_GRAVEL",
        )

    private val NON_ITEM_FALLBACK_NAMES =
        setOf(
            "WATER",
            "LAVA",
            "FIRE",
            "SOUL_FIRE",
            "NETHER_PORTAL",
            "END_PORTAL",
            "END_GATEWAY",
            "PISTON_HEAD",
            "MOVING_PISTON",
            "POWDER_SNOW",
            "BUBBLE_COLUMN",
            "TALL_SEAGRASS",
            "KELP_PLANT",
            "TWISTING_VINES_PLANT",
            "WEEPING_VINES_PLANT",
            "CAVE_VINES_PLANT",
            "CAVE_VINES",
            "BAMBOO_SAPLING",
            "BEETROOTS",
            "CARROTS",
            "POTATOES",
            "MELON_STEM",
            "PUMPKIN_STEM",
            "ATTACHED_MELON_STEM",
            "ATTACHED_PUMPKIN_STEM",
            "COCOA",
            "SWEET_BERRY_BUSH",
            "TORCHFLOWER_CROP",
            "PITCHER_CROP",
            "FROSTED_ICE",
            "REDSTONE_WIRE",
            "TRIPWIRE",
            "VOID_AIR",
            "CAVE_AIR",
        )

    private val MYTHIC_NAMES =
        setOf(
            "NETHER_STAR",
            "BEACON",
            "DRAGON_EGG",
            "ELYTRA",
            "TRIDENT",
            "HEAVY_CORE",
            "MACE",
            "ENCHANTED_GOLDEN_APPLE",
            "TOTEM_OF_UNDYING",
            "HEART_OF_THE_SEA",
            "CONDUIT",
            "DRAGON_HEAD",
            "WITHER_SKELETON_SKULL",
            "CREEPER_HEAD",
            "ZOMBIE_HEAD",
            "SKELETON_SKULL",
            "PIGLIN_HEAD",
            "SNIFFER_EGG",
            "SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE",
        )

    private val EPIC_EXACT_NAMES =
        setOf(
            "ANCIENT_DEBRIS",
            "SHULKER_SHELL",
            "ECHO_SHARD",
            "RECOVERY_COMPASS",
            "DISC_FRAGMENT_5",
            "NETHERITE_UPGRADE_SMITHING_TEMPLATE",
            "TRIAL_KEY",
            "OMINOUS_TRIAL_KEY",
            "BREEZE_ROD",
            "WIND_CHARGE",
            "GHAST_TEAR",
            "BLAZE_ROD",
            "BLAZE_POWDER",
            "WITHER_ROSE",
            "SPONGE",
            "WET_SPONGE",
            "NAUTILUS_SHELL",
            "TURTLE_SCUTE",
            "ARMADILLO_SCUTE",
            "GOLDEN_APPLE",
            "LODESTONE",
            "END_CRYSTAL",
            "CRYING_OBSIDIAN",
            "RESPAWN_ANCHOR",
            "CHORUS_FLOWER",
            "DRAGON_BREATH",
            "SADDLE",
            "NAME_TAG",
            "WOLF_ARMOR",
        )

    private val RARE_EXACT_NAMES =
        setOf(
            "OBSIDIAN",
            "SEA_LANTERN",
            "SPYGLASS",
            "TINTED_GLASS",
            "ENDER_PEARL",
            "ENDER_EYE",
            "PHANTOM_MEMBRANE",
            "EXPERIENCE_BOTTLE",
            "ANVIL",
            "CHIPPED_ANVIL",
            "DAMAGED_ANVIL",
            "ENCHANTING_TABLE",
            "BREWING_STAND",
            "CAULDRON",
            "PISTON",
            "STICKY_PISTON",
            "OBSERVER",
            "HOPPER",
            "DROPPER",
            "DISPENSER",
            "COMPARATOR",
            "REPEATER",
            "DAYLIGHT_DETECTOR",
            "TARGET",
            "JUKEBOX",
            "BOOKSHELF",
            "CHISELED_BOOKSHELF",
            "CHORUS_FRUIT",
            "POPPED_CHORUS_FRUIT",
            "END_ROD",
            "GILDED_BLACKSTONE",
            "SHROOMLIGHT",
            "MAGMA_BLOCK",
            "OCHRE_FROGLIGHT",
            "PEARLESCENT_FROGLIGHT",
            "VERDANT_FROGLIGHT",
            "SPECTRAL_ARROW",
            "CLOCK",
            "COMPASS",
        )

    private val COMMON_EXACT_NAMES =
        setOf(
            "DIRT",
            "COARSE_DIRT",
            "ROOTED_DIRT",
            "MUD",
            "GRASS_BLOCK",
            "COBBLESTONE",
            "COBBLED_DEEPSLATE",
            "STONE",
            "DEEPSLATE",
            "GRANITE",
            "DIORITE",
            "ANDESITE",
            "TUFF",
            "CALCITE",
            "DRIPSTONE_BLOCK",
            "SAND",
            "RED_SAND",
            "GRAVEL",
            "SANDSTONE",
            "RED_SANDSTONE",
            "NETHERRACK",
            "END_STONE",
            "CLAY_BALL",
            "CLAY",
            "SNOWBALL",
            "SNOW_BLOCK",
            "ICE",
            "WHEAT",
            "WHEAT_SEEDS",
            "CARROT",
            "POTATO",
            "BEETROOT",
            "BEETROOT_SEEDS",
            "MELON_SLICE",
            "PUMPKIN",
            "SUGAR_CANE",
            "KELP",
            "BAMBOO",
            "CACTUS",
            "STICK",
            "FLINT",
            "GLASS",
            "GLASS_PANE",
            "TORCH",
            "ROTTEN_FLESH",
            "BONE",
            "STRING",
            "ARROW",
            "FEATHER",
            "EGG",
            "PAPER",
        )

    private val COMMON_SUFFIXES =
        listOf(
            "_LOG",
            "_WOOD",
            "_PLANKS",
            "_LEAVES",
            "_SAPLING",
            "_SLAB",
            "_STAIRS",
            "_FENCE",
            "_FENCE_GATE",
            "_WALL",
            "_BUTTON",
            "_PRESSURE_PLATE",
            "_DOOR",
            "_TRAPDOOR",
            "_SIGN",
        )

    fun defaultFallbackIsDeliverable(material: Material): Boolean {
        val name = material.name
        if (name.startsWith("LEGACY_")) return false
        if (name in NON_ITEM_FALLBACK_NAMES) return false
        if (name.endsWith("_WALL_SIGN") || name.endsWith("_WALL_HANGING_SIGN")) return false
        if (name.endsWith("_WALL_TORCH") || name.endsWith("_WALL_FAN") || name.endsWith("_WALL_BANNER")) return false
        if (name.endsWith("_WALL_HEAD") || name.endsWith("_WALL_SKULL")) return false
        if (name.startsWith("POTTED_")) return false
        if (name.endsWith("_CAULDRON")) return false
        if (name.endsWith("_CAKE")) return false
        return true
    }

    fun isDefaultExcludedName(name: String): Boolean {
        if (name.startsWith("LEGACY_")) return true
        if (name in EXCLUDED_EXACT_NAMES) return true
        if (name.endsWith("_SPAWN_EGG")) return true
        if (name.startsWith("INFESTED_")) return true
        if (name.endsWith("SHULKER_BOX")) return true
        if (name.endsWith("BUNDLE")) return true
        if (name != "MAP" && name.endsWith("_MAP")) return true
        return false
    }

    fun classifyDefaultTier(materialName: String): WorkaholicTier {
        if (materialName in MYTHIC_NAMES) return WorkaholicTier.MYTHIC

        if (isEpicMaterialName(materialName)) return WorkaholicTier.EPIC

        if (isRareMaterialName(materialName)) return WorkaholicTier.RARE

        if (materialName in COMMON_EXACT_NAMES || isCommonPattern(materialName)) {
            return WorkaholicTier.COMMON
        }

        return WorkaholicTier.UNCOMMON
    }

    private fun isEpicMaterialName(name: String): Boolean = name in EPIC_EXACT_NAMES ||
        name.contains("DIAMOND") ||
        name.contains("EMERALD") ||
        name.contains("NETHERITE") ||
        name.startsWith("MUSIC_DISC_") ||
        name.endsWith("_ARMOR_TRIM_SMITHING_TEMPLATE") ||
        name.endsWith("_POTTERY_SHERD") ||
        name.endsWith("_HORSE_ARMOR")

    private fun isRareMaterialName(name: String): Boolean = name in RARE_EXACT_NAMES ||
        name.startsWith("IRON_") ||
        name.startsWith("GOLD_") ||
        name.startsWith("GOLDEN_") ||
        name.startsWith("RAW_IRON") ||
        name.startsWith("RAW_GOLD") ||
        name.startsWith("REDSTONE") ||
        name.startsWith("LAPIS") ||
        name.startsWith("QUARTZ") ||
        name.startsWith("GLOWSTONE") ||
        name.startsWith("PRISMARINE") ||
        name.startsWith("AMETHYST") ||
        name.startsWith("SLIME_") ||
        name.startsWith("MAGMA_") ||
        name.startsWith("HONEY") ||
        name.startsWith("BEE") ||
        name.startsWith("SCULK") ||
        name.startsWith("PURPUR_") ||
        name.startsWith("NETHER_BRICK") ||
        name.startsWith("CRIMSON_") ||
        name.startsWith("WARPED_") ||
        name.startsWith("BLACKSTONE") ||
        name.startsWith("BASALT") ||
        name.startsWith("SOUL_") ||
        name.startsWith("NETHER_WART")

    private fun isCommonPattern(name: String): Boolean = name.startsWith("STRIPPED_") ||
        COMMON_SUFFIXES.any { suffix -> name.endsWith(suffix) }

    fun buildCatalog(
        tierSettings: Map<WorkaholicTier, TierSettings>,
        extraExcluded: Set<Material>,
        overrides: Map<Material, MaterialOverride>,
        isDeliverableMaterial: (Material) -> Boolean,
    ): Map<Material, WorkaholicCatalogEntry> {
        val result = EnumMap<Material, WorkaholicCatalogEntry>(Material::class.java)
        for (material in Material.entries) {
            if (isDefaultExcludedName(material.name)) continue
            if (material in extraExcluded) continue
            if (!isDeliverableMaterial(material)) continue

            val override = overrides[material]
            val tier = override?.tier ?: classifyDefaultTier(material.name)
            val base =
                tierSettings[tier] ?: TierSettings(
                    displayName = tier.defaultDisplayName,
                    targetCount = tier.defaultTargetCount,
                    unitGold = tier.defaultUnitGold,
                    bonusGold = tier.defaultBonusGold,
                )
            result[material] =
                WorkaholicCatalogEntry(
                    material = material,
                    tier = tier,
                    targetCount = override?.targetCount ?: base.targetCount,
                    unitGold = override?.unitGold ?: base.unitGold,
                    bonusGold = override?.bonusGold ?: base.bonusGold,
                )
        }
        return result
    }
}
