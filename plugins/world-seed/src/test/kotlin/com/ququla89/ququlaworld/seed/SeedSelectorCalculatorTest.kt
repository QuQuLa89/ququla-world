package com.ququla89.ququlaworld.seed

import com.ququla89.ququlaworld.seed.config.SeedDefinition
import com.ququla89.ququlaworld.seed.config.SeedRankWeights
import com.ququla89.ququlaworld.seed.service.SeedRank
import com.ququla89.ququlaworld.seed.service.SeedSelectorCalculator
import org.bukkit.Material
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SeedSelectorCalculatorTest {
    private val weights = SeedRankWeights(common = 55.0, fine = 28.0, prime = 13.0, exquisite = 4.0)

    @Test
    fun `rollRank maps normalized roll to all four rank buckets`() {
        assertEquals(SeedRank.COMMON, SeedSelectorCalculator.rollRank(weights, 0.0))
        assertEquals(SeedRank.COMMON, SeedSelectorCalculator.rollRank(weights, 0.54))
        assertEquals(SeedRank.FINE, SeedSelectorCalculator.rollRank(weights, 0.55))
        assertEquals(SeedRank.FINE, SeedSelectorCalculator.rollRank(weights, 0.82))
        assertEquals(SeedRank.PRIME, SeedSelectorCalculator.rollRank(weights, 0.83))
        assertEquals(SeedRank.PRIME, SeedSelectorCalculator.rollRank(weights, 0.95))
        assertEquals(SeedRank.EXQUISITE, SeedSelectorCalculator.rollRank(weights, 0.96))
        assertEquals(SeedRank.EXQUISITE, SeedSelectorCalculator.rollRank(weights, 0.999))
    }

    @Test
    fun `sieveBatch respects guaranteed hit and bone meal only on misses`() {
        val alwaysHit =
            SeedDefinition(Material.WHEAT_SEEDS, "w", "厳選・小麦", 20L, selectChance = 1.0, boneMealChance = 1.0, hint = "")
        val hitResult = SeedSelectorCalculator.sieveBatch(alwaysHit, 20, weights, Random(42))
        assertEquals(20, hitResult.totalSelected)
        assertEquals(0, hitResult.boneMealCount)

        val alwaysMiss =
            SeedDefinition(Material.WHEAT_SEEDS, "w", "厳選・小麦", 20L, selectChance = 0.0, boneMealChance = 1.0, hint = "")
        val missResult = SeedSelectorCalculator.sieveBatch(alwaysMiss, 15, weights, Random(42))
        assertEquals(0, missResult.totalSelected)
        assertEquals(15, missResult.boneMealCount)

        val zeroInput = SeedSelectorCalculator.sieveBatch(alwaysHit, 0, weights, Random(42))
        assertEquals(0, zeroInput.totalSelected)
        assertEquals(0, zeroInput.boneMealCount)
    }

    @Test
    fun `calculateUnitGold applies rank multipliers`() {
        assertEquals(20L, SeedSelectorCalculator.calculateUnitGold(20L, SeedRank.COMMON))
        assertEquals(30L, SeedSelectorCalculator.calculateUnitGold(20L, SeedRank.FINE))
        assertEquals(50L, SeedSelectorCalculator.calculateUnitGold(20L, SeedRank.PRIME))
        assertEquals(80L, SeedSelectorCalculator.calculateUnitGold(20L, SeedRank.EXQUISITE))
        assertTrue(SeedSelectorCalculator.calculateUnitGold(1L, SeedRank.COMMON) >= 1L)
    }
}
