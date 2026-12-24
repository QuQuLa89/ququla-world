package com.ququla89.ququlaworld.stew

import com.ququla89.ququlaworld.stew.config.StewBuffDefinition
import com.ququla89.ququlaworld.stew.service.ComputedStewBuff
import com.ququla89.ququlaworld.stew.service.StewBuffCalculator
import com.ququla89.ququlaworld.stew.service.StewRank
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StewBuffCalculatorTest {
    @Test
    fun `scales multiple buffs and respects maxAmplifier`() {
        val buffs =
            listOf(
                StewBuffDefinition("resistance", baseDurationSeconds = 60, baseAmplifier = 0, maxAmplifier = 1),
                StewBuffDefinition("fire_resistance", baseDurationSeconds = 90, baseAmplifier = 0, maxAmplifier = 0),
            )

        val common = StewBuffCalculator.compute(buffs, StewRank.COMMON, overStuffed = false, 10, 8)
        val prime = StewBuffCalculator.compute(buffs, StewRank.PRIME, overStuffed = false, 10, 8)
        val exquisite = StewBuffCalculator.compute(buffs, StewRank.EXQUISITE, overStuffed = false, 10, 8)

        assertEquals(60 * 20, common[0].durationTicks)
        assertEquals(0, common[0].amplifier)
        assertEquals(102 * 20, prime[0].durationTicks)
        assertEquals(1, prime[0].amplifier)
        assertEquals(132 * 20, exquisite[0].durationTicks)
        assertEquals(1, exquisite[0].amplifier)
        assertEquals(0, exquisite[1].amplifier)
        assertEquals(198 * 20, exquisite[1].durationTicks)
    }

    @Test
    fun `adds hunger and slowness only when overStuffed`() {
        val buffs = listOf(StewBuffDefinition("speed", baseDurationSeconds = 75, baseAmplifier = 0, maxAmplifier = 1))

        val normal = StewBuffCalculator.compute(buffs, StewRank.FINE, overStuffed = false, 10, 8)
        assertTrue(normal.none { it.effectKey == "hunger" || it.effectKey == "slowness" })

        val over = StewBuffCalculator.compute(buffs, StewRank.FINE, overStuffed = true, 10, 8)
        assertEquals(3, over.size)
        assertEquals(ComputedStewBuff("hunger", 10 * 20, 0), over[1])
        assertEquals(ComputedStewBuff("slowness", 8 * 20, 0), over[2])
    }
}
