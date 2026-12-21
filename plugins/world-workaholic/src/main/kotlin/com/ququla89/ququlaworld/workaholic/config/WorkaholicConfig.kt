package com.ququla89.ququlaworld.workaholic.config

import org.bukkit.Material
import org.bukkit.configuration.file.FileConfiguration
import java.util.EnumMap
import java.util.Locale
import java.util.logging.Logger

enum class WorkaholicTier(
    val configKey: String,
    val level: Int,
    val defaultDisplayName: String,
    val defaultTargetCount: Long,
    val defaultUnitGold: Long,
    val defaultBonusGold: Long,
) {
    COMMON("common", 1, "量産(T1)", 1_000L, 1L, 500L),
    UNCOMMON("uncommon", 2, "一般(T2)", 256L, 1L, 800L),
    RARE("rare", 3, "中級(T3)", 64L, 2L, 1_200L),
    EPIC("epic", 4, "希少(T4)", 16L, 5L, 2_500L),
    MYTHIC("mythic", 5, "珍品(T5)", 1L, 20L, 5_000L),
    ;

    companion object {
        fun fromConfigKey(raw: String?): WorkaholicTier? {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { it.configKey == normalized || it.name.lowercase(Locale.ROOT) == normalized }
        }
    }
}

data class TierSettings(val displayName: String, val targetCount: Long, val unitGold: Long, val bonusGold: Long)

data class MaterialOverride(
    val tier: WorkaholicTier? = null,
    val targetCount: Long? = null,
    val unitGold: Long? = null,
    val bonusGold: Long? = null,
)

data class WorkaholicCatalogEntry(
    val material: Material,
    val tier: WorkaholicTier,
    val targetCount: Long,
    val unitGold: Long,
    val bonusGold: Long,
)

data class WorkaholicConfig(
    val tierSettings: Map<WorkaholicTier, TierSettings>,
    val excludedMaterials: Set<Material>,
    val overrides: Map<Material, MaterialOverride>,
    val catalog: Map<Material, WorkaholicCatalogEntry>,
    val sortedCatalog: List<WorkaholicCatalogEntry>,
) {
    fun getTierSettings(tier: WorkaholicTier): TierSettings = tierSettings[tier] ?: TierSettings(
        displayName = tier.defaultDisplayName,
        targetCount = tier.defaultTargetCount,
        unitGold = tier.defaultUnitGold,
        bonusGold = tier.defaultBonusGold,
    )

    companion object {
        fun from(
            config: FileConfiguration,
            logger: Logger? = null,
            isDeliverableMaterial: (Material) -> Boolean = WorkaholicCatalog::defaultFallbackIsDeliverable,
        ): WorkaholicConfig {
            val tiers = EnumMap<WorkaholicTier, TierSettings>(WorkaholicTier::class.java)
            for (tier in WorkaholicTier.entries) {
                val basePath = "tiers.${tier.configKey}"
                val displayName =
                    config.getString("$basePath.display-name")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: tier.defaultDisplayName
                val rawTarget =
                    if (config.contains("$basePath.target-count")) {
                        config.getLong("$basePath.target-count")
                    } else {
                        tier.defaultTargetCount
                    }
                val targetCount =
                    if (rawTarget > 0L) {
                        rawTarget
                    } else {
                        logger?.warning("Invalid $basePath.target-count ($rawTarget). Using default.")
                        tier.defaultTargetCount
                    }
                val rawUnit =
                    if (config.contains("$basePath.unit-gold")) {
                        config.getLong("$basePath.unit-gold")
                    } else {
                        tier.defaultUnitGold
                    }
                val unitGold =
                    if (rawUnit > 0L) {
                        rawUnit
                    } else {
                        logger?.warning("Invalid $basePath.unit-gold ($rawUnit). Using default.")
                        tier.defaultUnitGold
                    }
                val rawBonus =
                    if (config.contains("$basePath.bonus-gold")) {
                        config.getLong("$basePath.bonus-gold")
                    } else {
                        tier.defaultBonusGold
                    }
                val bonusGold =
                    if (rawBonus >= 0L) {
                        rawBonus
                    } else {
                        logger?.warning("Invalid $basePath.bonus-gold ($rawBonus). Using default.")
                        tier.defaultBonusGold
                    }
                tiers[tier] = TierSettings(displayName, targetCount, unitGold, bonusGold)
            }

            val excluded = linkedSetOf<Material>()
            for (rawName in config.getStringList("excluded-materials")) {
                val material = parseMaterial(rawName)
                if (material == null) {
                    logger?.warning("Skipping unknown excluded material: $rawName")
                } else {
                    excluded.add(material)
                }
            }

            val overrides = linkedMapOf<Material, MaterialOverride>()
            val overridesSection = config.getConfigurationSection("overrides")
            if (overridesSection != null) {
                for (key in overridesSection.getKeys(false)) {
                    val material = parseMaterial(key)
                    if (material == null) {
                        logger?.warning("Skipping unknown override material: $key")
                        continue
                    }
                    val section = overridesSection.getConfigurationSection(key) ?: continue
                    val rawTier = section.getString("tier")
                    val tier =
                        if (rawTier != null) {
                            WorkaholicTier.fromConfigKey(rawTier).also { parsed ->
                                if (parsed == null) {
                                    logger?.warning("Invalid override tier '$rawTier' for $key. Ignoring tier.")
                                }
                            }
                        } else {
                            null
                        }
                    val targetCount =
                        if (section.contains("target-count")) {
                            section.getLong("target-count").takeIf { it > 0L }.also { parsed ->
                                if (parsed == null) {
                                    logger?.warning("Invalid override target-count for $key. Ignoring.")
                                }
                            }
                        } else {
                            null
                        }
                    val unitGold =
                        if (section.contains("unit-gold")) {
                            section.getLong("unit-gold").takeIf { it > 0L }.also { parsed ->
                                if (parsed == null) {
                                    logger?.warning("Invalid override unit-gold for $key. Ignoring.")
                                }
                            }
                        } else {
                            null
                        }
                    val bonusGold =
                        if (section.contains("bonus-gold")) {
                            section.getLong("bonus-gold").takeIf { it >= 0L }.also { parsed ->
                                if (parsed == null) {
                                    logger?.warning("Invalid override bonus-gold for $key. Ignoring.")
                                }
                            }
                        } else {
                            null
                        }
                    overrides[material] = MaterialOverride(tier, targetCount, unitGold, bonusGold)
                }
            }

            val catalogMap =
                WorkaholicCatalog.buildCatalog(
                    tierSettings = tiers,
                    extraExcluded = excluded,
                    overrides = overrides,
                    isDeliverableMaterial = isDeliverableMaterial,
                )
            val sorted =
                catalogMap.values.sortedWith(
                    compareBy<WorkaholicCatalogEntry> { it.tier.level }.thenBy { it.material.name },
                )

            return WorkaholicConfig(
                tierSettings = tiers,
                excludedMaterials = excluded,
                overrides = overrides,
                catalog = catalogMap,
                sortedCatalog = sorted,
            )
        }

        private fun parseMaterial(raw: String): Material? {
            val normalized = raw.trim().uppercase(Locale.ROOT)
            if (normalized.isEmpty()) return null
            return try {
                Material.valueOf(normalized)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}
