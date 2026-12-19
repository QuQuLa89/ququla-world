package com.ququla89.ququlaworld.meat

import com.ququla89.ququlaworld.meat.config.WoodDefinition
import com.ququla89.ququlaworld.meat.service.CampfireKind
import com.ququla89.ququlaworld.meat.service.SmokeRank
import com.ququla89.ququlaworld.meat.service.SmokingCalculator
import org.bukkit.Material
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SmokingCalculatorTest {
    private val oak = WoodDefinition(Material.OAK_LOG, "オーク", 65.0, 65.0)
    private val cherry = WoodDefinition(Material.CHERRY_LOG, "サクラ", 85.0, 65.0)
    private val crimson = WoodDefinition(Material.CRIMSON_STEM, "真紅の幹", 76.0, 84.0)
    private val warped = WoodDefinition(Material.WARPED_STEM, "歪んだ幹", 84.0, 76.0)

    @Test
    fun `soul campfire boosts umami and normal campfire boosts aroma`() {
        val normal = SmokingCalculator.calculate(mapOf(oak to 5), totalMeatCount = 2, CampfireKind.NORMAL)
        val soul = SmokingCalculator.calculate(mapOf(oak to 5), totalMeatCount = 2, CampfireKind.SOUL)

        assertTrue(normal.aroma > soul.aroma)
        assertTrue(soul.umami > normal.umami)
        assertFalse(normal.overSmoked)
    }

    @Test
    fun `multi-wood blend reaches exquisite rank while excessive wood causes over-smoking`() {
        val exquisite =
            SmokingCalculator.calculate(
                woodCounts = mapOf(cherry to 2, crimson to 2, warped to 1),
                totalMeatCount = 2,
                campfireKind = CampfireKind.SOUL,
            )
        assertEquals(SmokeRank.EXQUISITE, exquisite.rank)
        assertTrue(exquisite.score >= 88.0)
        assertFalse(exquisite.overSmoked)

        val over =
            SmokingCalculator.calculate(
                woodCounts = mapOf(oak to 20),
                totalMeatCount = 1,
                campfireKind = CampfireKind.NORMAL,
            )
        assertTrue(over.overSmoked)
        assertTrue(over.score < 50.0)
        assertEquals(SmokeRank.COMMON, over.rank)
    }

    @Test
    fun `rank boundaries and delivery point math match single vs stack`() {
        assertEquals(SmokeRank.COMMON, SmokeRank.fromScore(49.9))
        assertEquals(SmokeRank.FINE, SmokeRank.fromScore(50.0))
        assertEquals(SmokeRank.FINE, SmokeRank.fromScore(69.9))
        assertEquals(SmokeRank.PRIME, SmokeRank.fromScore(70.0))
        assertEquals(SmokeRank.PRIME, SmokeRank.fromScore(87.9))
        assertEquals(SmokeRank.EXQUISITE, SmokeRank.fromScore(88.0))

        val single = SmokingCalculator.calculateDeliveryPoints(15L, SmokeRank.FINE, 1)
        val stack = SmokingCalculator.calculateDeliveryPoints(15L, SmokeRank.FINE, 10)
        assertEquals(23L, single)
        assertEquals(single * 10L, stack)
    }

    @Test
    fun `buildFingerprint is deterministic regardless of map insertion order`() {
        val f1 =
            SmokingCalculator.buildFingerprint(
                meatCounts = linkedMapOf(Material.BEEF to 2, Material.PORKCHOP to 3),
                woodCounts = linkedMapOf(Material.OAK_LOG to 4, Material.CHERRY_LOG to 1),
                campfireKind = CampfireKind.NORMAL,
            )
        val f2 =
            SmokingCalculator.buildFingerprint(
                meatCounts = linkedMapOf(Material.PORKCHOP to 3, Material.BEEF to 2),
                woodCounts = linkedMapOf(Material.CHERRY_LOG to 1, Material.OAK_LOG to 4),
                campfireKind = CampfireKind.NORMAL,
            )
        assertEquals(f1, f2)
    }
}
