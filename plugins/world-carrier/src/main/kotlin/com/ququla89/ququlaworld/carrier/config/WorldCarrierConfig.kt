package com.ququla89.ququlaworld.carrier.config

import com.ququla89.ququlaworld.core.service.WorldCoreService
import org.bukkit.Material
import org.bukkit.configuration.file.FileConfiguration
import org.bukkit.entity.EntityType
import java.util.logging.Logger

data class MobCatalogEntry(
    val entityType: EntityType,
    val displayName: String,
    val points: Long,
    val icon: Material,
    val textureBase64: String? = null,
)

data class WorldCarrierConfig(
    val allowTypes: Set<EntityType>,
    val denyTypes: Set<EntityType>,
    val defaultPoints: Long,
    val mobCatalog: Map<EntityType, MobCatalogEntry>,
) {
    fun isCapturable(
        entityType: EntityType,
        isMob: Boolean,
        isEnemy: Boolean,
        isBoss: Boolean,
    ): Boolean {
        if (!isMob || entityType == EntityType.PLAYER) return false
        if (entityType in denyTypes) return false
        if (entityType in allowTypes) return true
        return !isEnemy && !isBoss
    }

    fun resolvePoints(entityType: EntityType): Long = mobCatalog[entityType]?.points ?: defaultPoints

    fun resolveDisplayName(entityType: EntityType): String = mobCatalog[entityType]?.displayName ?: formatFallbackName(entityType)

    fun resolveIcon(entityType: EntityType): Material = mobCatalog[entityType]?.icon ?: Material.PLAYER_HEAD

    fun resolveTexture(entityType: EntityType): String? = mobCatalog[entityType]?.textureBase64

    companion object {
        const val DEFAULT_POINTS = 15L

        val DEFAULT_DENY_TYPES: Set<EntityType> =
            setOf(
                EntityType.ENDER_DRAGON,
                EntityType.WITHER,
                EntityType.WARDEN,
                EntityType.ELDER_GUARDIAN,
            )

        fun from(
            config: FileConfiguration,
            logger: Logger? = null,
            isValidItemMaterial: (Material) -> Boolean = { !WorldCoreService.isAirMaterial(it) },
        ): WorldCarrierConfig {
            val allowTypes = parseEntityTypeSet(config.getStringList("capture.allow-types"), "capture.allow-types", logger)
            val denyTypes =
                if (config.contains("capture.deny-types")) {
                    parseEntityTypeSet(config.getStringList("capture.deny-types"), "capture.deny-types", logger)
                } else {
                    DEFAULT_DENY_TYPES
                }

            val rawDefaultPoints = config.getLong("delivery.default-points", DEFAULT_POINTS)
            val defaultPoints =
                if (rawDefaultPoints > 0L) {
                    rawDefaultPoints
                } else {
                    logger?.warning("Invalid delivery.default-points '$rawDefaultPoints'; falling back to $DEFAULT_POINTS.")
                    DEFAULT_POINTS
                }

            val parsedCatalog = LinkedHashMap<EntityType, MobCatalogEntry>()
            val mobsSection = config.getConfigurationSection("mobs")
            if (mobsSection != null) {
                for (key in mobsSection.getKeys(false)) {
                    val entityType = parseEntityType(key)
                    if (entityType == null) {
                        logger?.warning("Unknown EntityType '$key' in mobs section; skipping.")
                        continue
                    }
                    val entrySection = mobsSection.getConfigurationSection(key) ?: continue
                    val displayName =
                        entrySection.getString("name")?.trim()?.takeIf { it.isNotEmpty() }
                            ?: formatFallbackName(entityType)
                    val rawPoints = entrySection.getLong("points", defaultPoints)
                    val points =
                        if (rawPoints > 0L) {
                            rawPoints
                        } else {
                            logger?.warning("Invalid points '$rawPoints' for mob '$key'; using default $defaultPoints.")
                            defaultPoints
                        }
                    val rawIcon = entrySection.getString("icon")?.trim()?.uppercase()
                    val parsedIcon = rawIcon?.let { runCatching { Material.valueOf(it) }.getOrNull() }
                    val icon =
                        if (parsedIcon != null && isValidItemMaterial(parsedIcon)) {
                            parsedIcon
                        } else {
                            if (rawIcon != null) {
                                logger?.warning("Invalid icon material '$rawIcon' for mob '$key'; falling back to PLAYER_HEAD.")
                            }
                            Material.PLAYER_HEAD
                        }
                    val textureBase64 = entrySection.getString("texture")?.trim()?.takeIf { it.isNotEmpty() }
                    parsedCatalog[entityType] =
                        MobCatalogEntry(
                            entityType = entityType,
                            displayName = displayName,
                            points = points,
                            icon = icon,
                            textureBase64 = textureBase64,
                        )
                }
            }

            val finalCatalog = if (parsedCatalog.isNotEmpty()) parsedCatalog else defaultMobCatalog()
            return WorldCarrierConfig(
                allowTypes = allowTypes,
                denyTypes = denyTypes,
                defaultPoints = defaultPoints,
                mobCatalog = finalCatalog,
            )
        }

        fun formatFallbackName(entityType: EntityType): String =
            entityType.name
                .lowercase()
                .split('_')
                .joinToString(" ") { part -> part.replaceFirstChar { it.uppercaseChar() } }

        fun defaultMobCatalog(): Map<EntityType, MobCatalogEntry> {
            val entries =
                listOf(
                    MobCatalogEntry(EntityType.VILLAGER, "村人", 150L, Material.EMERALD),
                    MobCatalogEntry(EntityType.COW, "ウシ", 20L, Material.BEEF),
                    MobCatalogEntry(EntityType.PIG, "ブタ", 18L, Material.PORKCHOP),
                    MobCatalogEntry(EntityType.SHEEP, "ヒツジ", 18L, Material.WHITE_WOOL),
                    MobCatalogEntry(EntityType.CHICKEN, "ニワトリ", 15L, Material.FEATHER),
                    MobCatalogEntry(EntityType.WOLF, "オオカミ", 35L, Material.BONE),
                    MobCatalogEntry(EntityType.CAT, "ネコ", 35L, Material.STRING),
                    MobCatalogEntry(EntityType.IRON_GOLEM, "アイアンゴーレム", 75L, Material.IRON_BLOCK),
                )
            return entries.associateByTo(LinkedHashMap()) { it.entityType }
        }

        private fun parseEntityTypeSet(
            rawList: List<String>,
            path: String,
            logger: Logger?,
        ): Set<EntityType> {
            val result = linkedSetOf<EntityType>()
            for (raw in rawList) {
                val parsed = parseEntityType(raw)
                if (parsed == null) {
                    logger?.warning("Unknown EntityType '$raw' in $path; skipping.")
                    continue
                }
                result.add(parsed)
            }
            return result
        }

        private fun parseEntityType(raw: String): EntityType? {
            val normalized = raw.trim().uppercase()
            if (normalized.isEmpty()) return null
            return try {
                EntityType.valueOf(normalized)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}
