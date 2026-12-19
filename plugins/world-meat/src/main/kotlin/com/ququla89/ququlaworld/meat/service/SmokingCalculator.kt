package com.ququla89.ququlaworld.meat.service

import com.ququla89.ququlaworld.meat.config.WoodDefinition
import org.bukkit.Material
import kotlin.math.roundToLong

enum class CampfireKind(
    val displayName: String,
    val aromaMultiplier: Double,
    val umamiMultiplier: Double,
) {
    NORMAL("通常の焚き火", 1.15, 1.00),
    SOUL("魂の焚き火", 1.00, 1.25),
    ;

    companion object {
        fun fromName(raw: String?): CampfireKind = entries.firstOrNull { it.name == raw } ?: NORMAL
    }
}

enum class SmokeRank(
    val displayName: String,
    val multiplier: Double,
    val order: Int,
) {
    COMMON("並", 1.0, 0),
    FINE("上", 1.5, 1),
    PRIME("特上", 2.5, 2),
    EXQUISITE("極上", 4.0, 3),
    ;

    companion object {
        fun fromScore(score: Double): SmokeRank =
            when {
                score >= 88.0 -> EXQUISITE
                score >= 70.0 -> PRIME
                score >= 50.0 -> FINE
                else -> COMMON
            }

        fun fromName(raw: String?): SmokeRank? = entries.firstOrNull { it.name == raw }
    }
}

data class SmokingOutcome(
    val aroma: Double,
    val umami: Double,
    val score: Double,
    val rank: SmokeRank,
    val campfireKind: CampfireKind,
    val overSmoked: Boolean,
    val woodSummary: String,
)

object SmokingCalculator {
    fun calculate(
        woodCounts: Map<WoodDefinition, Int>,
        totalMeatCount: Int,
        campfireKind: CampfireKind,
    ): SmokingOutcome {
        require(totalMeatCount > 0) { "totalMeatCount must be positive: $totalMeatCount" }
        val positiveWoods = woodCounts.filterValues { it > 0 }
        require(positiveWoods.isNotEmpty()) { "woodCounts must contain at least one wood item" }

        val totalWoodCount = positiveWoods.values.sum()
        val baseAroma = positiveWoods.entries.sumOf { (wood, count) -> wood.aroma * count } / totalWoodCount
        val baseUmami = positiveWoods.entries.sumOf { (wood, count) -> wood.umami * count } / totalWoodCount

        val distinctWoods = positiveWoods.size
        val blendAromaBonus =
            when {
                distinctWoods >= 3 -> 10.0
                distinctWoods == 2 -> 6.0
                else -> 0.0
            }
        val blendUmamiBonus = if (distinctWoods >= 3) 4.0 else 0.0

        val ratio = totalWoodCount.toDouble() / totalMeatCount.toDouble()
        val factor = amountFactor(ratio)
        val overSmoked = ratio > 4.0

        val aroma = round1(((baseAroma * factor * campfireKind.aromaMultiplier) + blendAromaBonus).coerceIn(0.0, 100.0))
        val umami = round1(((baseUmami * factor * campfireKind.umamiMultiplier) + blendUmamiBonus).coerceIn(0.0, 100.0))
        val score = round1((aroma + umami) / 2.0)
        val rank = SmokeRank.fromScore(score)

        return SmokingOutcome(
            aroma = aroma,
            umami = umami,
            score = score,
            rank = rank,
            campfireKind = campfireKind,
            overSmoked = overSmoked,
            woodSummary = formatWoodSummary(positiveWoods),
        )
    }

    fun amountFactor(ratio: Double): Double =
        when {
            ratio <= 0.0 -> 0.0
            ratio < 1.0 -> 0.65 + 0.25 * ratio
            ratio <= 2.5 -> 0.90 + 0.15 * ((ratio - 1.0) / 1.5)
            ratio <= 4.0 -> 1.05 - 0.10 * ((ratio - 2.5) / 1.5)
            else -> maxOf(0.55, 0.95 - 0.10 * (ratio - 4.0))
        }

    fun calculateDeliveryPoints(
        basePoints: Long,
        rank: SmokeRank,
        amount: Int,
    ): Long {
        if (basePoints <= 0L || amount <= 0) return 0L
        val unitPoints = (basePoints.toDouble() * rank.multiplier).roundToLong().coerceAtLeast(1L)
        return unitPoints * amount.toLong()
    }

    fun calculateUnitPoints(
        basePoints: Long,
        rank: SmokeRank,
    ): Long = calculateDeliveryPoints(basePoints, rank, 1)

    fun buildFingerprint(
        meatCounts: Map<Material, Int>,
        woodCounts: Map<Material, Int>,
        campfireKind: CampfireKind,
    ): String {
        val meats =
            meatCounts.entries
                .filter { it.value > 0 }
                .sortedBy { it.key.name }
                .joinToString(",") { "${it.key.name}=${it.value}" }
        val woods =
            woodCounts.entries
                .filter { it.value > 0 }
                .sortedBy { it.key.name }
                .joinToString(",") { "${it.key.name}=${it.value}" }
        return "${campfireKind.name}|M:$meats|W:$woods"
    }

    fun formatWoodSummary(woodCounts: Map<WoodDefinition, Int>): String {
        val sorted =
            woodCounts.entries
                .filter { it.value > 0 }
                .sortedWith(compareByDescending<Map.Entry<WoodDefinition, Int>> { it.value }.thenBy { it.key.displayName })
        val top = sorted.take(3).joinToString("・") { it.key.displayName }
        return if (sorted.size > 3) "$top ほか" else top
    }

    fun round1(value: Double): Double = (value * 10.0).roundToLong() / 10.0
}
