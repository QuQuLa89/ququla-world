package com.ququla89.ququlaworld.mdch

import com.ququla89.ququlaworld.mdch.config.MdchMode
import com.ququla89.ququlaworld.mdch.config.WorldMdchConfig
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldMdchConfigTest {
    private val logger = Logger.getLogger("WorldMdchConfigTest")

    @Test
    fun `defaults include poplar 3-color leaves, copper tools, and expected materials`() {
        val defaults = WorldMdchConfig.defaults()
        assertTrue(defaults.preserveToolDurability)
        assertEquals(64, defaults.mineMaxBlocks)
        assertEquals(128, defaults.cutMaxLogs)
        assertEquals(5, defaults.cropHarvestRadius)
        assertEquals(1, defaults.cropHarvestVerticalRadius)
        assertEquals(12, defaults.cutLogs.size)

        assertTrue(Material.COPPER_PICKAXE in WorldMdchConfig.PICKAXES)
        assertTrue(Material.COPPER_SHOVEL in WorldMdchConfig.SHOVELS)
        assertTrue(Material.COPPER_AXE in WorldMdchConfig.AXES)

        assertEquals(
            setOf(Material.ORANGE_POPLAR_LEAVES, Material.RED_POPLAR_LEAVES, Material.YELLOW_POPLAR_LEAVES),
            WorldMdchConfig.leavesForLog(Material.POPLAR_LOG),
        )
        assertEquals(
            setOf(Material.OAK_LEAVES, Material.AZALEA_LEAVES, Material.FLOWERING_AZALEA_LEAVES),
            WorldMdchConfig.leavesForLog(Material.OAK_LOG),
        )
        assertEquals(Material.NETHER_WART_BLOCK, WorldMdchConfig.netherWartForStem(Material.CRIMSON_STEM))
        assertEquals(Material.WARPED_WART_BLOCK, WorldMdchConfig.netherWartForStem(Material.WARPED_STEM))
        assertEquals("IRON_ORE", WorldMdchConfig.oreGroupKey(Material.DEEPSLATE_IRON_ORE))
        assertEquals(Material.POTATO, WorldMdchConfig.seedForCrop(Material.POTATOES))
        assertNull(WorldMdchConfig.seedForCrop(Material.POISONOUS_POTATO))
        assertEquals(Material.WHEAT, WorldMdchConfig.cropForSeed(Material.WHEAT_SEEDS))
        assertEquals(Material.CARROTS, WorldMdchConfig.cropForSeed(Material.CARROT))
        assertEquals(Material.POTATOES, WorldMdchConfig.cropForSeed(Material.POTATO))
        assertEquals(Material.BEETROOTS, WorldMdchConfig.cropForSeed(Material.BEETROOT_SEEDS))
        assertEquals(Material.NETHER_WART, WorldMdchConfig.cropForSeed(Material.NETHER_WART))
        assertNull(WorldMdchConfig.cropForSeed(Material.BONE_MEAL))
        assertEquals(Material.FARMLAND, WorldMdchConfig.soilForCrop(Material.WHEAT))
        assertEquals(Material.SOUL_SAND, WorldMdchConfig.soilForCrop(Material.NETHER_WART))
        assertNull(WorldMdchConfig.soilForCrop(Material.DIRT))
        assertTrue(WorldMdchConfig.isBoneMealableCrop(Material.WHEAT))
        assertFalse(WorldMdchConfig.isBoneMealableCrop(Material.NETHER_WART))
        assertFalse(WorldMdchConfig.isBoneMealableCrop(Material.DIRT))
        assertEquals(MdchMode.CUT, MdchMode.fromKey("CUT"))
    }

    @Test
    fun `from parses custom values and falls back on out-of-range or invalid entries`() {
        val yaml =
            YamlConfiguration().apply {
                loadFromString(
                    """
                    durability:
                      preserve-tool: false
                    mine:
                      max-blocks: 9999
                      blocks:
                        - INVALID_BLOCK
                        - DIAMOND_ORE
                    dig:
                      max-blocks: 32
                      blocks:
                        - NOT_A_MATERIAL
                    crop:
                      harvest-radius: 3
                      harvest-vertical-radius: 0
                      crops:
                        - WHEAT
                        - DIRT
                    """.trimIndent(),
                )
            }

        val parsed = WorldMdchConfig.from(yaml, logger) { !it.name.contains("INVALID") }
        assertEquals(false, parsed.preserveToolDurability)
        assertEquals(WorldMdchConfig.DEFAULT_MINE_MAX_BLOCKS, parsed.mineMaxBlocks)
        assertEquals(setOf(Material.DIAMOND_ORE), parsed.mineBlocks)
        assertEquals(32, parsed.digMaxBlocks)
        assertEquals(WorldMdchConfig.defaultDigBlocks(), parsed.digBlocks)
        assertEquals(3, parsed.cropHarvestRadius)
        assertEquals(0, parsed.cropHarvestVerticalRadius)
        assertEquals(setOf(Material.WHEAT), parsed.cropBlocks)
    }
}
