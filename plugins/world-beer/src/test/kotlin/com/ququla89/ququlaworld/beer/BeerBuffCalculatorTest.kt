package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.config.BeerBuffDefinition
import com.ququla89.ququlaworld.beer.service.BeerBuffCalculator
import com.ququla89.ququlaworld.beer.service.BeerRank
import com.ququla89.ququlaworld.beer.service.ComputedBeerBuff
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BeerBuffCalculatorTest {
    private val sampleBuffs =
        listOf(
            BeerBuffDefinition("strength", baseDurationSeconds = 60, baseAmplifier = 0, maxAmplifier = 1),
            BeerBuffDefinition("fire_resistance", baseDurationSeconds = 60, baseAmplifier = 0, maxAmplifier = 0),
        )

    @Test
    fun `scales duration and amplifier across beer ranks`() {
        val common = compute(BeerRank.COMMON, abv = 10.0, overBrewed = false)
        val fine = compute(BeerRank.FINE, abv = 10.0, overBrewed = false)
        val prime = compute(BeerRank.PRIME, abv = 10.0, overBrewed = false)
        val exquisite = compute(BeerRank.EXQUISITE, abv = 10.0, overBrewed = false)

        assertEquals(ComputedBeerBuff("strength", 60 * 20, 0), common[0])
        assertEquals(ComputedBeerBuff("strength", 81 * 20, 0), fine[0])
        assertEquals(ComputedBeerBuff("strength", 102 * 20, 1), prime[0])
        assertEquals(ComputedBeerBuff("strength", 132 * 20, 1), exquisite[0])
        assertEquals(0, exquisite[1].amplifier)
    }

    @Test
    fun `applies high abv nausea at threshold and clamps at max`() {
        val below = compute(BeerRank.COMMON, abv = 13.9, overBrewed = false)
        assertTrue(below.none { it.effectKey == "nausea" })

        val atThreshold = compute(BeerRank.COMMON, abv = 14.0, overBrewed = false)
        assertEquals(ComputedBeerBuff("nausea", 6 * 20, 0), atThreshold.first { it.effectKey == "nausea" })

        val high = compute(BeerRank.COMMON, abv = 16.5, overBrewed = false)
        assertEquals(ComputedBeerBuff("nausea", 8 * 20, 0), high.first { it.effectKey == "nausea" })

        val clamped = compute(BeerRank.COMMON, abv = 25.0, overBrewed = false)
        assertEquals(ComputedBeerBuff("nausea", 12 * 20, 0), clamped.first { it.effectKey == "nausea" })
    }

    @Test
    fun `merges nausea duration when both high abv and overBrewed occur`() {
        val overLowAbv = compute(BeerRank.COMMON, abv = 10.0, overBrewed = true)
        assertEquals(ComputedBeerBuff("nausea", 8 * 20, 0), overLowAbv.first { it.effectKey == "nausea" })
        assertEquals(ComputedBeerBuff("hunger", 8 * 20, 0), overLowAbv.first { it.effectKey == "hunger" })

        val overExtremeAbv = compute(BeerRank.COMMON, abv = 20.0, overBrewed = true)
        assertEquals(1, overExtremeAbv.count { it.effectKey == "nausea" })
        assertEquals(ComputedBeerBuff("nausea", 12 * 20, 0), overExtremeAbv.first { it.effectKey == "nausea" })
        assertEquals(ComputedBeerBuff("hunger", 8 * 20, 0), overExtremeAbv.first { it.effectKey == "hunger" })
    }

    private fun compute(rank: BeerRank, abv: Double, overBrewed: Boolean): List<ComputedBeerBuff> =
        BeerBuffCalculator.compute(
            buffs = sampleBuffs,
            rank = rank,
            abv = abv,
            overBrewed = overBrewed,
            highAbvThreshold = 14.0,
            highAbvNauseaBaseSeconds = 6,
            highAbvNauseaMaxSeconds = 12,
            overBrewedNauseaSeconds = 8,
            overBrewedHungerSeconds = 8,
        )
}
