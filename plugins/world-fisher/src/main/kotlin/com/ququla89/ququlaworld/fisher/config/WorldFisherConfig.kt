package com.ququla89.ququlaworld.fisher.config

import org.bukkit.Material
import org.bukkit.configuration.ConfigurationSection
import java.util.logging.Logger

data class FishSpecies(
    val id: String,
    val name: String,
    val material: Material,
    val biomes: Set<String>,
    val baseSizeCm: Double,
    val baseWeightKg: Double,
    val basePoints: Long,
    val weight: Int,
)

data class WorldFisherConfig(
    val catchChance: Double,
    val sizeFactorMin: Double,
    val sizeFactorMax: Double,
    val weightFactorMin: Double,
    val weightFactorMax: Double,
    val extremeRollChance: Double,
    val oddThreshold: Double,
    val oddMultiplier: Double,
    val legendaryThreshold: Double,
    val legendaryMultiplier: Double,
    val fishes: Map<String, FishSpecies>,
) {
    companion object {
        const val DEFAULT_CATCH_CHANCE = 0.35
        const val DEFAULT_SIZE_FACTOR_MIN = 0.25
        const val DEFAULT_SIZE_FACTOR_MAX = 2.80
        const val DEFAULT_WEIGHT_FACTOR_MIN = 0.15
        const val DEFAULT_WEIGHT_FACTOR_MAX = 3.50
        const val DEFAULT_EXTREME_ROLL_CHANCE = 0.20
        const val DEFAULT_ODD_THRESHOLD = 1.1
        const val DEFAULT_ODD_MULTIPLIER = 2.5
        const val DEFAULT_LEGENDARY_THRESHOLD = 1.8
        const val DEFAULT_LEGENDARY_MULTIPLIER = 5.0

        private const val MIN_FACTOR_FLOOR = 0.05

        fun from(
            section: ConfigurationSection,
            logger: Logger,
            isValidItemMaterial: (Material) -> Boolean = {
                it != Material.AIR && it != Material.CAVE_AIR && it != Material.VOID_AIR
            },
        ): WorldFisherConfig {
            val catchChance =
                sanitizeFinite(
                    section.getDouble("fishing.catch-chance", DEFAULT_CATCH_CHANCE),
                    DEFAULT_CATCH_CHANCE,
                ).coerceIn(0.0, 1.0)

            val rawSizeMin =
                sanitizeFinite(
                    section.getDouble("fishing.size-factor-min", DEFAULT_SIZE_FACTOR_MIN),
                    DEFAULT_SIZE_FACTOR_MIN,
                ).coerceAtLeast(MIN_FACTOR_FLOOR)
            val rawSizeMax =
                sanitizeFinite(
                    section.getDouble("fishing.size-factor-max", DEFAULT_SIZE_FACTOR_MAX),
                    DEFAULT_SIZE_FACTOR_MAX,
                ).coerceAtLeast(MIN_FACTOR_FLOOR)
            val sizeMin = minOf(rawSizeMin, rawSizeMax)
            val sizeMax = maxOf(rawSizeMin, rawSizeMax)

            val rawWeightMin =
                sanitizeFinite(
                    section.getDouble("fishing.weight-factor-min", DEFAULT_WEIGHT_FACTOR_MIN),
                    DEFAULT_WEIGHT_FACTOR_MIN,
                ).coerceAtLeast(MIN_FACTOR_FLOOR)
            val rawWeightMax =
                sanitizeFinite(
                    section.getDouble("fishing.weight-factor-max", DEFAULT_WEIGHT_FACTOR_MAX),
                    DEFAULT_WEIGHT_FACTOR_MAX,
                ).coerceAtLeast(MIN_FACTOR_FLOOR)
            val weightMin = minOf(rawWeightMin, rawWeightMax)
            val weightMax = maxOf(rawWeightMin, rawWeightMax)

            val extremeRollChance =
                sanitizeFinite(
                    section.getDouble("fishing.extreme-roll-chance", DEFAULT_EXTREME_ROLL_CHANCE),
                    DEFAULT_EXTREME_ROLL_CHANCE,
                ).coerceIn(0.0, 1.0)

            val oddThreshold =
                sanitizeFinite(
                    section.getDouble("anomaly.odd-threshold", DEFAULT_ODD_THRESHOLD),
                    DEFAULT_ODD_THRESHOLD,
                ).coerceAtLeast(0.05)
            val legendaryThreshold =
                sanitizeFinite(
                    section.getDouble("anomaly.legendary-threshold", DEFAULT_LEGENDARY_THRESHOLD),
                    DEFAULT_LEGENDARY_THRESHOLD,
                ).coerceAtLeast(oddThreshold)

            val oddMultiplier =
                sanitizeFinite(
                    section.getDouble("anomaly.odd-multiplier", DEFAULT_ODD_MULTIPLIER),
                    DEFAULT_ODD_MULTIPLIER,
                ).coerceAtLeast(1.0)
            val legendaryMultiplier =
                sanitizeFinite(
                    section.getDouble("anomaly.legendary-multiplier", DEFAULT_LEGENDARY_MULTIPLIER),
                    DEFAULT_LEGENDARY_MULTIPLIER,
                ).coerceAtLeast(oddMultiplier)

            val fishes = LinkedHashMap<String, FishSpecies>()
            val fishesSection = section.getConfigurationSection("fishes")
            if (fishesSection != null) {
                for (rawId in fishesSection.getKeys(false)) {
                    val fishSection = fishesSection.getConfigurationSection(rawId) ?: continue
                    val id = rawId.trim().lowercase()
                    if (id.isEmpty()) {
                        logger.warning("Skipping fish entry with empty id.")
                        continue
                    }

                    val name = fishSection.getString("name")?.trim().orEmpty()
                    if (name.isEmpty()) {
                        logger.warning("Skipping fish '$id': missing name.")
                        continue
                    }

                    val materialName = fishSection.getString("material")?.trim().orEmpty()
                    val material = Material.matchMaterial(materialName)
                    if (material == null || !isValidItemMaterial(material)) {
                        logger.warning("Skipping fish '$id': invalid item material '$materialName'.")
                        continue
                    }

                    val baseSizeCm = fishSection.getDouble("base-size-cm", 0.0)
                    val baseWeightKg = fishSection.getDouble("base-weight-kg", 0.0)
                    val basePoints = fishSection.getLong("base-points", 0L)
                    val weight = fishSection.getInt("weight", 0)

                    if (!baseSizeCm.isFinite() || baseSizeCm <= 0.0) {
                        logger.warning("Skipping fish '$id': base-size-cm must be positive.")
                        continue
                    }
                    if (!baseWeightKg.isFinite() || baseWeightKg <= 0.0) {
                        logger.warning("Skipping fish '$id': base-weight-kg must be positive.")
                        continue
                    }
                    if (basePoints < 1L) {
                        logger.warning("Skipping fish '$id': base-points must be >= 1.")
                        continue
                    }
                    if (weight < 1) {
                        logger.warning("Skipping fish '$id': weight must be >= 1.")
                        continue
                    }

                    val biomes =
                        fishSection
                            .getStringList("biomes")
                            .map { it.trim().lowercase() }
                            .filter { it.isNotEmpty() }
                            .toCollection(LinkedHashSet())

                    fishes[id] =
                        FishSpecies(
                            id = id,
                            name = name,
                            material = material,
                            biomes = biomes,
                            baseSizeCm = baseSizeCm,
                            baseWeightKg = baseWeightKg,
                            basePoints = basePoints,
                            weight = weight,
                        )
                }
            }

            if (fishes.isEmpty()) {
                logger.warning("No valid fishes configured in config.yml; loading default 8 species.")
                fishes.putAll(defaultSpecies())
            }

            return WorldFisherConfig(
                catchChance = catchChance,
                sizeFactorMin = sizeMin,
                sizeFactorMax = sizeMax,
                weightFactorMin = weightMin,
                weightFactorMax = weightMax,
                extremeRollChance = extremeRollChance,
                oddThreshold = oddThreshold,
                oddMultiplier = oddMultiplier,
                legendaryThreshold = legendaryThreshold,
                legendaryMultiplier = legendaryMultiplier,
                fishes = fishes,
            )
        }

        fun defaultSpecies(): Map<String, FishSpecies> =
            listOf(
                FishSpecies("iwashi", "マイワシ", Material.COD, emptySet(), 20.0, 0.08, 8L, 30),
                FishSpecies(
                    "maguro",
                    "クロマグロ",
                    Material.SALMON,
                    setOf("ocean", "deep_ocean", "lukewarm_ocean", "deep_lukewarm_ocean"),
                    200.0,
                    150.0,
                    45L,
                    15,
                ),
                FishSpecies(
                    "kumanomi",
                    "カクレクマノミ",
                    Material.TROPICAL_FISH,
                    setOf("warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean"),
                    10.0,
                    0.02,
                    25L,
                    20,
                ),
                FishSpecies(
                    "tara",
                    "マダラ",
                    Material.COD,
                    setOf("cold_ocean", "deep_cold_ocean", "frozen_ocean", "deep_frozen_ocean", "frozen_river"),
                    80.0,
                    6.0,
                    30L,
                    25,
                ),
                FishSpecies(
                    "ayu",
                    "アユ",
                    Material.COD,
                    setOf("river", "meadow", "cherry_grove", "forest", "birch_forest"),
                    22.0,
                    0.12,
                    18L,
                    28,
                ),
                FishSpecies(
                    "namazu",
                    "マナマズ",
                    Material.SALMON,
                    setOf("swamp", "mangrove_swamp"),
                    50.0,
                    1.5,
                    28L,
                    26,
                ),
                FishSpecies(
                    "pirarucu",
                    "ピラルクー",
                    Material.SALMON,
                    setOf("jungle", "bamboo_jungle", "sparse_jungle"),
                    220.0,
                    100.0,
                    55L,
                    18,
                ),
                FishSpecies(
                    "torafugu",
                    "トラフグ",
                    Material.PUFFERFISH,
                    setOf("ocean", "deep_ocean", "beach", "stony_shore", "warm_ocean"),
                    45.0,
                    2.0,
                    35L,
                    20,
                ),
            ).associateByTo(LinkedHashMap()) { it.id }

        private fun sanitizeFinite(
            value: Double,
            fallback: Double,
        ): Double = if (value.isFinite()) value else fallback
    }
}
