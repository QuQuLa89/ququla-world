package com.ququla89.ququlaworld.meat.service

import com.ququla89.ququlaworld.meat.config.MeatBuffDefinition
import com.ququla89.ququlaworld.meat.service.SmokeRank.COMMON
import com.ququla89.ququlaworld.meat.service.SmokeRank.EXQUISITE
import com.ququla89.ququlaworld.meat.service.SmokeRank.FINE
import com.ququla89.ququlaworld.meat.service.SmokeRank.PRIME
import kotlin.math.roundToInt

data class ComputedMeatBuff(val effectKey: String, val durationTicks: Int, val amplifier: Int)

object MeatBuffCalculator {
    private const val TICKS_PER_SECOND = 20

    fun durationMultiplier(rank: SmokeRank): Double = when (rank) {
        COMMON -> 1.0
        FINE -> 1.35
        PRIME -> 1.7
        EXQUISITE -> 2.2
    }

    fun amplifierBonus(rank: SmokeRank): Int = when (rank) {
        COMMON, FINE -> 0
        PRIME, EXQUISITE -> 1
    }

    fun compute(
        buff: MeatBuffDefinition?,
        rank: SmokeRank,
        overSmoked: Boolean,
        overSmokedHungerSeconds: Int,
    ): List<ComputedMeatBuff> {
        val result = mutableListOf<ComputedMeatBuff>()
        if (buff != null && buff.baseDurationSeconds > 0) {
            val scaledSeconds =
                (buff.baseDurationSeconds * durationMultiplier(rank)).roundToInt().coerceAtLeast(1)
            val amplifier = (buff.baseAmplifier + amplifierBonus(rank)).coerceAtMost(buff.maxAmplifier)
            result.add(
                ComputedMeatBuff(
                    effectKey = buff.effectKey,
                    durationTicks = scaledSeconds * TICKS_PER_SECOND,
                    amplifier = amplifier,
                ),
            )
        }
        if (overSmoked && overSmokedHungerSeconds > 0) {
            result.add(
                ComputedMeatBuff(
                    effectKey = "hunger",
                    durationTicks = overSmokedHungerSeconds * TICKS_PER_SECOND,
                    amplifier = 0,
                ),
            )
        }
        return result
    }
}
