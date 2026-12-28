package com.ququla89.ququlaworld.mdch

import com.ququla89.ququlaworld.mdch.config.WorldMdchConfig
import com.ququla89.ququlaworld.mdch.service.BlockPos
import com.ququla89.ququlaworld.mdch.service.CropDropPlanner
import com.ququla89.ququlaworld.mdch.service.DropEntry
import com.ququla89.ququlaworld.mdch.service.ToolDurabilityGuard
import com.ququla89.ququlaworld.mdch.service.VeinSearch
import org.bukkit.Material
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VeinSearchTest {
    @Test
    fun `mineAll connects diagonally, merges deepslate variants, excludes origin, and caps count`() {
        val origin = BlockPos(0, 0, 0)
        val ores =
            mapOf(
                origin to Material.IRON_ORE,
                BlockPos(1, 1, 0) to Material.DEEPSLATE_IRON_ORE,
                BlockPos(2, 2, 1) to Material.IRON_ORE,
                BlockPos(3, 2, 1) to Material.GOLD_ORE,
            )

        val result =
            VeinSearch.findConnectedBlocks(
                origin = origin,
                maxCount = 64,
                offsets = VeinSearch.NEIGHBORS_26,
            ) { pos ->
                val type = ores[pos] ?: return@findConnectedBlocks false
                WorldMdchConfig.oreGroupKey(type) == WorldMdchConfig.oreGroupKey(Material.IRON_ORE)
            }

        assertEquals(setOf(BlockPos(1, 1, 0), BlockPos(2, 2, 1)), result.toSet())
        assertFalse(origin in result)

        val capped =
            VeinSearch.findConnectedBlocks(
                origin = origin,
                maxCount = 1,
                offsets = VeinSearch.NEIGHBORS_26,
            ) { pos ->
                val type = ores[pos] ?: return@findConnectedBlocks false
                WorldMdchConfig.oreGroupKey(type) == "IRON_ORE"
            }
        assertEquals(1, capped.size)
    }

    @Test
    fun `digAll uses 6 neighbors and sorts top down`() {
        val origin = BlockPos(0, 10, 0)
        val clay =
            setOf(
                origin,
                BlockPos(0, 11, 0),
                BlockPos(0, 12, 0),
                BlockPos(1, 10, 0),
                BlockPos(1, 11, 1), // 斜めのみ（6近傍では非接続）
            )

        val found =
            VeinSearch.findConnectedBlocks(
                origin = origin,
                maxCount = 64,
                offsets = VeinSearch.NEIGHBORS_6,
            ) { it in clay }

        assertEquals(setOf(BlockPos(0, 11, 0), BlockPos(0, 12, 0), BlockPos(1, 10, 0)), found.toSet())
        assertFalse(BlockPos(1, 11, 1) in found)

        val sorted = VeinSearch.sortDigOrder(found)
        assertEquals(12, sorted.first().y)
        assertEquals(10, sorted.last().y)
    }

    @Test
    fun `cutAll only climbs upward or level and natural leaf BFS respects distance and cap`() {
        val origin = BlockPos(0, 64, 0)
        val logs =
            setOf(
                origin,
                BlockPos(0, 63, 0), // 下方向（壊さない）
                BlockPos(0, 65, 0),
                BlockPos(1, 66, 0), // 斜め枝
                BlockPos(1, 67, 0),
            )

        val foundLogs =
            VeinSearch.findConnectedBlocks(
                origin = origin,
                maxCount = 128,
                offsets = VeinSearch.NEIGHBORS_26_UP_OR_LEVEL,
            ) { it in logs }

        assertEquals(setOf(BlockPos(0, 65, 0), BlockPos(1, 66, 0), BlockPos(1, 67, 0)), foundLogs.toSet())
        assertFalse(BlockPos(0, 63, 0) in foundLogs)

        val leaves =
            setOf(
                BlockPos(1, 65, 0),
                BlockPos(2, 65, 0),
                BlockPos(3, 65, 0),
                BlockPos(4, 65, 0),
                BlockPos(5, 65, 0), // 原木から距離 5（radius=4 で除外）
            )

        val foundLeaves =
            VeinSearch.findNaturalLeaves(
                logOrigins = listOf(BlockPos(0, 65, 0)),
                maxLeaves = 256,
                maxDistance = 4,
            ) { it in leaves }
        assertEquals(4, foundLeaves.size)
        assertFalse(BlockPos(5, 65, 0) in foundLeaves)

        val cappedLeaves =
            VeinSearch.findNaturalLeaves(
                logOrigins = listOf(BlockPos(0, 65, 0)),
                maxLeaves = 2,
                maxDistance = 4,
            ) { it in leaves }
        assertEquals(2, cappedLeaves.size)
    }

    @Test
    fun `findHarvestableCrops scans 11x11 area with vertical tolerance across mixed crops`() {
        val origin = BlockPos(10, 64, 10)
        val mature =
            setOf(
                origin,
                BlockPos(5, 64, 5), // 端 (-5, 0, -5)
                BlockPos(15, 65, 15), // 端 (+5, +1, +5)
                BlockPos(10, 63, 12), // 段差 -1
                BlockPos(16, 64, 10), // 範囲外 (+6)
                BlockPos(10, 66, 10), // 段差 +2（範囲外）
            )

        val found =
            VeinSearch.findHarvestableCrops(
                origin = origin,
                horizontalRadius = 5,
                verticalRadius = 1,
            ) { it in mature }

        assertEquals(
            setOf(origin, BlockPos(5, 64, 5), BlockPos(15, 65, 15), BlockPos(10, 63, 12)),
            found.toSet(),
        )
    }

    @Test
    fun `crop drop planner handles drop seed, inventory fallback, missing seed, and poisonous potato`() {
        val wheatDrops = listOf(DropEntry(Material.WHEAT, 1), DropEntry(Material.WHEAT_SEEDS, 1))
        val wheatPlan = CropDropPlanner.planReplant(wheatDrops, Material.WHEAT_SEEDS, hasInventorySeed = false)
        assertTrue(wheatPlan.shouldReplant)
        assertFalse(wheatPlan.consumeFromInventory)
        assertEquals(listOf(DropEntry(Material.WHEAT, 1)), wheatPlan.remainingDrops)

        val potatoDropsOnlyPoison = listOf(DropEntry(Material.POISONOUS_POTATO, 1))
        val invFallback = CropDropPlanner.planReplant(potatoDropsOnlyPoison, Material.POTATO, hasInventorySeed = true)
        assertTrue(invFallback.shouldReplant)
        assertTrue(invFallback.consumeFromInventory)
        assertEquals(listOf(DropEntry(Material.POISONOUS_POTATO, 1)), invFallback.remainingDrops)

        val noSeed = CropDropPlanner.planReplant(potatoDropsOnlyPoison, Material.POTATO, hasInventorySeed = false)
        assertFalse(noSeed.shouldReplant)
        assertFalse(noSeed.consumeFromInventory)
        assertEquals(listOf(DropEntry(Material.POISONOUS_POTATO, 1)), noSeed.remainingDrops)

        val multiSeed = listOf(DropEntry(Material.CARROT, 3), DropEntry(Material.CARROT, 0))
        val carrotPlan = CropDropPlanner.planReplant(multiSeed, Material.CARROT, hasInventorySeed = false)
        assertTrue(carrotPlan.shouldReplant)
        assertEquals(listOf(DropEntry(Material.CARROT, 2)), carrotPlan.remainingDrops)
    }

    @Test
    fun `tool durability guard preserves last durability point`() {
        assertTrue(
            ToolDurabilityGuard.canBreakExtra(
                currentDamage = 7,
                maxDamage = 10,
                unbreakable = false,
                preserveTool = true,
            ),
        )
        assertFalse(
            ToolDurabilityGuard.canBreakExtra(
                currentDamage = 8,
                maxDamage = 10,
                unbreakable = false,
                preserveTool = true,
            ),
        )
        assertFalse(
            ToolDurabilityGuard.canBreakExtra(
                currentDamage = 9,
                maxDamage = 10,
                unbreakable = false,
                preserveTool = true,
            ),
        )
        assertTrue(
            ToolDurabilityGuard.canBreakExtra(
                currentDamage = 9,
                maxDamage = 10,
                unbreakable = true,
                preserveTool = true,
            ),
        )
        assertTrue(
            ToolDurabilityGuard.canBreakExtra(
                currentDamage = 9,
                maxDamage = 10,
                unbreakable = false,
                preserveTool = false,
            ),
        )
    }
}
