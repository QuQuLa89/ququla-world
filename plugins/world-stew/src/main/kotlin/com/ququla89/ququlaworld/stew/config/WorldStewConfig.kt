package com.ququla89.ququlaworld.stew.config

import org.bukkit.Material
import org.bukkit.configuration.file.FileConfiguration
import java.util.Locale
import java.util.logging.Logger

data class StewBuffDefinition(
    val effectKey: String,
    val baseDurationSeconds: Int,
    val baseAmplifier: Int = 0,
    val maxAmplifier: Int = 1,
)

enum class StewIngredientCategory(val displayName: String) {
    MEAT("肉類"),
    SEAFOOD("魚介"),
    VEGETABLE("野菜"),
    MUSHROOM("キノコ"),
    NETHER("ネザー素材"),
    SPICE("隠し味・香味"),
    ;

    companion object {
        fun fromConfigKey(raw: String?): StewIngredientCategory? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

enum class StewFireType(val displayName: String, val shortName: String) {
    CAMPFIRE("通常焚き火（まろやか中火）", "まろやか中火"),
    SOUL_CAMPFIRE("魂の焚き火（濃厚強火）", "濃厚強火"),
    ;

    companion object {
        fun fromConfigKey(raw: String?): StewFireType? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

data class StewIngredientProfile(
    val material: Material,
    val displayName: String,
    val category: StewIngredientCategory,
    val flavorPower: Double,
)

data class StewRecipeDefinition(
    val id: String,
    val displayName: String,
    val baseGold: Long,
    val priority: Int,
    val requiredMaterials: Set<Material>,
    val requiredCategories: Set<StewIngredientCategory>,
    val minDistinctIngredients: Int,
    val preferredFire: StewFireType,
    val hint: String,
    val isFallback: Boolean = false,
    val buffs: List<StewBuffDefinition> = emptyList(),
)

data class WorldStewConfig(
    val durationSeconds: Long,
    val maxBowls: Int,
    val maxDistinctIngredients: Int,
    val overstuffRatio: Double,
    val ingredients: Map<Material, StewIngredientProfile>,
    val recipes: List<StewRecipeDefinition>,
    val overStuffedHungerSeconds: Int = DEFAULT_OVER_STUFFED_HUNGER_SECONDS,
    val overStuffedSlownessSeconds: Int = DEFAULT_OVER_STUFFED_SLOWNESS_SECONDS,
) {
    val specialtyRecipes: List<StewRecipeDefinition> = recipes.filterNot { it.isFallback }
    val fallbackRecipe: StewRecipeDefinition =
        recipes.firstOrNull { it.isFallback }
            ?: defaultRecipes().first { it.isFallback }
    val recipeById: Map<String, StewRecipeDefinition> = recipes.associateBy { it.id }

    fun getIngredientProfile(material: Material): StewIngredientProfile? = ingredients[material]

    companion object {
        private const val DEFAULT_DURATION_SECONDS = 90L
        private const val DEFAULT_MAX_BOWLS = 8
        private const val DEFAULT_MAX_DISTINCT = 7
        private const val DEFAULT_OVERSTUFF_RATIO = 8.0
        const val DEFAULT_OVER_STUFFED_HUNGER_SECONDS = 10
        const val DEFAULT_OVER_STUFFED_SLOWNESS_SECONDS = 8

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
            isValidMaterial: (Material) -> Boolean = { material ->
                !material.name.startsWith("LEGACY_") &&
                    !material.name.endsWith("_AIR") &&
                    material != Material.AIR
            },
        ): WorldStewConfig {
            val durationSeconds = config.getLong(
                "cooking.duration-seconds",
                DEFAULT_DURATION_SECONDS,
            ).coerceIn(5L, 3_600L)
            val maxBowls = config.getInt("cooking.max-bowls", DEFAULT_MAX_BOWLS).coerceIn(1, 16)
            val maxDistinct = config.getInt("cooking.max-distinct-ingredients", DEFAULT_MAX_DISTINCT).coerceIn(1, 7)
            val overstuffRatio = config.getDouble(
                "cooking.overstuff-ratio",
                DEFAULT_OVERSTUFF_RATIO,
            ).coerceIn(1.5, 64.0)
            val overStuffedHungerSeconds =
                config.getInt(
                    "consumption.over-stuffed-hunger-seconds",
                    DEFAULT_OVER_STUFFED_HUNGER_SECONDS,
                ).coerceIn(0, 300)
            val overStuffedSlownessSeconds =
                config.getInt(
                    "consumption.over-stuffed-slowness-seconds",
                    DEFAULT_OVER_STUFFED_SLOWNESS_SECONDS,
                ).coerceIn(0, 300)

            val ingredients = linkedMapOf<Material, StewIngredientProfile>()
            val ingredientsSection = config.getConfigurationSection("ingredients")
            if (ingredientsSection != null) {
                for (key in ingredientsSection.getKeys(false)) {
                    val material = Material.matchMaterial(key.trim().uppercase())
                    if (material == null || !isValidMaterial(material)) {
                        logger?.warning("WorldStew: Skipping invalid ingredient material '$key'.")
                        continue
                    }
                    val section = ingredientsSection.getConfigurationSection(key) ?: continue
                    val category = StewIngredientCategory.fromConfigKey(section.getString("category"))
                    if (category == null) {
                        logger?.warning("WorldStew: Skipping ingredient '$key' with invalid category.")
                        continue
                    }
                    val displayName = section.getString("display-name")?.takeIf { it.isNotBlank() } ?: material.name
                    val flavorPower = section.getDouble("flavor-power", 3.0).coerceIn(0.5, 10.0)
                    ingredients[material] =
                        StewIngredientProfile(
                            material = material,
                            displayName = displayName,
                            category = category,
                            flavorPower = flavorPower,
                        )
                }
            }
            val effectiveIngredients = ingredients.ifEmpty { defaultIngredients() }

            val recipes = mutableListOf<StewRecipeDefinition>()
            val recipesSection = config.getConfigurationSection("recipes")
            if (recipesSection != null) {
                for (id in recipesSection.getKeys(false)) {
                    val section = recipesSection.getConfigurationSection(id) ?: continue
                    val displayName = section.getString("display-name")?.takeIf { it.isNotBlank() } ?: id
                    val baseGold = section.getLong("base-gold", 15L).coerceAtLeast(1L)
                    val priority = section.getInt("priority", 0)
                    val isFallback = section.getBoolean("fallback", false)
                    val preferredFire =
                        StewFireType.fromConfigKey(section.getString("preferred-fire")) ?: StewFireType.CAMPFIRE
                    val minDistinct = section.getInt("min-distinct", if (isFallback) 0 else 2).coerceIn(0, 7)
                    val hint = section.getString("hint").orEmpty()

                    val reqMaterials =
                        section.getStringList("required-materials")
                            .mapNotNull { raw ->
                                Material.matchMaterial(raw.trim().uppercase()).also { mat ->
                                    if (mat == null || !isValidMaterial(mat)) {
                                        logger?.warning("WorldStew: Recipe '$id' has invalid material '$raw'.")
                                    }
                                }
                            }
                            .filter(isValidMaterial)
                            .toSet()
                    val reqCategories =
                        section.getStringList("required-categories")
                            .mapNotNull { StewIngredientCategory.fromConfigKey(it) }
                            .toSet()
                    val buffs = parseBuffList(section.getMapList("buffs"), id, logger)

                    recipes.add(
                        StewRecipeDefinition(
                            id = id,
                            displayName = displayName,
                            baseGold = baseGold,
                            priority = priority,
                            requiredMaterials = reqMaterials,
                            requiredCategories = reqCategories,
                            minDistinctIngredients = minDistinct,
                            preferredFire = preferredFire,
                            hint = hint,
                            isFallback = isFallback,
                            buffs = buffs,
                        ),
                    )
                }
            }

            val effectiveRecipes =
                if (recipes.isEmpty()) {
                    defaultRecipes()
                } else {
                    if (recipes.none { it.isFallback }) {
                        recipes.add(defaultRecipes().first { it.isFallback })
                    }
                    recipes.sortedByDescending { it.priority }
                }

            return WorldStewConfig(
                durationSeconds = durationSeconds,
                maxBowls = maxBowls,
                maxDistinctIngredients = maxDistinct,
                overstuffRatio = overstuffRatio,
                ingredients = effectiveIngredients,
                recipes = effectiveRecipes,
                overStuffedHungerSeconds = overStuffedHungerSeconds,
                overStuffedSlownessSeconds = overStuffedSlownessSeconds,
            )
        }

        private fun parseBuffList(
            rawList: List<Map<*, *>>,
            recipeId: String,
            logger: Logger?,
        ): List<StewBuffDefinition> {
            if (rawList.isEmpty()) return emptyList()
            val result = mutableListOf<StewBuffDefinition>()
            for (entry in rawList) {
                val rawEffect = (entry["effect"] as? String)?.trim()?.lowercase(Locale.ROOT)
                if (rawEffect.isNullOrEmpty() || rawEffect !in ALLOWED_EFFECT_KEYS) {
                    logger?.warning("WorldStew: Recipe '$recipeId' has invalid buff effect '$rawEffect'; skipping.")
                    continue
                }
                val durationSeconds = (entry["duration-seconds"] as? Number)?.toInt() ?: 0
                if (durationSeconds <= 0) {
                    logger?.warning(
                        "WorldStew: Recipe '$recipeId' has invalid buff duration-seconds '$durationSeconds'; skipping.",
                    )
                    continue
                }
                val baseAmplifier = ((entry["amplifier"] as? Number)?.toInt() ?: 0).coerceIn(0, 4)
                val maxAmplifier =
                    ((entry["max-amplifier"] as? Number)?.toInt() ?: baseAmplifier.coerceAtLeast(1)).coerceIn(0, 4)
                result.add(
                    StewBuffDefinition(
                        effectKey = rawEffect,
                        baseDurationSeconds = durationSeconds.coerceAtMost(3_600),
                        baseAmplifier = baseAmplifier,
                        maxAmplifier = maxOf(baseAmplifier, maxAmplifier),
                    ),
                )
            }
            return result
        }

        fun defaultIngredients(): Map<Material, StewIngredientProfile> = linkedMapOf(
            Material.BEEF to StewIngredientProfile(Material.BEEF, "生の牛肉", StewIngredientCategory.MEAT, 4.0),
            Material.PORKCHOP to StewIngredientProfile(Material.PORKCHOP, "生の豚肉", StewIngredientCategory.MEAT, 3.5),
            Material.CHICKEN to StewIngredientProfile(Material.CHICKEN, "生の鶏肉", StewIngredientCategory.MEAT, 3.0),
            Material.MUTTON to StewIngredientProfile(Material.MUTTON, "生の羊肉", StewIngredientCategory.MEAT, 3.5),
            Material.RABBIT to StewIngredientProfile(Material.RABBIT, "生のウサギ肉", StewIngredientCategory.MEAT, 4.5),
            Material.COD to StewIngredientProfile(Material.COD, "生のタラ", StewIngredientCategory.SEAFOOD, 3.5),
            Material.SALMON to StewIngredientProfile(Material.SALMON, "生のサケ", StewIngredientCategory.SEAFOOD, 4.0),
            Material.KELP to StewIngredientProfile(Material.KELP, "コンブ", StewIngredientCategory.SEAFOOD, 2.5),
            Material.CARROT to StewIngredientProfile(Material.CARROT, "ニンジン", StewIngredientCategory.VEGETABLE, 3.0),
            Material.POTATO to StewIngredientProfile(Material.POTATO, "ジャガイモ", StewIngredientCategory.VEGETABLE, 3.0),
            Material.BEETROOT to
                StewIngredientProfile(Material.BEETROOT, "ビートルート", StewIngredientCategory.VEGETABLE, 3.5),
            Material.PUMPKIN to StewIngredientProfile(Material.PUMPKIN, "カボチャ", StewIngredientCategory.VEGETABLE, 3.5),
            Material.BROWN_MUSHROOM to
                StewIngredientProfile(Material.BROWN_MUSHROOM, "茶色のキノコ", StewIngredientCategory.MUSHROOM, 3.5),
            Material.RED_MUSHROOM to
                StewIngredientProfile(Material.RED_MUSHROOM, "赤色のキノコ", StewIngredientCategory.MUSHROOM, 3.5),
            Material.NETHER_WART to
                StewIngredientProfile(Material.NETHER_WART, "ネザーウォート", StewIngredientCategory.NETHER, 4.5),
            Material.CRIMSON_FUNGUS to
                StewIngredientProfile(Material.CRIMSON_FUNGUS, "真紅のキノコ", StewIngredientCategory.NETHER, 4.0),
            Material.WARPED_FUNGUS to
                StewIngredientProfile(Material.WARPED_FUNGUS, "歪んだキノコ", StewIngredientCategory.NETHER, 4.0),
            Material.DANDELION to StewIngredientProfile(Material.DANDELION, "タンポポ", StewIngredientCategory.SPICE, 2.5),
            Material.ALLIUM to StewIngredientProfile(Material.ALLIUM, "アリウム", StewIngredientCategory.SPICE, 3.0),
            Material.HONEYCOMB to StewIngredientProfile(Material.HONEYCOMB, "ハニカム", StewIngredientCategory.SPICE, 4.0),
            Material.GLOW_BERRIES to
                StewIngredientProfile(Material.GLOW_BERRIES, "グロウベリー", StewIngredientCategory.SPICE, 3.5),
            Material.SUGAR to StewIngredientProfile(Material.SUGAR, "砂糖", StewIngredientCategory.SPICE, 2.0),
            Material.SWEET_BERRIES to
                StewIngredientProfile(Material.SWEET_BERRIES, "スイートベリー", StewIngredientCategory.SPICE, 3.0),
            Material.SHELF_MUSHROOM to
                StewIngredientProfile(Material.SHELF_MUSHROOM, "サルノコシカケ", StewIngredientCategory.MUSHROOM, 4.0),
            Material.GOLDEN_DANDELION to
                StewIngredientProfile(Material.GOLDEN_DANDELION, "金のタンポポ", StewIngredientCategory.SPICE, 4.5),
            Material.WILDFLOWERS to
                StewIngredientProfile(Material.WILDFLOWERS, "野花", StewIngredientCategory.SPICE, 3.0),
            Material.CACTUS_FLOWER to
                StewIngredientProfile(Material.CACTUS_FLOWER, "サボテンの花", StewIngredientCategory.SPICE, 3.5),
            Material.OPEN_EYEBLOSSOM to
                StewIngredientProfile(Material.OPEN_EYEBLOSSOM, "開いたヒトミソウ", StewIngredientCategory.SPICE, 3.5),
            Material.CLOSED_EYEBLOSSOM to
                StewIngredientProfile(Material.CLOSED_EYEBLOSSOM, "閉じたヒトミソウ", StewIngredientCategory.SPICE, 3.0),
            Material.PINK_PETALS to
                StewIngredientProfile(Material.PINK_PETALS, "ピンクの花びら", StewIngredientCategory.SPICE, 2.5),
            Material.TORCHFLOWER to
                StewIngredientProfile(Material.TORCHFLOWER, "トーチフラワー", StewIngredientCategory.SPICE, 4.0),
        )

        fun defaultRecipes(): List<StewRecipeDefinition> = listOf(
            StewRecipeDefinition(
                id = "nether_inferno_stew",
                displayName = "灼熱のネザーシチュー",
                baseGold = 32L,
                priority = 90,
                requiredMaterials = emptySet(),
                requiredCategories = setOf(StewIngredientCategory.NETHER, StewIngredientCategory.MEAT),
                minDistinctIngredients = 3,
                preferredFire = StewFireType.SOUL_CAMPFIRE,
                hint = "ネザー素材と肉類を合わせた、魂の焚き火向きの刺激的な鍋",
                buffs = listOf(StewBuffDefinition("fire_resistance", 90, 0, 0)),
            ),
            StewRecipeDefinition(
                id = "royal_bouillabaisse",
                displayName = "王都のブイヤベース",
                baseGold = 28L,
                priority = 80,
                requiredMaterials = setOf(Material.COD, Material.SALMON),
                requiredCategories = setOf(StewIngredientCategory.VEGETABLE),
                minDistinctIngredients = 3,
                preferredFire = StewFireType.CAMPFIRE,
                hint = "タラとサケに野菜を添え、じっくり煮込んだ海の幸のスープ",
                buffs = listOf(StewBuffDefinition("dolphins_grace", 60, 0, 0)),
            ),
            StewRecipeDefinition(
                id = "hunters_rabbit_stew",
                displayName = "狩人の特製ウサギシチュー",
                baseGold = 26L,
                priority = 75,
                requiredMaterials = setOf(Material.RABBIT, Material.CARROT, Material.POTATO),
                requiredCategories = emptySet(),
                minDistinctIngredients = 3,
                preferredFire = StewFireType.CAMPFIRE,
                hint = "ウサギ肉・ニンジン・ジャガイモが織りなす定番の狩人鍋",
                buffs = listOf(StewBuffDefinition("speed", 75, 0, 1)),
            ),
            StewRecipeDefinition(
                id = "crimson_borscht",
                displayName = "深紅の王室ボルシチ",
                baseGold = 24L,
                priority = 70,
                requiredMaterials = setOf(Material.BEETROOT, Material.BEEF),
                requiredCategories = emptySet(),
                minDistinctIngredients = 3,
                preferredFire = StewFireType.SOUL_CAMPFIRE,
                hint = "ビートルートと牛肉を強火で煮詰めた深紅の一皿",
                buffs = listOf(StewBuffDefinition("strength", 75, 0, 1)),
            ),
            StewRecipeDefinition(
                id = "autumn_pumpkin_potage",
                displayName = "黄金カボチャのポタージュ",
                baseGold = 22L,
                priority = 65,
                requiredMaterials = setOf(Material.PUMPKIN),
                requiredCategories = setOf(StewIngredientCategory.SPICE),
                minDistinctIngredients = 3,
                preferredFire = StewFireType.CAMPFIRE,
                hint = "カボチャに隠し味を加え、まろやかに仕上げた黄金のスープ",
                buffs = listOf(StewBuffDefinition("absorption", 90, 0, 1)),
            ),
            StewRecipeDefinition(
                id = "forest_mushroom_cream",
                displayName = "深森のきのこクリーム煮",
                baseGold = 22L,
                priority = 60,
                requiredMaterials = setOf(Material.BROWN_MUSHROOM, Material.RED_MUSHROOM),
                requiredCategories = emptySet(),
                minDistinctIngredients = 3,
                preferredFire = StewFireType.CAMPFIRE,
                hint = "二色の森キノコにさらにもう一品を合わせた芳醇な煮込み",
                buffs = listOf(StewBuffDefinition("regeneration", 40, 0, 1)),
            ),
            StewRecipeDefinition(
                id = "seaside_kelp_chowder",
                displayName = "潮風のコンブチャウダー",
                baseGold = 20L,
                priority = 55,
                requiredMaterials = setOf(Material.KELP, Material.POTATO),
                requiredCategories = emptySet(),
                minDistinctIngredients = 2,
                preferredFire = StewFireType.CAMPFIRE,
                hint = "コンブとジャガイモが溶け合う素朴で優しい磯のスープ",
                buffs = listOf(StewBuffDefinition("water_breathing", 120, 0, 0)),
            ),
            StewRecipeDefinition(
                id = "herbal_flower_broth",
                displayName = "野花の薬草コンソメ",
                baseGold = 20L,
                priority = 50,
                requiredMaterials = setOf(Material.DANDELION, Material.ALLIUM),
                requiredCategories = emptySet(),
                minDistinctIngredients = 2,
                preferredFire = StewFireType.CAMPFIRE,
                hint = "タンポポとアリウムを煮出した香り豊かな澄んだスープ",
                buffs = listOf(StewBuffDefinition("luck", 120, 0, 1)),
            ),
            StewRecipeDefinition(
                id = "hearty_pioneer_pot",
                displayName = "開拓者の具だくさん鍋",
                baseGold = 18L,
                priority = 40,
                requiredMaterials = emptySet(),
                requiredCategories = setOf(StewIngredientCategory.MEAT, StewIngredientCategory.VEGETABLE),
                minDistinctIngredients = 3,
                preferredFire = StewFireType.SOUL_CAMPFIRE,
                hint = "肉と野菜をたっぷり放り込んだ力強い開拓者の鍋",
                buffs =
                listOf(
                    StewBuffDefinition("resistance", 60, 0, 1),
                    StewBuffDefinition("saturation", 1, 0, 1),
                ),
            ),
            StewRecipeDefinition(
                id = "mystery_pot",
                displayName = "闇鍋シチュー",
                baseGold = 10L,
                priority = 0,
                requiredMaterials = emptySet(),
                requiredCategories = emptySet(),
                minDistinctIngredients = 0,
                preferredFire = StewFireType.CAMPFIRE,
                hint = "どの名物レシピにも当てはまらなかった謎多き一皿",
                isFallback = true,
                buffs = listOf(StewBuffDefinition("night_vision", 60, 0, 0)),
            ),
        )
    }
}
