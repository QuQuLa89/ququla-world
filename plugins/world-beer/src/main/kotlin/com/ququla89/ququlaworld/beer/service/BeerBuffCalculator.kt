package com.ququla89.ququlaworld.beer.service

import com.ququla89.ququlaworld.beer.config.BeerBuffDefinition
import com.ququla89.ququlaworld.beer.service.BeerRank.COMMON
import com.ququla89.ququlaworld.beer.service.BeerRank.EXQUISITE
import com.ququla89.ququlaworld.beer.service.BeerRank.FINE
import com.ququla89.ququlaworld.beer.service.BeerRank.PRIME
import kotlin.math.roundToInt

data class ComputedBeerBuff(val effectKey: String, val durationTicks: Int, val amplifier: Int)

object BeerBuffCalculator {
    private const val TICKS_PER_SECOND = 20

    fun durationMultiplier(rank: BeerRank): Double = when (rank) {
        COMMON -> 1.0
        FINE -> 1.35
        PRIME -> 1.7
        EXQUISITE -> 2.2
    }

    fun amplifierBonus(rank: BeerRank): Int = when (rank) {
        COMMON, FINE -> 0
        PRIME, EXQUISITE -> 1
    }

    fun compute(
        buffs: List<BeerBuffDefinition>,
        rank: BeerRank,
        abv: Double,
        overBrewed: Boolean,
        highAbvThreshold: Double,
        highAbvNauseaBaseSeconds: Int,
        highAbvNauseaMaxSeconds: Int,
        overBrewedNauseaSeconds: Int,
        overBrewedHungerSeconds: Int,
    ): List<ComputedBeerBuff> {
        val result = mutableListOf<ComputedBeerBuff>()
        for (buff in buffs) {
            if (buff.baseDurationSeconds <= 0) continue
            val scaledSeconds =
                (buff.baseDurationSeconds * durationMultiplier(rank)).roundToInt().coerceAtLeast(1)
            val amplifier = (buff.baseAmplifier + amplifierBonus(rank)).coerceAtMost(buff.maxAmplifier)
            result.add(
                ComputedBeerBuff(
                    effectKey = buff.effectKey,
                    durationTicks = scaledSeconds * TICKS_PER_SECOND,
                    amplifier = amplifier,
                ),
            )
        }

        val highAbvNauseaSeconds =
            if (abv >= highAbvThreshold && highAbvNauseaMaxSeconds > 0) {
                val base = highAbvNauseaBaseSeconds.coerceAtLeast(0)
                val max = highAbvNauseaMaxSeconds.coerceAtLeast(base)
                (base + (abv - highAbvThreshold).toInt()).coerceIn(base, max)
            } else {
                0
            }
        val overBrewNausea = if (overBrewed) overBrewedNauseaSeconds.coerceAtLeast(0) else 0
        val mergedNauseaSeconds = maxOf(highAbvNauseaSeconds, overBrewNausea)
        if (mergedNauseaSeconds > 0) {
            result.add(
                ComputedBeerBuff(
                    effectKey = "nausea",
                    durationTicks = mergedNauseaSeconds * TICKS_PER_SECOND,
                    amplifier = 0,
                ),
            )
        }

        if (overBrewed && overBrewedHungerSeconds > 0) {
            result.add(
                ComputedBeerBuff(
                    effectKey = "hunger",
                    durationTicks = overBrewedHungerSeconds * TICKS_PER_SECOND,
                    amplifier = 0,
                ),
            )
        }
        return result
    }
}
