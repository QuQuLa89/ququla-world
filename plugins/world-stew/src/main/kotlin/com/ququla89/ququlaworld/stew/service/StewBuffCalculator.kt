package com.ququla89.ququlaworld.stew.service

import com.ququla89.ququlaworld.stew.config.StewBuffDefinition
import com.ququla89.ququlaworld.stew.service.StewRank.COMMON
import com.ququla89.ququlaworld.stew.service.StewRank.EXQUISITE
import com.ququla89.ququlaworld.stew.service.StewRank.FINE
import com.ququla89.ququlaworld.stew.service.StewRank.PRIME
import kotlin.math.roundToInt

data class ComputedStewBuff(val effectKey: String, val durationTicks: Int, val amplifier: Int)

object StewBuffCalculator {
    private const val TICKS_PER_SECOND = 20

    fun durationMultiplier(rank: StewRank): Double = when (rank) {
        COMMON -> 1.0
        FINE -> 1.35
        PRIME -> 1.7
        EXQUISITE -> 2.2
    }

    fun amplifierBonus(rank: StewRank): Int = when (rank) {
        COMMON, FINE -> 0
        PRIME, EXQUISITE -> 1
    }

    fun compute(
        buffs: List<StewBuffDefinition>,
        rank: StewRank,
        overStuffed: Boolean,
        overStuffedHungerSeconds: Int,
        overStuffedSlownessSeconds: Int,
    ): List<ComputedStewBuff> {
        val result = mutableListOf<ComputedStewBuff>()
        for (buff in buffs) {
            if (buff.baseDurationSeconds <= 0) continue
            val scaledSeconds =
                (buff.baseDurationSeconds * durationMultiplier(rank)).roundToInt().coerceAtLeast(1)
            val amplifier = (buff.baseAmplifier + amplifierBonus(rank)).coerceAtMost(buff.maxAmplifier)
            result.add(
                ComputedStewBuff(
                    effectKey = buff.effectKey,
                    durationTicks = scaledSeconds * TICKS_PER_SECOND,
                    amplifier = amplifier,
                ),
            )
        }
        if (overStuffed) {
            if (overStuffedHungerSeconds > 0) {
                result.add(
                    ComputedStewBuff(
                        effectKey = "hunger",
                        durationTicks = overStuffedHungerSeconds * TICKS_PER_SECOND,
                        amplifier = 0,
                    ),
                )
            }
            if (overStuffedSlownessSeconds > 0) {
                result.add(
                    ComputedStewBuff(
                        effectKey = "slowness",
                        durationTicks = overStuffedSlownessSeconds * TICKS_PER_SECOND,
                        amplifier = 0,
                    ),
                )
            }
        }
        return result
    }
}
