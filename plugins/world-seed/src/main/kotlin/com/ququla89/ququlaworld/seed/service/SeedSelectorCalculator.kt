package com.ququla89.ququlaworld.seed.service

import com.ququla89.ququlaworld.seed.config.SeedDefinition
import com.ququla89.ququlaworld.seed.config.SeedRankWeights
import java.util.EnumMap
import kotlin.math.roundToLong
import kotlin.random.Random

enum class SeedRank(val displayName: String, val multiplier: Double, val tier: Int) {
    COMMON("選りすぐり", 1.0, 0),
    FINE("特選", 1.5, 1),
    PRIME("極選", 2.5, 2),
    EXQUISITE("幻の一粒", 4.0, 3),
    ;

    companion object {
        fun fromName(raw: String?): SeedRank? = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

data class SieveSeedResult(
    val seed: SeedDefinition,
    val inputCount: Int,
    val selectedByRank: Map<SeedRank, Int>,
    val boneMealCount: Int,
) {
    val totalSelected: Int = selectedByRank.values.sum()
    val highestRank: SeedRank? = selectedByRank.keys.maxByOrNull { it.tier }
}

object SeedSelectorCalculator {
    fun sieveBatch(
        seed: SeedDefinition,
        count: Int,
        weights: SeedRankWeights,
        random: Random = Random.Default,
    ): SieveSeedResult {
        if (count <= 0) {
            return SieveSeedResult(seed, 0, emptyMap(), 0)
        }
        val selected = EnumMap<SeedRank, Int>(SeedRank::class.java)
        var boneMeal = 0
        repeat(count) {
            if (random.nextDouble() < seed.selectChance) {
                val rank = rollRank(weights, random.nextDouble())
                selected[rank] = (selected[rank] ?: 0) + 1
            } else if (random.nextDouble() < seed.boneMealChance) {
                boneMeal++
            }
        }
        return SieveSeedResult(
            seed = seed,
            inputCount = count,
            selectedByRank = selected,
            boneMealCount = boneMeal,
        )
    }

    fun rollRank(weights: SeedRankWeights, normalizedRoll: Double): SeedRank {
        val total = weights.total
        if (total <= 0.0) return SeedRank.COMMON
        val target = normalizedRoll.coerceIn(0.0, 0.999999999) * total
        var acc = weights.common
        if (target < acc) return SeedRank.COMMON
        acc += weights.fine
        if (target < acc) return SeedRank.FINE
        acc += weights.prime
        if (target < acc) return SeedRank.PRIME
        return SeedRank.EXQUISITE
    }

    fun calculateUnitGold(baseGold: Long, rank: SeedRank): Long =
        (baseGold.toDouble() * rank.multiplier).roundToLong().coerceAtLeast(1L)
}
