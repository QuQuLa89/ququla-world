package com.ququla89.ququlaworld.stew.service

import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.config.StewIngredientCategory
import com.ququla89.ququlaworld.stew.config.StewRecipeDefinition
import com.ququla89.ququlaworld.stew.config.WorldStewConfig
import org.bukkit.Material
import kotlin.math.roundToLong

enum class StewRank(val displayName: String, val multiplier: Double, val tier: Int) {
    COMMON("並", 1.0, 0),
    FINE("上", 1.5, 1),
    PRIME("特上", 2.5, 2),
    EXQUISITE("極上", 4.0, 3),
    ;

    companion object {
        fun fromScore(score: Double): StewRank = when {
            score >= 88.0 -> EXQUISITE
            score >= 70.0 -> PRIME
            score >= 50.0 -> FINE
            else -> COMMON
        }

        fun fromName(raw: String?): StewRank? = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

data class StewOutcome(
    val recipe: StewRecipeDefinition,
    val rank: StewRank,
    val score: Double,
    val fireType: StewFireType,
    val overStuffed: Boolean,
    val ingredientSummary: String,
)

object StewRecipeCalculator {
    fun evaluate(
        ingredients: Map<Material, Int>,
        bowlCount: Int,
        fireType: StewFireType,
        config: WorldStewConfig,
    ): StewOutcome {
        val validEntries = ingredients.filterValues { it > 0 }
        val totalCount = validEntries.values.sum()
        val distinctMaterials = validEntries.keys
        val presentCategories =
            distinctMaterials
                .mapNotNull { config.getIngredientProfile(it)?.category }
                .toSet()
        val distinctSpices =
            distinctMaterials.count { config.getIngredientProfile(it)?.category == StewIngredientCategory.SPICE }
        val avgFlavorPower =
            if (totalCount <= 0) {
                0.0
            } else {
                validEntries.entries.sumOf { (mat, count) ->
                    (config.getIngredientProfile(mat)?.flavorPower ?: 2.0) * count.toDouble()
                } / totalCount.toDouble()
            }

        val summary = formatIngredientSummary(validEntries, config)
        val ratio = totalCount.toDouble() / bowlCount.coerceAtLeast(1).toDouble()
        val overStuffed = ratio > config.overstuffRatio

        val matched =
            config.specialtyRecipes
                .sortedByDescending { it.priority }
                .firstOrNull { recipe ->
                    matchesRecipe(recipe, distinctMaterials, presentCategories)
                }

        if (matched == null) {
            return StewOutcome(
                recipe = config.fallbackRecipe,
                rank = StewRank.COMMON,
                score = 35.0,
                fireType = fireType,
                overStuffed = overStuffed,
                ingredientSummary = summary,
            )
        }

        val base = 42.0
        val varietyBonus = ((distinctMaterials.size - 1).coerceAtLeast(0) * 6.0).coerceAtMost(24.0)
        val fireBonus = if (fireType == matched.preferredFire) 14.0 else 4.0
        val spiceBonus =
            when {
                distinctSpices >= 2 -> 14.0
                distinctSpices == 1 -> 10.0
                else -> 0.0
            }
        val avgFlavorBonus = (avgFlavorPower * 2.0).coerceIn(0.0, 10.0)
        val overStuffPenalty = if (overStuffed) 18.0 else 0.0

        val score = (base + varietyBonus + fireBonus + spiceBonus + avgFlavorBonus - overStuffPenalty).coerceIn(
            0.0,
            100.0,
        )
        return StewOutcome(
            recipe = matched,
            rank = StewRank.fromScore(score),
            score = score,
            fireType = fireType,
            overStuffed = overStuffed,
            ingredientSummary = summary,
        )
    }

    fun calculateUnitGold(baseGold: Long, rank: StewRank): Long =
        (baseGold.toDouble() * rank.multiplier).roundToLong().coerceAtLeast(1L)

    fun describeAromaHints(
        ingredients: Map<Material, Int>,
        bowlCount: Int,
        fireType: StewFireType?,
        config: WorldStewConfig,
    ): List<String> {
        val validEntries = ingredients.filterValues { it > 0 }
        if (validEntries.isEmpty()) {
            return listOf("具材の気配: まだお湯が沸いているだけです。")
        }

        val hints = mutableListOf<String>()
        val categories =
            validEntries.keys
                .mapNotNull { config.getIngredientProfile(it)?.category }
                .toSet()
        val spiceCount =
            validEntries.keys.count { config.getIngredientProfile(it)?.category == StewIngredientCategory.SPICE }
        val totalCount = validEntries.values.sum()
        val overStuffed = bowlCount > 0 && (totalCount.toDouble() / bowlCount.toDouble()) > config.overstuffRatio

        val categoryLabel =
            if (categories.isEmpty()) {
                "未知の素材"
            } else {
                categories.joinToString("・") { it.displayName }
            }
        hints.add("立ち上る気配: $categoryLabel")

        hints.add(
            when {
                spiceCount >= 2 -> "香味: 複雑な隠し味が重なり、芳醇な香りが漂います。"
                spiceCount == 1 -> "香味: ほどよい隠し味が全体の味を引き締めています。"
                else -> "香味: 素朴な素材の香りです。隠し味を足すと深まりそうです。"
            },
        )

        if (fireType != null) {
            hints.add("火加減: ${fireType.displayName}")
        } else {
            hints.add("火加減: 下の焚き火が消えているか、未設置です。")
        }

        if (overStuffed) {
            hints.add("状態: 具材が多すぎて煮詰まり気味です。")
        }
        return hints
    }

    fun formatIngredientSummary(ingredients: Map<Material, Int>, config: WorldStewConfig): String {
        val valid = ingredients.filterValues { it > 0 }
        if (valid.isEmpty()) return "なし"
        return valid.entries
            .sortedByDescending { it.value }
            .take(4)
            .joinToString("・") { (material, count) ->
                val name = config.getIngredientProfile(material)?.displayName ?: material.name
                "${name}x$count"
            } + if (valid.size > 4) " ほか" else ""
    }

    private fun matchesRecipe(
        recipe: StewRecipeDefinition,
        distinctMaterials: Set<Material>,
        presentCategories: Set<StewIngredientCategory>,
    ): Boolean {
        if (distinctMaterials.size < recipe.minDistinctIngredients) return false
        if (!distinctMaterials.containsAll(recipe.requiredMaterials)) return false
        if (!presentCategories.containsAll(recipe.requiredCategories)) return false
        return true
    }
}
