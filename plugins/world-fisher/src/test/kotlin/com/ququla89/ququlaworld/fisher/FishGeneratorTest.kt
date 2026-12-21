package com.ququla89.ququlaworld.fisher

import com.ququla89.ququlaworld.fisher.config.WorldFisherConfig
import com.ququla89.ququlaworld.fisher.service.AnomalyDirection
import com.ququla89.ququlaworld.fisher.service.AnomalyTier
import com.ququla89.ququlaworld.fisher.service.FishGenerator
import org.bukkit.configuration.file.YamlConfiguration
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.logging.Logger
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FishGeneratorTest {
    private fun defaultConfig(): WorldFisherConfig =
        WorldFisherConfig.from(YamlConfiguration(), Logger.getLogger("FishGenTest"))

    @Test
    fun `resource config yaml parses cleanly with 8 real species`() {
        val stream = javaClass.classLoader.getResourceAsStream("config.yml")
        assertNotNull(stream, "config.yml resource must exist on test classpath")
        val yaml = InputStreamReader(stream, StandardCharsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
        val parsed = WorldFisherConfig.from(yaml, Logger.getLogger("FishGenTest"))
        assertEquals(8, parsed.fishes.size)
        assertEquals(0.35, parsed.catchChance)
        assertEquals("マイワシ", parsed.fishes.getValue("iwashi").name)
        assertEquals("ピラルクー", parsed.fishes.getValue("pirarucu").name)
    }

    @Test
    fun `config loads 8 default real species and sanitizes invalid values`() {
        val defaults = defaultConfig()
        assertEquals(8, defaults.fishes.size)
        assertEquals(0.35, defaults.catchChance)
        assertEquals(
            setOf("iwashi", "maguro", "kumanomi", "tara", "ayu", "namazu", "pirarucu", "torafugu"),
            defaults.fishes.keys,
        )

        val badYaml = YamlConfiguration()
        badYaml.set("fishing.catch-chance", 2.5)
        badYaml.set("fishing.size-factor-min", -1.0)
        badYaml.set("fishing.size-factor-max", 0.5)
        badYaml.set("anomaly.odd-threshold", 0.0)
        badYaml.set("anomaly.legendary-threshold", 0.1)
        badYaml.set("fishes.bad.name", "壊れた魚")
        badYaml.set("fishes.bad.material", "NOT_A_MATERIAL")
        badYaml.set("fishes.good.name", "マダイ")
        badYaml.set("fishes.good.material", "COD")
        badYaml.set("fishes.good.base-size-cm", 40.0)
        badYaml.set("fishes.good.base-weight-kg", 1.5)
        badYaml.set("fishes.good.base-points", 20L)
        badYaml.set("fishes.good.weight", 10)

        val parsed = WorldFisherConfig.from(badYaml, Logger.getLogger("FishGenTest"))
        assertEquals(1.0, parsed.catchChance)
        assertEquals(0.05, parsed.sizeFactorMin)
        assertEquals(0.5, parsed.sizeFactorMax)
        assertEquals(listOf("good"), parsed.fishes.keys.toList())
    }

    @Test
    fun `candidatesForBiome filters by biome and always includes universal species`() {
        val config = defaultConfig()
        val jungleCandidates = FishGenerator.candidatesForBiome(config.fishes.values, "jungle").map { it.id }.toSet()
        assertTrue("pirarucu" in jungleCandidates)
        assertTrue("iwashi" in jungleCandidates)
        assertTrue("tara" !in jungleCandidates)

        val coldOceanCandidates = FishGenerator.candidatesForBiome(config.fishes.values, "cold_ocean").map {
            it.id
        }.toSet()
        assertTrue("tara" in coldOceanCandidates)
        assertTrue("iwashi" in coldOceanCandidates)
        assertTrue("pirarucu" !in coldOceanCandidates)
    }

    @Test
    fun `evaluateAnomaly detects normal light heavy and legendary odd fish`() {
        val config = defaultConfig()
        val maguro = config.fishes.getValue("maguro")

        val normal = FishGenerator.evaluateAnomaly(maguro, 200.0, 150.0, config)
        assertEquals(AnomalyTier.NORMAL, normal.tier)
        assertEquals(AnomalyDirection.BALANCED, normal.direction)

        // Huge size, tiny weight -> LIGHT odd / legendary
        val giantLight = FishGenerator.evaluateAnomaly(maguro, 500.0, 30.0, config)
        assertEquals(AnomalyTier.LEGENDARY_ODD, giantLight.tier)
        assertEquals(AnomalyDirection.LIGHT, giantLight.direction)

        // Tiny size, huge weight -> HEAVY legendary (|ln(0.25 / 2.0)| = 2.079 >= 1.8)
        val tinyHeavy = FishGenerator.evaluateAnomaly(maguro, 50.0, 300.0, config)
        assertEquals(AnomalyTier.LEGENDARY_ODD, tinyHeavy.tier)
        assertEquals(AnomalyDirection.HEAVY, tinyHeavy.direction)

        // Moderate discrepancy -> ODD
        val oddLight = FishGenerator.evaluateAnomaly(maguro, 320.0, 75.0, config)
        assertEquals(AnomalyTier.ODD, oddLight.tier)
        assertEquals(AnomalyDirection.LIGHT, oddLight.direction)
    }

    @Test
    fun `calculateDeliveryPoints scales with size and anomaly tier`() {
        val config = defaultConfig()
        val maguro = config.fishes.getValue("maguro")

        val normalPts = FishGenerator.calculateDeliveryPoints(maguro, 200.0, AnomalyTier.NORMAL, config)
        val oddPts = FishGenerator.calculateDeliveryPoints(maguro, 200.0, AnomalyTier.ODD, config)
        val legendaryPts = FishGenerator.calculateDeliveryPoints(maguro, 200.0, AnomalyTier.LEGENDARY_ODD, config)
        val hugePts = FishGenerator.calculateDeliveryPoints(maguro, 400.0, AnomalyTier.NORMAL, config)

        assertEquals(45L, normalPts)
        assertTrue(oddPts > normalPts)
        assertTrue(legendaryPts > oddPts)
        assertTrue(hugePts > normalPts)
    }

    @Test
    fun `generate produces valid bounded catches including anomalies across deterministic rolls`() {
        val config = defaultConfig()
        val rng = Random(12345)
        var sawOddOrBetter = false
        repeat(200) {
            val caught = FishGenerator.generate(config, "ocean", rng)
            assertTrue(caught.sizeCm >= 0.5)
            assertTrue(caught.weightKg >= 0.01)
            if (caught.anomalyTier != AnomalyTier.NORMAL) {
                sawOddOrBetter = true
            }
        }
        assertTrue(sawOddOrBetter, "Expected at least one odd/legendary fish in 200 deterministic rolls")
    }
}
