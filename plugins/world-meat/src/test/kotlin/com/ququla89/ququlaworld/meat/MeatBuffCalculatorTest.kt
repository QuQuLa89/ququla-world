package com.ququla89.ququlaworld.meat

import com.ququla89.ququlaworld.meat.config.MeatBuffDefinition
import com.ququla89.ququlaworld.meat.service.ComputedMeatBuff
import com.ququla89.ququlaworld.meat.service.MeatBuffCalculator
import com.ququla89.ququlaworld.meat.service.SmokeRank
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MeatBuffCalculatorTest {
    @Test
    fun `scales duration and amplifier across all smoke ranks`() {
        val buff = MeatBuffDefinition("strength", baseDurationSeconds = 60, baseAmplifier = 0, maxAmplifier = 1)

        val common = MeatBuffCalculator.compute(buff, SmokeRank.COMMON, overSmoked = false, 10)
        val fine = MeatBuffCalculator.compute(buff, SmokeRank.FINE, overSmoked = false, 10)
        val prime = MeatBuffCalculator.compute(buff, SmokeRank.PRIME, overSmoked = false, 10)
        val exquisite = MeatBuffCalculator.compute(buff, SmokeRank.EXQUISITE, overSmoked = false, 10)

        assertEquals(listOf(ComputedMeatBuff("strength", 60 * 20, 0)), common)
        assertEquals(listOf(ComputedMeatBuff("strength", 81 * 20, 0)), fine)
        assertEquals(listOf(ComputedMeatBuff("strength", 102 * 20, 1)), prime)
        assertEquals(listOf(ComputedMeatBuff("strength", 132 * 20, 1)), exquisite)
    }

    @Test
    fun `clamps amplifier at maxAmplifier and applies hunger when overSmoked`() {
        val buff = MeatBuffDefinition("water_breathing", baseDurationSeconds = 90, baseAmplifier = 0, maxAmplifier = 0)

        val result = MeatBuffCalculator.compute(buff, SmokeRank.EXQUISITE, overSmoked = true, 10)
        assertEquals(2, result.size)
        assertEquals(ComputedMeatBuff("water_breathing", 198 * 20, 0), result[0])
        assertEquals(ComputedMeatBuff("hunger", 10 * 20, 0), result[1])

        val noPenalty = MeatBuffCalculator.compute(buff, SmokeRank.COMMON, overSmoked = false, 10)
        assertTrue(noPenalty.none { it.effectKey == "hunger" })
    }
}
