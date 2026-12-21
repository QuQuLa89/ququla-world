package com.ququla89.ququlaworld.seed.config

import org.bukkit.Material
import org.bukkit.configuration.file.FileConfiguration
import java.util.logging.Logger

data class SeedDefinition(
    val material: Material,
    val id: String,
    val displayName: String,
    val baseGold: Long,
    val selectChance: Double,
    val boneMealChance: Double,
    val hint: String,
)

data class SeedRankWeights(val common: Double, val fine: Double, val prime: Double, val exquisite: Double) {
    val total: Double = (common + fine + prime + exquisite).coerceAtLeast(0.0)
}

data class WorldSeedConfig(
    val maxBatchSeeds: Int,
    val rankWeights: SeedRankWeights,
    val seeds: Map<Material, SeedDefinition>,
) {
    val seedList: List<SeedDefinition> = seeds.values.toList()
    val seedById: Map<String, SeedDefinition> = seeds.values.associateBy { it.id }

    fun getSeed(material: Material): SeedDefinition? = seeds[material]

    companion object {
        private const val DEFAULT_MAX_BATCH = 576

        fun from(
            config: FileConfiguration,
            logger: Logger? = null,
            isValidMaterial: (Material) -> Boolean = { material ->
                !material.name.startsWith("LEGACY_") &&
                    !material.name.endsWith("_AIR") &&
                    material != Material.AIR
            },
        ): WorldSeedConfig {
            val maxBatch = config.getInt("sieving.max-batch-seeds", DEFAULT_MAX_BATCH).coerceIn(1, 2_304)
            val weights =
                SeedRankWeights(
                    common = config.getDouble("rank-weights.common", 55.0).coerceAtLeast(0.0),
                    fine = config.getDouble("rank-weights.fine", 28.0).coerceAtLeast(0.0),
                    prime = config.getDouble("rank-weights.prime", 13.0).coerceAtLeast(0.0),
                    exquisite = config.getDouble("rank-weights.exquisite", 4.0).coerceAtLeast(0.0),
                ).let { if (it.total <= 0.0) SeedRankWeights(55.0, 28.0, 13.0, 4.0) else it }

            val seeds = linkedMapOf<Material, SeedDefinition>()
            val seedsSection = config.getConfigurationSection("seeds")
            if (seedsSection != null) {
                for (key in seedsSection.getKeys(false)) {
                    val material = Material.matchMaterial(key.trim().uppercase())
                    if (material == null || !isValidMaterial(material)) {
                        logger?.warning("WorldSeed: Skipping invalid seed material '$key'.")
                        continue
                    }
                    val section = seedsSection.getConfigurationSection(key) ?: continue
                    val id = section.getString("id")?.takeIf { it.isNotBlank() } ?: material.name.lowercase()
                    val displayName = section.getString("display-name")?.takeIf { it.isNotBlank() } ?: material.name
                    val baseGold = section.getLong("base-gold", 18L).coerceAtLeast(1L)
                    val selectChance = section.getDouble("select-chance", 0.03).coerceIn(0.0, 1.0)
                    val boneMealChance = section.getDouble("bone-meal-chance", 0.15).coerceIn(0.0, 1.0)
                    val hint = section.getString("hint").orEmpty()
                    seeds[material] =
                        SeedDefinition(
                            material = material,
                            id = id,
                            displayName = displayName,
                            baseGold = baseGold,
                            selectChance = selectChance,
                            boneMealChance = boneMealChance,
                            hint = hint,
                        )
                }
            }

            return WorldSeedConfig(
                maxBatchSeeds = maxBatch,
                rankWeights = weights,
                seeds = seeds.ifEmpty { defaultSeeds() },
            )
        }

        fun defaultSeeds(): Map<Material, SeedDefinition> = linkedMapOf(
            Material.WHEAT_SEEDS to
                SeedDefinition(
                    material = Material.WHEAT_SEEDS,
                    id = "wheat_seeds",
                    displayName = "厳選・小麦の種",
                    baseGold = 18L,
                    selectChance = 0.03,
                    boneMealChance = 0.15,
                    hint = "黄金の穂が実りそうな、よく張った小麦の種",
                ),
            Material.BEETROOT_SEEDS to
                SeedDefinition(
                    material = Material.BEETROOT_SEEDS,
                    id = "beetroot_seeds",
                    displayName = "厳選・ビートルートの種",
                    baseGold = 20L,
                    selectChance = 0.035,
                    boneMealChance = 0.15,
                    hint = "濃い茜色を宿した艶やかなビートルートの種",
                ),
            Material.MELON_SEEDS to
                SeedDefinition(
                    material = Material.MELON_SEEDS,
                    id = "melon_seeds",
                    displayName = "厳選・スイカの種",
                    baseGold = 22L,
                    selectChance = 0.04,
                    boneMealChance = 0.15,
                    hint = "みずみずしい甘みの気配を秘めたスイカの種",
                ),
            Material.PUMPKIN_SEEDS to
                SeedDefinition(
                    material = Material.PUMPKIN_SEEDS,
                    id = "pumpkin_seeds",
                    displayName = "厳選・カボチャの種",
                    baseGold = 22L,
                    selectChance = 0.04,
                    boneMealChance = 0.15,
                    hint = "大玉の予感がするずっしりとしたカボチャの種",
                ),
            Material.TORCHFLOWER_SEEDS to
                SeedDefinition(
                    material = Material.TORCHFLOWER_SEEDS,
                    id = "torchflower_seeds",
                    displayName = "厳選・トーチフラワーの種",
                    baseGold = 45L,
                    selectChance = 0.12,
                    boneMealChance = 0.20,
                    hint = "古代の灯火を思わせる温かな光を帯びた種",
                ),
            Material.PITCHER_POD to
                SeedDefinition(
                    material = Material.PITCHER_POD,
                    id = "pitcher_pod",
                    displayName = "厳選・ウツボカズラのさや",
                    baseGold = 45L,
                    selectChance = 0.12,
                    boneMealChance = 0.20,
                    hint = "静かな神秘を湛えた古代植物のさや",
                ),
        )
    }
}
