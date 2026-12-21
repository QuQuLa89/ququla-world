package com.ququla89.ququlaworld.carrier.config

import com.ququla89.ququlaworld.carrier.item.MobHeadItem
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
    fun isCapturable(entityType: EntityType, isMob: Boolean, isEnemy: Boolean, isBoss: Boolean): Boolean {
        if (!isMob || entityType == EntityType.PLAYER) return false
        if (entityType in denyTypes) return false
        if (entityType in allowTypes) return true
        return !isEnemy && !isBoss
    }

    fun resolvePoints(entityType: EntityType): Long = mobCatalog[entityType]?.points ?: defaultPoints

    fun resolveDisplayName(entityType: EntityType): String =
        mobCatalog[entityType]?.displayName ?: formatFallbackName(entityType)

    fun resolveIcon(entityType: EntityType): Material = mobCatalog[entityType]?.icon ?: Material.PLAYER_HEAD

    fun resolveTexture(entityType: EntityType): String? = mobCatalog[entityType]?.textureBase64

    companion object {
        const val DEFAULT_POINTS = 15L

        val DEFAULT_TEXTURE_URLS: Map<EntityType, String> =
            mapOf(
                EntityType.VILLAGER to
                    "http://textures.minecraft.net/texture/b4bd832813ac38e68648938d7a32f6ba29801aaf317404367f214b78b4d4754c",
                EntityType.COW to
                    "http://textures.minecraft.net/texture/d0e4e6fbf5f3dcf94422a1f319448f152369d179dbfbcdf00e5bfe8495fa977",
                EntityType.PIG to
                    "http://textures.minecraft.net/texture/a562a37b871f964bfc3e1311ea672aaa03984a5dc472154a34dc25af157e382b",
                EntityType.SHEEP to
                    "http://textures.minecraft.net/texture/7ca38ccf417e99ca9d47eeb15a8a30edb1507aa52b678c220c717c474aa6fe3e",
                EntityType.CHICKEN to
                    "http://textures.minecraft.net/texture/916b8e98389c541bb36453850bcbd1f7bc5a57da62dcc505060409737ec5b72a",
                EntityType.RABBIT to
                    "http://textures.minecraft.net/texture/5a6600680f4f5b132154e3413e29c93cf96ff2f2224ab87bee50959e0b0ee929",
                EntityType.HORSE to
                    "http://textures.minecraft.net/texture/a996399fff9cbcfb7ba677dd0c2d104229d1cc2307a6f075a882da4694ef80ae",
                EntityType.DONKEY to
                    "http://textures.minecraft.net/texture/f57ceea4e2a7bc996f0708f1af949f78dcd9cf3ea6b6f123347ddfc3a2259bb5",
                EntityType.MULE to
                    "http://textures.minecraft.net/texture/a0486a742e7dda0bae61ce2f55fa13527f1c3b334c57c034bb4cf132fb5f5f",
                EntityType.LLAMA to
                    "http://textures.minecraft.net/texture/bae25ddc2d2539c565dff2aa5006033f14cc06379fe28b0731c7bdc65ba0e016",
                EntityType.WOLF to
                    "http://textures.minecraft.net/texture/9fc1232ba3c9e95fc8295e9978d165cf528cea4a2b1846fa32403caaea53820c",
                EntityType.CAT to
                    "http://textures.minecraft.net/texture/ec257b3faaa657466b2f508f4e9d1699979aece0649c07c6dc1937278d2708d6",
                EntityType.FOX to
                    "http://textures.minecraft.net/texture/ebda576ebf8557b7a5d1d312284a058daa3a6d01573db74281018d5b1fb85032",
                EntityType.BEE to
                    "http://textures.minecraft.net/texture/722cc5ed03e6bdce81675fa44f740bb9aff0c1a662f185c31b05371c94fb7029",
                EntityType.GOAT to
                    "http://textures.minecraft.net/texture/c0ed6ac59243b457f01eb80f8c711017bec6ccc6fde300cd9213b52ab7c7f0c6",
                EntityType.FROG to
                    "http://textures.minecraft.net/texture/d0edcb898356fd400c205c6134e098610bafbbc50417729a155ce77d7bca98d4",
                EntityType.TURTLE to
                    "http://textures.minecraft.net/texture/e55c917d968dd77ad2bf71c31d1f0700a4e30110a0fdf12886b8c7d03a43ede0",
                EntityType.PARROT to
                    "http://textures.minecraft.net/texture/71709f95c5b2cd3b814103e6234b6ad113fc90a8004348156e5aafaf88ddc36d",
                EntityType.CAMEL to
                    "http://textures.minecraft.net/texture/74b8a333dfa92e7e5a95ad4ae2d84b1bafa33dc28c054925277f60e79dafc8c4",
                EntityType.ARMADILLO to
                    "http://textures.minecraft.net/texture/c1eb6df4736ae24dd12a3d00f91e6e3aa7ade6bbefb0978afef2f0f92461018f",
                EntityType.STRIDER to
                    "http://textures.minecraft.net/texture/406b3ae64ff87afc9ac9e3967031fadbbcd661426060ae1ffc2a52a5417c95b9",
                EntityType.DOLPHIN to
                    "http://textures.minecraft.net/texture/fa598af8c48573ad794fd7e25818a355a9793c2a4c791cb3a29a15206a8cbdc3",
                EntityType.AXOLOTL to
                    "http://textures.minecraft.net/texture/f80680986a2d5826f326fb1cdc9cef92b2f37d01ed08f04141a8e65385ee97b6",
                EntityType.PANDA to
                    "http://textures.minecraft.net/texture/d188c980aacfa94cf33088512b1b9517ba826b154d4cafc262aff6977be8a",
                EntityType.POLAR_BEAR to
                    "http://textures.minecraft.net/texture/d9224ce0309ef67c7cdc9550ebb174f7a80a64c050586119a1e3633f20d39d5e",
                EntityType.MOOSHROOM to
                    "http://textures.minecraft.net/texture/123cfc5582454fcf9906f841fda2cc6ae896cf455821c4ada1998de70877cc86",
                EntityType.IRON_GOLEM to
                    "http://textures.minecraft.net/texture/1c6cd7202c34e78f3073090349f7d973b288af5e5b7334dd249010b3f27078f9",
                EntityType.SNOW_GOLEM to
                    "http://textures.minecraft.net/texture/6cd265c4b9a1326253e66b3f9cf1e0b8de8d077eb5cbda87654c6dbac875c8db",
                EntityType.ALLAY to
                    "http://textures.minecraft.net/texture/beea845cc0b58ff763decffe11cd1c845c5d09c3b04fe80b0663da5c7c699eb3",
                EntityType.SNIFFER to
                    "http://textures.minecraft.net/texture/3d6c9f43510cb90d24493e07b7cf8ca9f54132d09a257f20b7048022e3b1b707",
            )

        fun defaultTextureBase64(entityType: EntityType): String? =
            DEFAULT_TEXTURE_URLS[entityType]?.let { MobHeadItem.normalizeTextureValue(it) }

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
            val allowTypes =
                parseEntityTypeSet(config.getStringList("capture.allow-types"), "capture.allow-types", logger)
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
                    logger?.warning(
                        "Invalid delivery.default-points '$rawDefaultPoints'; falling back to $DEFAULT_POINTS.",
                    )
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
                                logger?.warning(
                                    "Invalid icon material '$rawIcon' for mob '$key'; falling back to PLAYER_HEAD.",
                                )
                            }
                            Material.PLAYER_HEAD
                        }
                    val rawTexture = entrySection.getString("texture")?.trim()
                    val textureBase64 =
                        when {
                            rawTexture.isNullOrEmpty() -> defaultTextureBase64(entityType)
                            rawTexture.equals("none", ignoreCase = true) -> null
                            else -> MobHeadItem.normalizeTextureValue(rawTexture)
                        }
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

        fun formatFallbackName(entityType: EntityType): String = entityType.name
            .lowercase()
            .split('_')
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercaseChar() } }

        fun defaultMobCatalog(): Map<EntityType, MobCatalogEntry> {
            val entries =
                listOf(
                    MobCatalogEntry(
                        EntityType.VILLAGER,
                        "村人",
                        150L,
                        Material.EMERALD,
                        defaultTextureBase64(EntityType.VILLAGER),
                    ),
                    MobCatalogEntry(EntityType.COW, "ウシ", 20L, Material.BEEF, defaultTextureBase64(EntityType.COW)),
                    MobCatalogEntry(EntityType.PIG, "ブタ", 18L, Material.PORKCHOP, defaultTextureBase64(EntityType.PIG)),
                    MobCatalogEntry(
                        EntityType.SHEEP,
                        "ヒツジ",
                        18L,
                        Material.WHITE_WOOL,
                        defaultTextureBase64(EntityType.SHEEP),
                    ),
                    MobCatalogEntry(
                        EntityType.CHICKEN,
                        "ニワトリ",
                        15L,
                        Material.FEATHER,
                        defaultTextureBase64(EntityType.CHICKEN),
                    ),
                    MobCatalogEntry(EntityType.WOLF, "オオカミ", 35L, Material.BONE, defaultTextureBase64(EntityType.WOLF)),
                    MobCatalogEntry(EntityType.CAT, "ネコ", 35L, Material.STRING, defaultTextureBase64(EntityType.CAT)),
                    MobCatalogEntry(
                        EntityType.IRON_GOLEM,
                        "アイアンゴーレム",
                        75L,
                        Material.IRON_BLOCK,
                        defaultTextureBase64(EntityType.IRON_GOLEM),
                    ),
                )
            return entries.associateByTo(LinkedHashMap()) { it.entityType }
        }

        private fun parseEntityTypeSet(rawList: List<String>, path: String, logger: Logger?): Set<EntityType> {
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
