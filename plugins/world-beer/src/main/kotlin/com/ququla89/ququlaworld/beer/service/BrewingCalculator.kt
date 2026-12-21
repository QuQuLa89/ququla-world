package com.ququla89.ququlaworld.beer.service

import com.ququla89.ququlaworld.beer.config.BeerRecipeDefinition
import com.ququla89.ququlaworld.beer.config.IngredientDefinition
import com.ququla89.ququlaworld.beer.config.WorldBeerConfig
import kotlin.math.abs
import kotlin.math.roundToLong

enum class BeerRank(val displayName: String, val multiplier: Double, val order: Int) {
    COMMON("並", 1.0, 0),
    FINE("上", 1.5, 1),
    PRIME("特上", 2.5, 2),
    EXQUISITE("極上", 4.0, 3),
    ;

    companion object {
        fun fromScore(score: Double): BeerRank = when {
            score >= 88.0 -> EXQUISITE
            score >= 70.0 -> PRIME
            score >= 50.0 -> FINE
            else -> COMMON
        }

        fun fromName(raw: String?): BeerRank? = entries.firstOrNull { it.name == raw }
    }
}

data class BrewingParameters(
    val abv: Double,
    val body: Double,
    val sweet: Double,
    val overBrewed: Boolean,
    val ingredientSummary: String,
)

data class BrewingOutcome(
    val recipe: BeerRecipeDefinition,
    val params: BrewingParameters,
    val score: Double,
    val rank: BeerRank,
)

object BrewingCalculator {
    fun calculateParameters(ingredientCounts: Map<IngredientDefinition, Int>, bottleCount: Int): BrewingParameters {
        require(bottleCount > 0) { "bottleCount must be positive: $bottleCount" }
        val positive = ingredientCounts.filterValues { it > 0 }
        require(positive.isNotEmpty()) { "ingredientCounts must contain at least one item" }

        val totalCount = positive.values.sum()
        val baseAbv = positive.entries.sumOf { (def, count) -> def.abv * count } / totalCount
        val baseBody = positive.entries.sumOf { (def, count) -> def.body * count } / totalCount
        val baseSweet = positive.entries.sumOf { (def, count) -> def.sweet * count } / totalCount

        val distinct = positive.size
        val blendAbvBonus = if (distinct >= 3) 0.5 else 0.0
        val blendBodyBonus =
            when {
                distinct >= 3 -> 1.5
                distinct == 2 -> 0.8
                else -> 0.0
            }

        val ratio = totalCount.toDouble() / bottleCount.toDouble()
        val factor = amountFactor(ratio)
        val overBrewed = ratio > 8.0

        val abv =
            round1((baseAbv * factor + blendAbvBonus).coerceIn(WorldBeerConfig.MIN_PARAM, WorldBeerConfig.MAX_PARAM))
        val body =
            round1((baseBody * factor + blendBodyBonus).coerceIn(WorldBeerConfig.MIN_PARAM, WorldBeerConfig.MAX_PARAM))
        val sweet = round1((baseSweet * factor).coerceIn(WorldBeerConfig.MIN_PARAM, WorldBeerConfig.MAX_PARAM))

        return BrewingParameters(
            abv = abv,
            body = body,
            sweet = sweet,
            overBrewed = overBrewed,
            ingredientSummary = formatIngredientSummary(positive),
        )
    }

    fun amountFactor(ratio: Double): Double = when {
        ratio <= 0.0 -> 0.0
        ratio < 2.0 -> 0.65 + 0.125 * ratio
        ratio <= 8.0 -> 0.95 + 0.17 * (1.0 - abs(ratio - 4.0) / 4.0)
        else -> maxOf(0.65, 1.05 - 0.04 * (ratio - 8.0))
    }

    fun matchesRecipe(params: BrewingParameters, recipe: BeerRecipeDefinition): Boolean {
        if (recipe.isFallback) return false
        if (recipe.minAbv != null && params.abv < recipe.minAbv) return false
        if (recipe.maxAbv != null && params.abv > recipe.maxAbv) return false
        if (recipe.minBody != null && params.body < recipe.minBody) return false
        if (recipe.maxBody != null && params.body > recipe.maxBody) return false
        if (recipe.minSweet != null && params.sweet < recipe.minSweet) return false
        if (recipe.maxSweet != null && params.sweet > recipe.maxSweet) return false
        return true
    }

    fun evaluate(
        ingredientCounts: Map<IngredientDefinition, Int>,
        bottleCount: Int,
        recipes: List<BeerRecipeDefinition>,
        fallbackRecipe: BeerRecipeDefinition,
    ): BrewingOutcome {
        val params = calculateParameters(ingredientCounts, bottleCount)
        val matched =
            recipes
                .filter { !it.isFallback }
                .sortedWith(compareByDescending<BeerRecipeDefinition> { it.priority }.thenBy { it.id })
                .firstOrNull { matchesRecipe(params, it) }

        val recipe = matched ?: fallbackRecipe
        val avgDiff =
            (
                abs(params.abv - recipe.idealAbv) +
                    abs(params.body - recipe.idealBody) +
                    abs(params.sweet - recipe.idealSweet)
                ) / 3.0
        val penalty = if (params.overBrewed) 15.0 else 0.0
        val rawScore = (100.0 - avgDiff * 11.0 - penalty).coerceIn(0.0, 100.0)
        val score = round1(if (matched == null) minOf(rawScore, 49.9) else rawScore)
        val rank = if (matched == null) BeerRank.COMMON else BeerRank.fromScore(score)

        return BrewingOutcome(recipe = recipe, params = params, score = score, rank = rank)
    }

    fun describeTastingHints(params: BrewingParameters): List<String> {
        val hints = mutableListOf<String>()
        hints.add("強さの気配: ${abvHint(params.abv)}")
        hints.add("厚みの気配: ${bodyHint(params.body)}")
        hints.add("甘みの気配: ${sweetHint(params.sweet)}")
        if (params.overBrewed) {
            hints.add("※素材が少し多すぎる気配がします")
        }
        return hints
    }

    fun describeIngredientTraits(def: IngredientDefinition): String {
        val abvWord =
            when {
                def.abv >= 14.0 -> "強め"
                def.abv >= 9.0 -> "ほどよい"
                else -> "控えめ"
            }
        val bodyWord =
            when {
                def.body >= 14.0 -> "重厚"
                def.body >= 9.0 -> "まろやか"
                else -> "軽快"
            }
        val sweetWord =
            when {
                def.sweet >= 12.0 -> "甘い"
                def.sweet >= 6.0 -> "ほのか"
                else -> "辛口"
            }
        return "強さ:$abvWord / コク:$bodyWord / 甘み:$sweetWord"
    }

    fun abvHint(abv: Double): String = when {
        abv < 5.0 -> "微かな発酵感"
        abv < 10.0 -> "軽やかな飲み口"
        abv < 14.0 -> "しっかりした強さ"
        else -> "強烈なアルコールの気配"
    }

    fun bodyHint(body: Double): String = when {
        body < 6.0 -> "すっきり軽快"
        body < 11.0 -> "まろやかな厚み"
        body < 15.0 -> "芳醇で深いコク"
        else -> "重厚で濃密な香り"
    }

    fun sweetHint(sweet: Double): String = when {
        sweet < 4.5 -> "キレのある辛口"
        sweet < 9.0 -> "ほのかな甘み"
        sweet < 13.5 -> "華やかな甘み"
        else -> "とろけるような濃厚甘口"
    }

    fun calculateUnitGold(baseGold: Long, rank: BeerRank): Long {
        if (baseGold <= 0L) return 0L
        return (baseGold.toDouble() * rank.multiplier).roundToLong().coerceAtLeast(1L)
    }

    fun calculateDeliveryGold(baseGold: Long, rank: BeerRank, amount: Int): Long {
        if (baseGold <= 0L || amount <= 0) return 0L
        return calculateUnitGold(baseGold, rank) * amount.toLong()
    }

    private fun formatIngredientSummary(positive: Map<IngredientDefinition, Int>): String {
        val sorted = positive.entries.sortedByDescending { it.value }
        val head = sorted.take(3).joinToString(", ") { "${it.key.displayName}x${it.value}" }
        return if (sorted.size > 3) "$head 他${sorted.size - 3}種" else head
    }

    private fun round1(value: Double): Double = (value * 10.0).roundToLong() / 10.0
}
