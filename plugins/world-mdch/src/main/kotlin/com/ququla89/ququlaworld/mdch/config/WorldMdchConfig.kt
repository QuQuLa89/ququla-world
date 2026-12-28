package com.ququla89.ququlaworld.mdch.config

import org.bukkit.Material
import org.bukkit.configuration.file.FileConfiguration
import java.util.logging.Logger

enum class MdchMode(val key: String, val displayName: String) {
    MINE("mine", "MineAll (鉱石)"),
    DIG("dig", "DigAll (粘土・砂利等)"),
    CUT("cut", "CutAll (原木・葉)"),
    MELON("melon", "カボチャ・スイカ"),
    CROP("crop", "作物一括操作 (収穫/種植え/骨粉)"),
    ;

    companion object {
        fun fromKey(raw: String): MdchMode? = entries.firstOrNull { it.key.equals(raw, ignoreCase = true) }
    }
}

data class WorldMdchConfig(
    val preserveToolDurability: Boolean,
    val mineMaxBlocks: Int,
    val mineBlocks: Set<Material>,
    val digMaxBlocks: Int,
    val digBlocks: Set<Material>,
    val cutMaxLogs: Int,
    val breakLeaves: Boolean,
    val breakNetherWarts: Boolean,
    val leafSearchRadius: Int,
    val maxLeaves: Int,
    val cutLogs: Set<Material>,
    val melonMaxBlocks: Int,
    val melonBlocks: Set<Material>,
    val cropHarvestRadius: Int,
    val cropHarvestVerticalRadius: Int,
    val cropBlocks: Set<Material>,
) {
    companion object {
        const val DEFAULT_PRESERVE_TOOL = true
        const val DEFAULT_MINE_MAX_BLOCKS = 64
        const val DEFAULT_DIG_MAX_BLOCKS = 64
        const val DEFAULT_CUT_MAX_LOGS = 128
        const val DEFAULT_BREAK_LEAVES = true
        const val DEFAULT_BREAK_NETHER_WARTS = true
        const val DEFAULT_LEAF_SEARCH_RADIUS = 4
        const val DEFAULT_MAX_LEAVES = 256
        const val DEFAULT_MELON_MAX_BLOCKS = 64
        const val DEFAULT_CROP_HARVEST_RADIUS = 5
        const val DEFAULT_CROP_HARVEST_VERTICAL_RADIUS = 1

        val PICKAXES: Set<Material> =
            setOf(
                Material.WOODEN_PICKAXE,
                Material.STONE_PICKAXE,
                Material.COPPER_PICKAXE,
                Material.IRON_PICKAXE,
                Material.GOLDEN_PICKAXE,
                Material.DIAMOND_PICKAXE,
                Material.NETHERITE_PICKAXE,
            )

        val SHOVELS: Set<Material> =
            setOf(
                Material.WOODEN_SHOVEL,
                Material.STONE_SHOVEL,
                Material.COPPER_SHOVEL,
                Material.IRON_SHOVEL,
                Material.GOLDEN_SHOVEL,
                Material.DIAMOND_SHOVEL,
                Material.NETHERITE_SHOVEL,
            )

        val AXES: Set<Material> =
            setOf(
                Material.WOODEN_AXE,
                Material.STONE_AXE,
                Material.COPPER_AXE,
                Material.IRON_AXE,
                Material.GOLDEN_AXE,
                Material.DIAMOND_AXE,
                Material.NETHERITE_AXE,
            )

        fun defaultMineBlocks(): Set<Material> = linkedSetOf(
            Material.COAL_ORE,
            Material.DEEPSLATE_COAL_ORE,
            Material.COPPER_ORE,
            Material.DEEPSLATE_COPPER_ORE,
            Material.IRON_ORE,
            Material.DEEPSLATE_IRON_ORE,
            Material.GOLD_ORE,
            Material.DEEPSLATE_GOLD_ORE,
            Material.NETHER_GOLD_ORE,
            Material.REDSTONE_ORE,
            Material.DEEPSLATE_REDSTONE_ORE,
            Material.LAPIS_ORE,
            Material.DEEPSLATE_LAPIS_ORE,
            Material.DIAMOND_ORE,
            Material.DEEPSLATE_DIAMOND_ORE,
            Material.EMERALD_ORE,
            Material.DEEPSLATE_EMERALD_ORE,
            Material.NETHER_QUARTZ_ORE,
            Material.ANCIENT_DEBRIS,
        )

        fun defaultDigBlocks(): Set<Material> = linkedSetOf(
            Material.CLAY,
            Material.GRAVEL,
            Material.SAND,
            Material.RED_SAND,
            Material.SOUL_SAND,
            Material.SOUL_SOIL,
            Material.SNOW_BLOCK,
            Material.MUD,
            Material.MYCELIUM,
        )

        fun defaultCutLogs(): Set<Material> = linkedSetOf(
            Material.OAK_LOG,
            Material.SPRUCE_LOG,
            Material.BIRCH_LOG,
            Material.JUNGLE_LOG,
            Material.ACACIA_LOG,
            Material.DARK_OAK_LOG,
            Material.MANGROVE_LOG,
            Material.CHERRY_LOG,
            Material.PALE_OAK_LOG,
            Material.POPLAR_LOG,
            Material.CRIMSON_STEM,
            Material.WARPED_STEM,
        )

        fun defaultMelonBlocks(): Set<Material> = linkedSetOf(
            Material.PUMPKIN,
            Material.MELON,
        )

        fun defaultCropBlocks(): Set<Material> = linkedSetOf(
            Material.WHEAT,
            Material.CARROTS,
            Material.POTATOES,
            Material.BEETROOTS,
            Material.NETHER_WART,
        )

        fun defaults(): WorldMdchConfig = WorldMdchConfig(
            preserveToolDurability = DEFAULT_PRESERVE_TOOL,
            mineMaxBlocks = DEFAULT_MINE_MAX_BLOCKS,
            mineBlocks = defaultMineBlocks(),
            digMaxBlocks = DEFAULT_DIG_MAX_BLOCKS,
            digBlocks = defaultDigBlocks(),
            cutMaxLogs = DEFAULT_CUT_MAX_LOGS,
            breakLeaves = DEFAULT_BREAK_LEAVES,
            breakNetherWarts = DEFAULT_BREAK_NETHER_WARTS,
            leafSearchRadius = DEFAULT_LEAF_SEARCH_RADIUS,
            maxLeaves = DEFAULT_MAX_LEAVES,
            cutLogs = defaultCutLogs(),
            melonMaxBlocks = DEFAULT_MELON_MAX_BLOCKS,
            melonBlocks = defaultMelonBlocks(),
            cropHarvestRadius = DEFAULT_CROP_HARVEST_RADIUS,
            cropHarvestVerticalRadius = DEFAULT_CROP_HARVEST_VERTICAL_RADIUS,
            cropBlocks = defaultCropBlocks(),
        )

        fun oreGroupKey(material: Material): String = material.name.removePrefix("DEEPSLATE_")

        fun leavesForLog(log: Material): Set<Material> = when (log) {
            Material.OAK_LOG ->
                setOf(Material.OAK_LEAVES, Material.AZALEA_LEAVES, Material.FLOWERING_AZALEA_LEAVES)

            Material.SPRUCE_LOG -> setOf(Material.SPRUCE_LEAVES)

            Material.BIRCH_LOG -> setOf(Material.BIRCH_LEAVES)

            Material.JUNGLE_LOG -> setOf(Material.JUNGLE_LEAVES)

            Material.ACACIA_LOG -> setOf(Material.ACACIA_LEAVES)

            Material.DARK_OAK_LOG -> setOf(Material.DARK_OAK_LEAVES)

            Material.MANGROVE_LOG -> setOf(Material.MANGROVE_LEAVES)

            Material.CHERRY_LOG -> setOf(Material.CHERRY_LEAVES)

            Material.PALE_OAK_LOG -> setOf(Material.PALE_OAK_LEAVES)

            Material.POPLAR_LOG ->
                setOf(
                    Material.ORANGE_POPLAR_LEAVES,
                    Material.RED_POPLAR_LEAVES,
                    Material.YELLOW_POPLAR_LEAVES,
                )

            else -> emptySet()
        }

        fun netherWartForStem(stem: Material): Material? = when (stem) {
            Material.CRIMSON_STEM -> Material.NETHER_WART_BLOCK
            Material.WARPED_STEM -> Material.WARPED_WART_BLOCK
            else -> null
        }

        fun seedForCrop(crop: Material): Material? = when (crop) {
            Material.WHEAT -> Material.WHEAT_SEEDS
            Material.CARROTS -> Material.CARROT
            Material.POTATOES -> Material.POTATO
            Material.BEETROOTS -> Material.BEETROOT_SEEDS
            Material.NETHER_WART -> Material.NETHER_WART
            else -> null
        }

        fun cropForSeed(seed: Material): Material? = when (seed) {
            Material.WHEAT_SEEDS -> Material.WHEAT
            Material.CARROT -> Material.CARROTS
            Material.POTATO -> Material.POTATOES
            Material.BEETROOT_SEEDS -> Material.BEETROOTS
            Material.NETHER_WART -> Material.NETHER_WART
            else -> null
        }

        fun soilForCrop(crop: Material): Material? = when (crop) {
            Material.NETHER_WART -> Material.SOUL_SAND
            Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS -> Material.FARMLAND
            else -> null
        }

        fun isBoneMealableCrop(crop: Material): Boolean = crop != Material.NETHER_WART && seedForCrop(crop) != null

        fun from(
            config: FileConfiguration,
            logger: Logger,
            isValidBlockMaterial: (Material) -> Boolean = { it.isBlock && !it.isAir },
        ): WorldMdchConfig {
            val preserveTool = config.getBoolean("durability.preserve-tool", DEFAULT_PRESERVE_TOOL)

            val mineMax =
                parseBoundedInt(
                    config = config,
                    path = "mine.max-blocks",
                    default = DEFAULT_MINE_MAX_BLOCKS,
                    min = 1,
                    max = 512,
                    logger = logger,
                )
            val digMax =
                parseBoundedInt(
                    config = config,
                    path = "dig.max-blocks",
                    default = DEFAULT_DIG_MAX_BLOCKS,
                    min = 1,
                    max = 512,
                    logger = logger,
                )
            val cutMax =
                parseBoundedInt(
                    config = config,
                    path = "cut.max-logs",
                    default = DEFAULT_CUT_MAX_LOGS,
                    min = 1,
                    max = 512,
                    logger = logger,
                )
            val breakLeaves = config.getBoolean("cut.break-leaves", DEFAULT_BREAK_LEAVES)
            val breakNetherWarts = config.getBoolean("cut.break-nether-warts", DEFAULT_BREAK_NETHER_WARTS)
            val leafRadius =
                parseBoundedInt(
                    config = config,
                    path = "cut.leaf-search-radius",
                    default = DEFAULT_LEAF_SEARCH_RADIUS,
                    min = 1,
                    max = 8,
                    logger = logger,
                )
            val maxLeaves =
                parseBoundedInt(
                    config = config,
                    path = "cut.max-leaves",
                    default = DEFAULT_MAX_LEAVES,
                    min = 1,
                    max = 1024,
                    logger = logger,
                )
            val melonMax =
                parseBoundedInt(
                    config = config,
                    path = "melon.max-blocks",
                    default = DEFAULT_MELON_MAX_BLOCKS,
                    min = 1,
                    max = 512,
                    logger = logger,
                )
            val cropRadius =
                parseBoundedInt(
                    config = config,
                    path = "crop.harvest-radius",
                    default = DEFAULT_CROP_HARVEST_RADIUS,
                    min = 0,
                    max = 16,
                    logger = logger,
                )
            val cropVerticalRadius =
                parseBoundedInt(
                    config = config,
                    path = "crop.harvest-vertical-radius",
                    default = DEFAULT_CROP_HARVEST_VERTICAL_RADIUS,
                    min = 0,
                    max = 4,
                    logger = logger,
                )

            return WorldMdchConfig(
                preserveToolDurability = preserveTool,
                mineMaxBlocks = mineMax,
                mineBlocks = parseMaterialSet(config, "mine.blocks", defaultMineBlocks(), logger, isValidBlockMaterial),
                digMaxBlocks = digMax,
                digBlocks = parseMaterialSet(config, "dig.blocks", defaultDigBlocks(), logger, isValidBlockMaterial),
                cutMaxLogs = cutMax,
                breakLeaves = breakLeaves,
                breakNetherWarts = breakNetherWarts,
                leafSearchRadius = leafRadius,
                maxLeaves = maxLeaves,
                cutLogs = parseMaterialSet(config, "cut.logs", defaultCutLogs(), logger, isValidBlockMaterial),
                melonMaxBlocks = melonMax,
                melonBlocks = parseMaterialSet(
                    config,
                    "melon.blocks",
                    defaultMelonBlocks(),
                    logger,
                    isValidBlockMaterial,
                ),
                cropHarvestRadius = cropRadius,
                cropHarvestVerticalRadius = cropVerticalRadius,
                cropBlocks =
                parseMaterialSet(config, "crop.crops", defaultCropBlocks(), logger) { material ->
                    isValidBlockMaterial(material) && seedForCrop(material) != null
                },
            )
        }

        private fun parseBoundedInt(
            config: FileConfiguration,
            path: String,
            default: Int,
            min: Int,
            max: Int,
            logger: Logger,
        ): Int {
            if (!config.contains(path)) return default
            val raw = config.getInt(path, default)
            return if (raw in min..max) {
                raw
            } else {
                logger.warning("Invalid $path=$raw (allowed $min..$max). Using default $default.")
                default
            }
        }

        private fun parseMaterialSet(
            config: FileConfiguration,
            path: String,
            default: Set<Material>,
            logger: Logger,
            validator: (Material) -> Boolean,
        ): Set<Material> {
            if (!config.contains(path)) return default
            val rawList = config.getStringList(path)
            val parsed = LinkedHashSet<Material>()
            for (name in rawList) {
                val material = Material.matchMaterial(name.trim())
                if (material == null || !validator(material)) {
                    logger.warning("Skipping invalid material '$name' in $path.")
                    continue
                }
                parsed.add(material)
            }
            return if (parsed.isEmpty()) {
                logger.warning("$path has no valid materials. Falling back to defaults.")
                default
            } else {
                parsed
            }
        }
    }
}
