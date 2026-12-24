package com.ququla89.ququlaworld.meat.config

import com.ququla89.ququlaworld.core.service.WorldCoreService
import org.bukkit.Material
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.FileConfiguration
import java.util.Locale
import java.util.logging.Logger

data class MeatBuffDefinition(
    val effectKey: String,
    val baseDurationSeconds: Int,
    val baseAmplifier: Int = 0,
    val maxAmplifier: Int = 1,
)

data class MeatDefinition(
    val id: String,
    val displayName: String,
    val rawMaterial: Material,
    val smokedMaterial: Material,
    val basePoints: Long,
    val buff: MeatBuffDefinition? = null,
)

data class WoodDefinition(val material: Material, val displayName: String, val aroma: Double, val umami: Double)

data class WorldMeatConfig(
    val durationSeconds: Long,
    val overSmokedHungerSeconds: Int = DEFAULT_OVER_SMOKED_HUNGER_SECONDS,
    val meatsById: Map<String, MeatDefinition>,
    val meatsByRawMaterial: Map<Material, MeatDefinition>,
    val woodsByMaterial: Map<Material, WoodDefinition>,
) {
    companion object {
        const val DEFAULT_DURATION_SECONDS = 120L
        const val DEFAULT_OVER_SMOKED_HUNGER_SECONDS = 10

        val ALLOWED_EFFECT_KEYS: Set<String> =
            setOf(
                "strength",
                "fire_resistance",
                "water_breathing",
                "dolphins_grace",
                "night_vision",
                "regeneration",
                "resistance",
                "speed",
                "jump_boost",
                "haste",
                "absorption",
                "luck",
                "saturation",
                "hunger",
                "slowness",
                "nausea",
            )

        fun from(
            config: FileConfiguration,
            logger: Logger? = null,
            isValidItemMaterial: (Material) -> Boolean = { !WorldCoreService.isAirMaterial(it) },
        ): WorldMeatConfig {
            val rawDuration = config.getLong("smoking.duration-seconds", DEFAULT_DURATION_SECONDS)
            val durationSeconds =
                if (rawDuration > 0L) {
                    rawDuration
                } else {
                    logger?.warning(
                        "Invalid smoking.duration-seconds '$rawDuration'; falling back to $DEFAULT_DURATION_SECONDS.",
                    )
                    DEFAULT_DURATION_SECONDS
                }

            val rawOverSmokedHunger =
                if (config.contains("consumption.over-smoked-hunger-seconds")) {
                    config.getInt("consumption.over-smoked-hunger-seconds")
                } else {
                    DEFAULT_OVER_SMOKED_HUNGER_SECONDS
                }
            val overSmokedHungerSeconds =
                if (rawOverSmokedHunger >= 0) {
                    rawOverSmokedHunger.coerceAtMost(300)
                } else {
                    logger?.warning(
                        "Invalid consumption.over-smoked-hunger-seconds '$rawOverSmokedHunger'; " +
                            "falling back to $DEFAULT_OVER_SMOKED_HUNGER_SECONDS.",
                    )
                    DEFAULT_OVER_SMOKED_HUNGER_SECONDS
                }

            val parsedMeats = LinkedHashMap<String, MeatDefinition>()
            val parsedMeatsByRaw = LinkedHashMap<Material, MeatDefinition>()
            val meatsSection = config.getConfigurationSection("meats")
            if (meatsSection != null) {
                for (id in meatsSection.getKeys(false)) {
                    val section = meatsSection.getConfigurationSection(id) ?: continue
                    val rawMatName = section.getString("raw-material")?.trim()?.uppercase()
                    val smokedMatName = section.getString("smoked-material")?.trim()?.uppercase()
                    val rawMaterial = rawMatName?.let { parseMaterial(it) }
                    val smokedMaterial = smokedMatName?.let { parseMaterial(it) }
                    if (rawMaterial == null || !isValidItemMaterial(rawMaterial)) {
                        logger?.warning("Invalid raw-material '$rawMatName' for meat '$id'; skipping.")
                        continue
                    }
                    if (smokedMaterial == null || !isValidItemMaterial(smokedMaterial)) {
                        logger?.warning("Invalid smoked-material '$smokedMatName' for meat '$id'; skipping.")
                        continue
                    }
                    if (parsedMeatsByRaw.containsKey(rawMaterial)) {
                        logger?.warning("Duplicate raw-material '${rawMaterial.name}' for meat '$id'; skipping.")
                        continue
                    }
                    val displayName =
                        section.getString("name")?.trim()?.takeIf { it.isNotEmpty() }
                            ?: id
                    val rawBasePoints = section.getLong("base-points", 0L)
                    if (rawBasePoints <= 0L) {
                        logger?.warning("Invalid base-points '$rawBasePoints' for meat '$id'; skipping.")
                        continue
                    }
                    val buff = parseBuff(section.getConfigurationSection("buff"), id, logger)
                    val definition =
                        MeatDefinition(
                            id = id,
                            displayName = displayName,
                            rawMaterial = rawMaterial,
                            smokedMaterial = smokedMaterial,
                            basePoints = rawBasePoints,
                            buff = buff,
                        )
                    parsedMeats[id] = definition
                    parsedMeatsByRaw[rawMaterial] = definition
                }
            }

            val finalMeatsById = if (parsedMeats.isNotEmpty()) parsedMeats else defaultMeats()
            val finalMeatsByRaw =
                if (parsedMeatsByRaw.isNotEmpty()) {
                    parsedMeatsByRaw
                } else {
                    finalMeatsById.values.associateByTo(LinkedHashMap()) { it.rawMaterial }
                }

            val parsedWoods = LinkedHashMap<Material, WoodDefinition>()
            val woodsSection = config.getConfigurationSection("woods")
            if (woodsSection != null) {
                for (key in woodsSection.getKeys(false)) {
                    val material = parseMaterial(key.trim().uppercase())
                    if (material == null || !isValidItemMaterial(material)) {
                        logger?.warning("Invalid wood material '$key' in woods section; skipping.")
                        continue
                    }
                    val section = woodsSection.getConfigurationSection(key) ?: continue
                    val displayName =
                        section.getString("name")?.trim()?.takeIf { it.isNotEmpty() }
                            ?: material.name
                    val aroma = section.getDouble("aroma", Double.NaN)
                    val umami = section.getDouble("umami", Double.NaN)
                    if (!aroma.isFinite() || aroma < 0.0 || aroma > 100.0) {
                        logger?.warning("Invalid aroma '$aroma' for wood '$key'; skipping.")
                        continue
                    }
                    if (!umami.isFinite() || umami < 0.0 || umami > 100.0) {
                        logger?.warning("Invalid umami '$umami' for wood '$key'; skipping.")
                        continue
                    }
                    parsedWoods[material] =
                        WoodDefinition(
                            material = material,
                            displayName = displayName,
                            aroma = aroma,
                            umami = umami,
                        )
                }
            }

            val finalWoods = if (parsedWoods.isNotEmpty()) parsedWoods else defaultWoods()
            return WorldMeatConfig(
                durationSeconds = durationSeconds,
                overSmokedHungerSeconds = overSmokedHungerSeconds,
                meatsById = finalMeatsById,
                meatsByRawMaterial = finalMeatsByRaw,
                woodsByMaterial = finalWoods,
            )
        }

        private fun parseBuff(section: ConfigurationSection?, meatId: String, logger: Logger?): MeatBuffDefinition? {
            if (section == null) return null
            val rawEffect = section.getString("effect")?.trim()?.lowercase(Locale.ROOT)
            if (rawEffect.isNullOrEmpty() || rawEffect !in ALLOWED_EFFECT_KEYS) {
                logger?.warning("Invalid buff.effect '$rawEffect' for meat '$meatId'; skipping buff.")
                return null
            }
            val durationSeconds = section.getInt("duration-seconds", 0)
            if (durationSeconds <= 0) {
                logger?.warning(
                    "Invalid buff.duration-seconds '$durationSeconds' for meat '$meatId'; skipping buff.",
                )
                return null
            }
            val baseAmplifier = section.getInt("amplifier", 0).coerceIn(0, 4)
            val maxAmplifier = section.getInt("max-amplifier", baseAmplifier.coerceAtLeast(1)).coerceIn(0, 4)
            return MeatBuffDefinition(
                effectKey = rawEffect,
                baseDurationSeconds = durationSeconds.coerceAtMost(3_600),
                baseAmplifier = baseAmplifier,
                maxAmplifier = maxOf(baseAmplifier, maxAmplifier),
            )
        }

        fun defaultMeats(): Map<String, MeatDefinition> = listOf(
            MeatDefinition(
                "beef",
                "燻製牛肉",
                Material.BEEF,
                Material.COOKED_BEEF,
                16L,
                MeatBuffDefinition("strength", 60, 0, 1),
            ),
            MeatDefinition(
                "pork",
                "燻製豚肉",
                Material.PORKCHOP,
                Material.COOKED_PORKCHOP,
                16L,
                MeatBuffDefinition("resistance", 60, 0, 1),
            ),
            MeatDefinition(
                "chicken",
                "燻製鶏肉",
                Material.CHICKEN,
                Material.COOKED_CHICKEN,
                12L,
                MeatBuffDefinition("speed", 60, 0, 1),
            ),
            MeatDefinition(
                "mutton",
                "燻製羊肉",
                Material.MUTTON,
                Material.COOKED_MUTTON,
                14L,
                MeatBuffDefinition("regeneration", 30, 0, 1),
            ),
            MeatDefinition(
                "rabbit",
                "燻製ウサギ肉",
                Material.RABBIT,
                Material.COOKED_RABBIT,
                22L,
                MeatBuffDefinition("jump_boost", 60, 0, 1),
            ),
            MeatDefinition(
                "cod",
                "燻製タラ",
                Material.COD,
                Material.COOKED_COD,
                12L,
                MeatBuffDefinition("haste", 60, 0, 1),
            ),
            MeatDefinition(
                "salmon",
                "燻製サケ",
                Material.SALMON,
                Material.COOKED_SALMON,
                14L,
                MeatBuffDefinition("water_breathing", 90, 0, 0),
            ),
        ).associateByTo(LinkedHashMap()) { it.id }

        fun defaultWoods(): Map<Material, WoodDefinition> = listOf(
            WoodDefinition(Material.OAK_LOG, "オーク", 65.0, 65.0),
            WoodDefinition(Material.SPRUCE_LOG, "トウヒ", 60.0, 75.0),
            WoodDefinition(Material.BIRCH_LOG, "シラカバ", 72.0, 55.0),
            WoodDefinition(Material.JUNGLE_LOG, "ジャングル", 74.0, 62.0),
            WoodDefinition(Material.ACACIA_LOG, "アカシア", 68.0, 70.0),
            WoodDefinition(Material.DARK_OAK_LOG, "ダークオーク", 58.0, 82.0),
            WoodDefinition(Material.MANGROVE_LOG, "マングローブ", 64.0, 78.0),
            WoodDefinition(Material.CHERRY_LOG, "サクラ", 85.0, 65.0),
            WoodDefinition(Material.PALE_OAK_LOG, "ペールオーク", 78.0, 74.0),
            WoodDefinition(Material.POPLAR_LOG, "ポプラ", 76.0, 68.0),
            WoodDefinition(Material.CRIMSON_STEM, "真紅の幹", 76.0, 84.0),
            WoodDefinition(Material.WARPED_STEM, "歪んだ幹", 84.0, 76.0),
            WoodDefinition(Material.BAMBOO_BLOCK, "竹ブロック", 66.0, 58.0),
        ).associateByTo(LinkedHashMap()) { it.material }

        private fun parseMaterial(name: String): Material? = try {
            Material.valueOf(name)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
