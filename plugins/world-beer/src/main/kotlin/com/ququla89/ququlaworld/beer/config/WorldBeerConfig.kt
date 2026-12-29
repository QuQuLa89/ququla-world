package com.ququla89.ququlaworld.beer.config

import org.bukkit.Material
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.FileConfiguration
import java.util.Locale
import java.util.logging.Logger

data class IngredientDefinition(
    val material: Material,
    val displayName: String,
    val abv: Double,
    val body: Double,
    val sweet: Double,
)

data class BeerBuffDefinition(
    val effectKey: String,
    val baseDurationSeconds: Int,
    val baseAmplifier: Int = 0,
    val maxAmplifier: Int = 1,
)

data class BeerRecipeDefinition(
    val id: String,
    val displayName: String,
    val hint: String,
    val colorRgb: Int,
    val baseGold: Long,
    val priority: Int,
    val minAbv: Double? = null,
    val maxAbv: Double? = null,
    val minBody: Double? = null,
    val maxBody: Double? = null,
    val minSweet: Double? = null,
    val maxSweet: Double? = null,
    val idealAbv: Double,
    val idealBody: Double,
    val idealSweet: Double,
    val isFallback: Boolean = false,
    val buffs: List<BeerBuffDefinition> = emptyList(),
)

data class WorldBeerConfig(
    val durationSeconds: Long,
    val addIngredientExtendSeconds: Long,
    val maxBottlesPerBatch: Int,
    val ingredientsByMaterial: Map<Material, IngredientDefinition>,
    val recipesById: Map<String, BeerRecipeDefinition>,
    val sortedRecipes: List<BeerRecipeDefinition>,
    val fallbackRecipe: BeerRecipeDefinition,
    val highAbvThreshold: Double = DEFAULT_HIGH_ABV_THRESHOLD,
    val highAbvNauseaBaseSeconds: Int = DEFAULT_HIGH_ABV_NAUSEA_BASE_SECONDS,
    val highAbvNauseaMaxSeconds: Int = DEFAULT_HIGH_ABV_NAUSEA_MAX_SECONDS,
    val overBrewedNauseaSeconds: Int = DEFAULT_OVER_BREWED_NAUSEA_SECONDS,
    val overBrewedHungerSeconds: Int = DEFAULT_OVER_BREWED_HUNGER_SECONDS,
) {
    companion object {
        const val DEFAULT_DURATION_SECONDS = 120L
        const val DEFAULT_EXTEND_SECONDS = 15L
        const val DEFAULT_MAX_BOTTLES = 9
        const val DEFAULT_HIGH_ABV_THRESHOLD = 14.0
        const val DEFAULT_HIGH_ABV_NAUSEA_BASE_SECONDS = 6
        const val DEFAULT_HIGH_ABV_NAUSEA_MAX_SECONDS = 12
        const val DEFAULT_OVER_BREWED_NAUSEA_SECONDS = 8
        const val DEFAULT_OVER_BREWED_HUNGER_SECONDS = 8
        const val MIN_PARAM = 0.0
        const val MAX_PARAM = 20.0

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
            isValidMaterial: (Material) -> Boolean = { true },
        ): WorldBeerConfig {
            val rawDuration =
                if (config.contains("brewing.duration-seconds")) {
                    config.getLong("brewing.duration-seconds")
                } else {
                    DEFAULT_DURATION_SECONDS
                }
            val durationSeconds =
                if (rawDuration > 0L) {
                    rawDuration
                } else {
                    logger?.warning("Invalid brewing.duration-seconds ($rawDuration). Using default.")
                    DEFAULT_DURATION_SECONDS
                }

            val rawExtend =
                if (config.contains("brewing.add-ingredient-extend-seconds")) {
                    config.getLong("brewing.add-ingredient-extend-seconds")
                } else {
                    DEFAULT_EXTEND_SECONDS
                }
            val extendSeconds =
                if (rawExtend >= 0L) {
                    minOf(rawExtend, durationSeconds)
                } else {
                    logger?.warning("Invalid brewing.add-ingredient-extend-seconds ($rawExtend). Using default.")
                    minOf(DEFAULT_EXTEND_SECONDS, durationSeconds)
                }

            val rawMaxBottles =
                if (config.contains("brewing.max-bottles-per-batch")) {
                    config.getInt("brewing.max-bottles-per-batch")
                } else {
                    DEFAULT_MAX_BOTTLES
                }
            val maxBottles =
                if (rawMaxBottles in 1..com.ququla89.ququlaworld.beer.item.CraftedBeerItem.MAX_STACK_SIZE) {
                    rawMaxBottles
                } else {
                    logger?.warning("Invalid brewing.max-bottles-per-batch ($rawMaxBottles). Using default.")
                    DEFAULT_MAX_BOTTLES
                }

            val parsedIngredients =
                parseIngredients(config.getConfigurationSection("ingredients"), logger, isValidMaterial)
            val ingredients =
                if (parsedIngredients.isNotEmpty()) {
                    parsedIngredients
                } else {
                    logger?.warning("No valid ingredients found in config.yml. Falling back to built-in defaults.")
                    defaultIngredients().associateBy { it.material }
                }

            val parsedRecipes = parseRecipes(config.getConfigurationSection("recipes"), logger)
            val recipes =
                if (parsedRecipes.isNotEmpty()) {
                    parsedRecipes
                } else {
                    logger?.warning("No valid recipes found in config.yml. Falling back to built-in defaults.")
                    defaultRecipes().associateBy { it.id }
                }

            val fallback =
                recipes.values.firstOrNull { it.isFallback }
                    ?: recipes.values.minByOrNull { it.priority }
                    ?: defaultFallbackRecipe()

            val sortedRecipes =
                recipes.values.sortedWith(
                    compareBy<BeerRecipeDefinition> { if (it.isFallback) 1 else 0 }
                        .thenByDescending { it.priority }
                        .thenBy { it.id },
                )

            val highAbvThreshold =
                config.getDouble("consumption.high-abv-threshold", DEFAULT_HIGH_ABV_THRESHOLD)
                    .takeIf { it.isFinite() && it in MIN_PARAM..MAX_PARAM }
                    ?: DEFAULT_HIGH_ABV_THRESHOLD
            val highAbvNauseaBaseSeconds =
                config.getInt("consumption.high-abv-nausea-base-seconds", DEFAULT_HIGH_ABV_NAUSEA_BASE_SECONDS)
                    .coerceIn(0, 300)
            val highAbvNauseaMaxSeconds =
                config.getInt("consumption.high-abv-nausea-max-seconds", DEFAULT_HIGH_ABV_NAUSEA_MAX_SECONDS)
                    .coerceIn(highAbvNauseaBaseSeconds, 300)
            val overBrewedNauseaSeconds =
                config.getInt("consumption.over-brewed-nausea-seconds", DEFAULT_OVER_BREWED_NAUSEA_SECONDS)
                    .coerceIn(0, 300)
            val overBrewedHungerSeconds =
                config.getInt("consumption.over-brewed-hunger-seconds", DEFAULT_OVER_BREWED_HUNGER_SECONDS)
                    .coerceIn(0, 300)

            return WorldBeerConfig(
                durationSeconds = durationSeconds,
                addIngredientExtendSeconds = extendSeconds,
                maxBottlesPerBatch = maxBottles,
                ingredientsByMaterial = ingredients,
                recipesById = recipes,
                sortedRecipes = sortedRecipes,
                fallbackRecipe = fallback,
                highAbvThreshold = highAbvThreshold,
                highAbvNauseaBaseSeconds = highAbvNauseaBaseSeconds,
                highAbvNauseaMaxSeconds = highAbvNauseaMaxSeconds,
                overBrewedNauseaSeconds = overBrewedNauseaSeconds,
                overBrewedHungerSeconds = overBrewedHungerSeconds,
            )
        }

        private fun parseIngredients(
            section: ConfigurationSection?,
            logger: Logger?,
            isValidMaterial: (Material) -> Boolean,
        ): Map<Material, IngredientDefinition> {
            if (section == null) return emptyMap()
            val result = LinkedHashMap<Material, IngredientDefinition>()
            for (key in section.getKeys(false)) {
                val entry = section.getConfigurationSection(key) ?: continue
                val material =
                    try {
                        Material.valueOf(key.trim().uppercase(Locale.ROOT))
                    } catch (_: IllegalArgumentException) {
                        logger?.warning("Skipping unknown ingredient material: $key")
                        continue
                    }
                if (!isValidMaterial(material)) {
                    logger?.warning("Skipping non-item ingredient material: $key")
                    continue
                }
                val name = entry.getString("name")?.trim()?.takeIf { it.isNotEmpty() } ?: material.name
                val abv = readParam(entry, "abv", key, logger) ?: continue
                val body = readParam(entry, "body", key, logger) ?: continue
                val sweet = readParam(entry, "sweet", key, logger) ?: continue
                result[material] = IngredientDefinition(material, name, abv, body, sweet)
            }
            return result
        }

        private fun parseRecipes(section: ConfigurationSection?, logger: Logger?): Map<String, BeerRecipeDefinition> {
            if (section == null) return emptyMap()
            val result = LinkedHashMap<String, BeerRecipeDefinition>()
            for (id in section.getKeys(false)) {
                val entry = section.getConfigurationSection(id) ?: continue
                val trimmedId = id.trim()
                if (trimmedId.isEmpty()) continue
                val name = entry.getString("name")?.trim()?.takeIf { it.isNotEmpty() } ?: trimmedId
                val hint = entry.getString("hint")?.trim().orEmpty()
                val colorRgb = parseHexColor(entry.getString("color"), 0xE8B923, logger, trimmedId)
                val baseGold = entry.getLong("base-points", 0L)
                if (baseGold <= 0L) {
                    logger?.warning("Skipping recipe '$trimmedId' with non-positive base-points ($baseGold).")
                    continue
                }
                val priority = entry.getInt("priority", 0)
                val isFallback = entry.getBoolean("fallback", false)
                val idealAbv = entry.getDouble("ideal-abv", 10.0).coerceIn(MIN_PARAM, MAX_PARAM)
                val idealBody = entry.getDouble("ideal-body", 10.0).coerceIn(MIN_PARAM, MAX_PARAM)
                val idealSweet = entry.getDouble("ideal-sweet", 10.0).coerceIn(MIN_PARAM, MAX_PARAM)
                val buffs = parseBuffList(entry.getMapList("buffs"), trimmedId, logger)

                result[trimmedId] =
                    BeerRecipeDefinition(
                        id = trimmedId,
                        displayName = name,
                        hint = hint,
                        colorRgb = colorRgb,
                        baseGold = baseGold,
                        priority = priority,
                        minAbv = readOptionalBound(entry, "min-abv"),
                        maxAbv = readOptionalBound(entry, "max-abv"),
                        minBody = readOptionalBound(entry, "min-body"),
                        maxBody = readOptionalBound(entry, "max-body"),
                        minSweet = readOptionalBound(entry, "min-sweet"),
                        maxSweet = readOptionalBound(entry, "max-sweet"),
                        idealAbv = idealAbv,
                        idealBody = idealBody,
                        idealSweet = idealSweet,
                        isFallback = isFallback,
                        buffs = buffs,
                    )
            }
            return result
        }

        private fun parseBuffList(
            rawList: List<Map<*, *>>,
            recipeId: String,
            logger: Logger?,
        ): List<BeerBuffDefinition> {
            if (rawList.isEmpty()) return emptyList()
            val result = mutableListOf<BeerBuffDefinition>()
            for (entry in rawList) {
                val rawEffect = (entry["effect"] as? String)?.trim()?.lowercase(Locale.ROOT)
                if (rawEffect.isNullOrEmpty() || rawEffect !in ALLOWED_EFFECT_KEYS) {
                    logger?.warning("Skipping invalid buff effect '$rawEffect' for recipe '$recipeId'.")
                    continue
                }
                val durationSeconds = (entry["duration-seconds"] as? Number)?.toInt() ?: 0
                if (durationSeconds <= 0) {
                    logger?.warning(
                        "Skipping invalid buff duration-seconds '$durationSeconds' for recipe '$recipeId'.",
                    )
                    continue
                }
                val baseAmplifier = ((entry["amplifier"] as? Number)?.toInt() ?: 0).coerceIn(0, 4)
                val maxAmplifier =
                    ((entry["max-amplifier"] as? Number)?.toInt() ?: baseAmplifier.coerceAtLeast(1)).coerceIn(0, 4)
                result.add(
                    BeerBuffDefinition(
                        effectKey = rawEffect,
                        baseDurationSeconds = durationSeconds.coerceAtMost(3_600),
                        baseAmplifier = baseAmplifier,
                        maxAmplifier = maxOf(baseAmplifier, maxAmplifier),
                    ),
                )
            }
            return result
        }

        private fun readParam(section: ConfigurationSection, key: String, owner: String, logger: Logger?): Double? {
            if (!section.contains(key)) {
                logger?.warning("Skipping ingredient '$owner' missing '$key'.")
                return null
            }
            val value = section.getDouble(key)
            if (value.isNaN() || value < MIN_PARAM || value > MAX_PARAM) {
                logger?.warning(
                    "Skipping ingredient '$owner' with invalid $key=$value (expected $MIN_PARAM..$MAX_PARAM).",
                )
                return null
            }
            return value
        }

        private fun readOptionalBound(section: ConfigurationSection, key: String): Double? =
            if (section.contains(key)) section.getDouble(key).coerceIn(MIN_PARAM, MAX_PARAM) else null

        fun parseHexColor(raw: String?, defaultRgb: Int, logger: Logger? = null, owner: String = ""): Int {
            val cleaned = raw?.trim()?.removePrefix("#").orEmpty()
            if (cleaned.isEmpty()) return defaultRgb
            return cleaned.toIntOrNull(16)?.and(0xFFFFFF) ?: run {
                logger?.warning("Invalid hex color '$raw' for recipe '$owner'. Using default.")
                defaultRgb
            }
        }

        fun defaultIngredients(): List<IngredientDefinition> = listOf(
            IngredientDefinition(Material.WHEAT, "小麦", 11.0, 10.0, 3.0),
            IngredientDefinition(Material.POTATO, "ジャガイモ", 15.0, 7.0, 2.0),
            IngredientDefinition(Material.SUGAR_CANE, "サトウキビ", 13.0, 4.0, 11.0),
            IngredientDefinition(Material.NETHER_WART, "ネザーウォート", 19.0, 12.0, 1.0),
            IngredientDefinition(Material.OAK_LEAVES, "オークの葉", 6.0, 14.0, 3.0),
            IngredientDefinition(Material.SPRUCE_LEAVES, "トウヒの葉", 8.0, 16.0, 2.0),
            IngredientDefinition(Material.BIRCH_LEAVES, "シラカバの葉", 7.0, 10.0, 5.0),
            IngredientDefinition(Material.CHERRY_LEAVES, "サクラの葉", 6.0, 9.0, 11.0),
            IngredientDefinition(Material.AZALEA_LEAVES, "ツツジの葉", 5.0, 12.0, 8.0),
            IngredientDefinition(Material.DANDELION, "タンポポ", 4.0, 7.0, 12.0),
            IngredientDefinition(Material.POPPY, "ポピー", 9.0, 11.0, 5.0),
            IngredientDefinition(Material.CORNFLOWER, "ヤグルマギク", 5.0, 8.0, 9.0),
            IngredientDefinition(Material.LILY_OF_THE_VALLEY, "スズラン", 7.0, 6.0, 13.0),
            IngredientDefinition(Material.APPLE, "リンゴ", 9.0, 7.0, 12.0),
            IngredientDefinition(Material.SWEET_BERRIES, "スイートベリー", 10.0, 8.0, 14.0),
            IngredientDefinition(Material.GLOW_BERRIES, "グロウベリー", 12.0, 9.0, 13.0),
            IngredientDefinition(Material.HONEYCOMB, "ハニカム", 6.0, 13.0, 19.0),
            IngredientDefinition(Material.SUGAR, "砂糖", 11.0, 2.0, 18.0),
            IngredientDefinition(Material.COCOA_BEANS, "カカオ豆", 8.0, 19.0, 6.0),
            IngredientDefinition(Material.BROWN_MUSHROOM, "茶色のキノコ", 12.0, 17.0, 2.0),
            IngredientDefinition(Material.PALE_OAK_LEAVES, "ペールオークの葉", 5.5, 13.5, 4.0),
            IngredientDefinition(Material.RED_POPLAR_LEAVES, "赤いポプラの葉", 7.0, 11.5, 7.5),
            IngredientDefinition(Material.ORANGE_POPLAR_LEAVES, "橙色のポプラの葉", 6.5, 11.0, 8.5),
            IngredientDefinition(Material.YELLOW_POPLAR_LEAVES, "黄色いポプラの葉", 6.0, 10.5, 9.0),
            IngredientDefinition(Material.FLOWERING_AZALEA_LEAVES, "開花したツツジの葉", 5.5, 11.0, 10.5),
            IngredientDefinition(Material.DARK_OAK_LEAVES, "ダークオークの葉", 7.5, 15.5, 2.5),
            IngredientDefinition(Material.JUNGLE_LEAVES, "ジャングルの葉", 6.5, 13.0, 4.5),
            IngredientDefinition(Material.ACACIA_LEAVES, "アカシアの葉", 6.0, 12.0, 5.0),
            IngredientDefinition(Material.MANGROVE_LEAVES, "マングローブの葉", 7.0, 14.0, 3.5),
            IngredientDefinition(Material.GOLDEN_DANDELION, "金のタンポポ", 5.0, 9.0, 16.0),
            IngredientDefinition(Material.OPEN_EYEBLOSSOM, "開いたヒトミソウ", 11.5, 13.0, 4.5),
            IngredientDefinition(Material.CLOSED_EYEBLOSSOM, "閉じたヒトミソウ", 9.0, 14.5, 3.5),
            IngredientDefinition(Material.WILDFLOWERS, "野花", 5.5, 8.5, 11.5),
            IngredientDefinition(Material.CACTUS_FLOWER, "サボテンの花", 8.5, 7.5, 13.0),
            IngredientDefinition(Material.PINK_PETALS, "ピンクの花びら", 5.5, 8.0, 12.5),
            IngredientDefinition(Material.TORCHFLOWER, "トーチフラワー", 13.0, 11.0, 6.5),
            IngredientDefinition(Material.SHELF_MUSHROOM, "サルノコシカケ", 10.5, 18.0, 2.0),
        )

        fun defaultFallbackRecipe(): BeerRecipeDefinition = BeerRecipeDefinition(
            id = "house_brew",
            displayName = "試作の雑酒",
            hint = "どの名酒の条件にも当てはまらなかった実験的な一杯",
            colorRgb = 0x95A5A6,
            baseGold = 10L,
            priority = 0,
            idealAbv = 10.0,
            idealBody = 10.0,
            idealSweet = 10.0,
            isFallback = true,
            buffs = listOf(BeerBuffDefinition("regeneration", 15, 0, 0)),
        )

        fun defaultRecipes(): List<BeerRecipeDefinition> = listOf(
            BeerRecipeDefinition(
                "nether_whisky",
                "灼熱ネザーウイスキー",
                "強烈な強さと重厚なコク、甘さを排した炎の一杯",
                0x8B2500,
                32L,
                90,
                minAbv = 15.0,
                minBody = 11.0,
                maxSweet = 4.0,
                idealAbv = 18.0,
                idealBody = 14.0,
                idealSweet = 2.0,
                buffs =
                listOf(
                    BeerBuffDefinition("strength", 60, 0, 1),
                    BeerBuffDefinition("fire_resistance", 60, 0, 0),
                ),
            ),
            BeerRecipeDefinition(
                "vodka_spirit",
                "極寒クリアスピリッツ",
                "強烈な強さながらすっきり軽快、甘みの少ない澄んだ酒",
                0xD6EAF8,
                26L,
                80,
                minAbv = 14.0,
                maxBody = 9.0,
                maxSweet = 4.0,
                idealAbv = 16.0,
                idealBody = 6.0,
                idealSweet = 2.0,
                buffs = listOf(BeerBuffDefinition("haste", 75, 0, 1)),
            ),
            BeerRecipeDefinition(
                "herbal_gin",
                "野草のボタニカルジン",
                "しっかりした強さに葉や花のほどよい厚みと微かな甘み",
                0xA8E6CF,
                24L,
                70,
                minAbv = 11.5,
                minBody = 9.0,
                maxBody = 15.0,
                minSweet = 4.0,
                maxSweet = 8.5,
                idealAbv = 13.0,
                idealBody = 12.0,
                idealSweet = 6.0,
                buffs = listOf(BeerBuffDefinition("luck", 90, 0, 1)),
            ),
            BeerRecipeDefinition(
                "honey_mead",
                "黄金ハニーミード",
                "とろけるような濃厚甘口と芳醇な厚みのある蜜酒",
                0xF2C94C,
                22L,
                65,
                minBody = 10.5,
                minSweet = 14.0,
                idealAbv = 8.0,
                idealBody = 13.0,
                idealSweet = 17.0,
                buffs = listOf(BeerBuffDefinition("regeneration", 35, 0, 1)),
            ),
            BeerRecipeDefinition(
                "sakura_wine",
                "桜花ロゼワイン",
                "軽やかな飲み口と華やかな甘みが調和した花の酒",
                0xF2A7C0,
                22L,
                60,
                minAbv = 5.0,
                maxAbv = 9.5,
                minBody = 6.0,
                maxBody = 12.0,
                minSweet = 9.0,
                maxSweet = 13.5,
                idealAbv = 7.5,
                idealBody = 9.5,
                idealSweet = 11.5,
                buffs = listOf(BeerBuffDefinition("night_vision", 90, 0, 0)),
            ),
            BeerRecipeDefinition(
                "dark_stout",
                "深森ダークスタウト",
                "重厚で濃密なコクが主役、甘さ控えめの黒ビール",
                0x3B2314,
                20L,
                55,
                minBody = 14.0,
                maxSweet = 6.0,
                idealAbv = 10.0,
                idealBody = 17.0,
                idealSweet = 4.0,
                buffs = listOf(BeerBuffDefinition("resistance", 60, 0, 1)),
            ),
            BeerRecipeDefinition(
                "berry_cider",
                "森の実ベリーシードル",
                "軽快な喉ごしに果実の甘酸っぱさが広がる一杯",
                0xC0392B,
                18L,
                50,
                minAbv = 8.0,
                maxAbv = 13.5,
                maxBody = 10.4,
                minSweet = 11.0,
                idealAbv = 10.5,
                idealBody = 8.5,
                idealSweet = 14.5,
                buffs = listOf(BeerBuffDefinition("speed", 75, 0, 1)),
            ),
            BeerRecipeDefinition(
                "amber_ale",
                "琥珀の芳醇エール",
                "ほどよい強さと深いコク、ほのかな甘みのバランス酒",
                0xC86419,
                18L,
                45,
                minAbv = 7.0,
                maxAbv = 11.4,
                minBody = 10.0,
                minSweet = 4.0,
                maxSweet = 9.0,
                idealAbv = 9.5,
                idealBody = 12.5,
                idealSweet = 6.0,
                buffs = listOf(BeerBuffDefinition("absorption", 75, 0, 1)),
            ),
            BeerRecipeDefinition(
                "dry_lager",
                "王都ドライラガー",
                "しっかりした強さとキレのある辛口の王道ビール",
                0xE8B923,
                16L,
                40,
                minAbv = 10.0,
                maxSweet = 4.0,
                idealAbv = 12.0,
                idealBody = 10.0,
                idealSweet = 2.0,
                buffs = listOf(BeerBuffDefinition("haste", 60, 0, 1)),
            ),
            defaultFallbackRecipe(),
        )
    }
}
