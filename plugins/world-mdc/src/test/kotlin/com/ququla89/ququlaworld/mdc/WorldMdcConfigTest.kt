package com.ququla89.ququlaworld.mdc

import com.ququla89.ququlaworld.mdc.config.MdcMode
import com.ququla89.ququlaworld.mdc.config.WorldMdcConfig
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldMdcConfigTest {
    private val logger = Logger.getLogger("WorldMdcConfigTest")

    @Test
    fun `defaults include poplar 3-color leaves, copper tools, and expected materials`() {
        val defaults = WorldMdcConfig.defaults()
        assertTrue(defaults.preserveToolDurability)
        assertEquals(64, defaults.mineMaxBlocks)
        assertEquals(128, defaults.cutMaxLogs)
        assertEquals(5, defaults.cropHarvestRadius)
        assertEquals(1, defaults.cropHarvestVerticalRadius)
        assertEquals(12, defaults.cutLogs.size)

        assertTrue(Material.COPPER_PICKAXE in WorldMdcConfig.PICKAXES)
        assertTrue(Material.COPPER_SHOVEL in WorldMdcConfig.SHOVELS)
        assertTrue(Material.COPPER_AXE in WorldMdcConfig.AXES)

        assertEquals(
            setOf(Material.ORANGE_POPLAR_LEAVES, Material.RED_POPLAR_LEAVES, Material.YELLOW_POPLAR_LEAVES),
            WorldMdcConfig.leavesForLog(Material.POPLAR_LOG),
        )
        assertEquals(
            setOf(Material.OAK_LEAVES, Material.AZALEA_LEAVES, Material.FLOWERING_AZALEA_LEAVES),
            WorldMdcConfig.leavesForLog(Material.OAK_LOG),
        )
        assertEquals(Material.NETHER_WART_BLOCK, WorldMdcConfig.netherWartForStem(Material.CRIMSON_STEM))
        assertEquals(Material.WARPED_WART_BLOCK, WorldMdcConfig.netherWartForStem(Material.WARPED_STEM))
        assertEquals("IRON_ORE", WorldMdcConfig.oreGroupKey(Material.DEEPSLATE_IRON_ORE))
        assertEquals(Material.POTATO, WorldMdcConfig.seedForCrop(Material.POTATOES))
        assertNull(WorldMdcConfig.seedForCrop(Material.POISONOUS_POTATO))
        assertEquals(MdcMode.CUT, MdcMode.fromKey("CUT"))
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

        val parsed = WorldMdcConfig.from(yaml, logger) { !it.name.contains("INVALID") }
        assertEquals(false, parsed.preserveToolDurability)
        assertEquals(WorldMdcConfig.DEFAULT_MINE_MAX_BLOCKS, parsed.mineMaxBlocks)
        assertEquals(setOf(Material.DIAMOND_ORE), parsed.mineBlocks)
        assertEquals(32, parsed.digMaxBlocks)
        assertEquals(WorldMdcConfig.defaultDigBlocks(), parsed.digBlocks)
        assertEquals(3, parsed.cropHarvestRadius)
        assertEquals(0, parsed.cropHarvestVerticalRadius)
        assertEquals(setOf(Material.WHEAT), parsed.cropBlocks)
    }
}
