package com.ququla89.ququlaworld.seed

import com.ququla89.ququlaworld.seed.config.WorldSeedConfig
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorldSeedConfigTest {
    @Test
    fun `empty yaml falls back to defaults and clamps invalid values`() {
        val yaml = YamlConfiguration()
        yaml.set("sieving.max-batch-seeds", 99_999)
        yaml.set("rank-weights.common", 0.0)
        yaml.set("rank-weights.fine", 0.0)
        yaml.set("rank-weights.prime", 0.0)
        yaml.set("rank-weights.exquisite", 0.0)

        val config = WorldSeedConfig.from(yaml, Logger.getAnonymousLogger())
        assertEquals(2_304, config.maxBatchSeeds)
        assertTrue(config.rankWeights.total > 0.0)
        assertEquals(6, config.seedList.size)
        assertTrue(config.seeds.containsKey(Material.TORCHFLOWER_SEEDS))
        assertTrue(config.seeds.containsKey(Material.PITCHER_POD))
    }

    @Test
    fun `skips invalid materials and parses custom seed definition`() {
        val yaml = YamlConfiguration()
        yaml.set("seeds.INVALID_SEED.base-gold", 10L)
        yaml.set("seeds.WHEAT_SEEDS.id", "custom_wheat")
        yaml.set("seeds.WHEAT_SEEDS.display-name", "黄金小麦の種")
        yaml.set("seeds.WHEAT_SEEDS.base-gold", 25L)
        yaml.set("seeds.WHEAT_SEEDS.select-chance", 2.0)
        yaml.set("seeds.WHEAT_SEEDS.bone-meal-chance", -1.0)

        val config = WorldSeedConfig.from(yaml, Logger.getAnonymousLogger())
        assertEquals(setOf(Material.WHEAT_SEEDS), config.seeds.keys)
        val seed = config.getSeed(Material.WHEAT_SEEDS)!!
        assertEquals("custom_wheat", seed.id)
        assertEquals(1.0, seed.selectChance)
        assertEquals(0.0, seed.boneMealChance)
    }
}
