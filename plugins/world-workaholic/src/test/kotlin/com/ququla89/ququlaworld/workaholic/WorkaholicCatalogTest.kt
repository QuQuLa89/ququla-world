package com.ququla89.ququlaworld.workaholic

import com.ququla89.ququlaworld.workaholic.config.WorkaholicCatalog
import com.ququla89.ququlaworld.workaholic.config.WorkaholicConfig
import com.ququla89.ququlaworld.workaholic.config.WorkaholicTier
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkaholicCatalogTest {
    @Test
    fun `bundled config parses cleanly with zero warnings and practical catalog size`() {
        val resource = requireNotNull(javaClass.getResourceAsStream("/config.yml")) { "config.yml missing" }
        val yaml = InputStreamReader(resource, StandardCharsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }

        val warnings = mutableListOf<String>()
        val logger =
            Logger.getAnonymousLogger().apply {
                useParentHandlers = false
                addHandler(
                    object : Handler() {
                        override fun publish(record: LogRecord) {
                            if (record.level.intValue() >= Level.WARNING.intValue()) {
                                warnings.add(record.message)
                            }
                        }

                        override fun flush() = Unit

                        override fun close() = Unit
                    },
                )
            }

        val parsed = WorkaholicConfig.from(yaml, logger)
        assertTrue(warnings.isEmpty(), "Unexpected config warnings: $warnings")
        assertTrue(parsed.sortedCatalog.size > 500, "Catalog too small: ${parsed.sortedCatalog.size}")

        assertEquals(WorkaholicTier.COMMON, parsed.catalog[Material.COBBLESTONE]?.tier)
        assertEquals(1_000L, parsed.catalog[Material.COBBLESTONE]?.targetCount)
        assertEquals(500L, parsed.catalog[Material.COBBLESTONE]?.bonusGold)

        assertEquals(WorkaholicTier.RARE, parsed.catalog[Material.IRON_INGOT]?.tier)
        assertEquals(64L, parsed.catalog[Material.IRON_INGOT]?.targetCount)

        assertEquals(WorkaholicTier.EPIC, parsed.catalog[Material.DIAMOND]?.tier)
        assertEquals(16L, parsed.catalog[Material.DIAMOND]?.targetCount)

        assertEquals(WorkaholicTier.MYTHIC, parsed.catalog[Material.NETHER_STAR]?.tier)
        assertEquals(1L, parsed.catalog[Material.NETHER_STAR]?.targetCount)
        assertEquals(5_000L, parsed.catalog[Material.NETHER_STAR]?.bonusGold)
    }

    @Test
    fun `default exclusions block unsafe metadata-dependent and non-obtainable items`() {
        val parsed = WorkaholicConfig.from(YamlConfiguration())
        assertNull(parsed.catalog[Material.BEDROCK])
        assertNull(parsed.catalog[Material.BARRIER])
        assertNull(parsed.catalog[Material.COMMAND_BLOCK])
        assertNull(parsed.catalog[Material.SPAWNER])
        assertNull(parsed.catalog[Material.PLAYER_HEAD])
        assertNull(parsed.catalog[Material.POTION])
        assertNull(parsed.catalog[Material.SUSPICIOUS_STEW])
        assertNull(parsed.catalog[Material.ENCHANTED_BOOK])
        assertNull(parsed.catalog[Material.SHULKER_BOX])
        assertNull(parsed.catalog[Material.BUNDLE])
        assertNull(parsed.catalog[Material.ZOMBIE_SPAWN_EGG])
        assertNull(parsed.catalog[Material.INFESTED_STONE])
        assertNull(parsed.catalog[Material.CHORUS_PLANT])
        assertNull(parsed.catalog[Material.SUSPICIOUS_SAND])
        assertNull(parsed.catalog[Material.SUSPICIOUS_GRAVEL])
        assertNull(parsed.catalog[Material.FILLED_MAP])

        assertNotNull(parsed.catalog[Material.MAP])
        assertNotNull(parsed.catalog[Material.COBBLESTONE])
        assertNotNull(parsed.catalog[Material.OAK_LOG])
        assertNotNull(parsed.catalog[Material.DIAMOND])
    }

    @Test
    fun `overrides and excluded-materials take effect`() {
        val yaml = YamlConfiguration()
        yaml.set("excluded-materials", listOf("ROTTEN_FLESH"))
        yaml.set("overrides.COBBLESTONE.tier", "rare")
        yaml.set("overrides.COBBLESTONE.target-count", 2_000L)
        yaml.set("overrides.COBBLESTONE.unit-gold", 3L)
        yaml.set("overrides.COBBLESTONE.bonus-gold", 1_500L)

        val parsed = WorkaholicConfig.from(yaml)
        assertNull(parsed.catalog[Material.ROTTEN_FLESH])

        val cobble = assertNotNull(parsed.catalog[Material.COBBLESTONE])
        assertEquals(WorkaholicTier.RARE, cobble.tier)
        assertEquals(2_000L, cobble.targetCount)
        assertEquals(3L, cobble.unitGold)
        assertEquals(1_500L, cobble.bonusGold)
    }

    @Test
    fun `classifyDefaultTier orders higher rarity rules before common suffixes`() {
        assertEquals(WorkaholicTier.MYTHIC, WorkaholicCatalog.classifyDefaultTier("BEACON"))
        assertEquals(WorkaholicTier.EPIC, WorkaholicCatalog.classifyDefaultTier("DIAMOND_DOOR"))
        assertEquals(WorkaholicTier.EPIC, WorkaholicCatalog.classifyDefaultTier("MUSIC_DISC_CAT"))
        assertEquals(WorkaholicTier.RARE, WorkaholicCatalog.classifyDefaultTier("IRON_DOOR"))
        assertEquals(WorkaholicTier.RARE, WorkaholicCatalog.classifyDefaultTier("PRISMARINE_STAIRS"))
        assertEquals(WorkaholicTier.COMMON, WorkaholicCatalog.classifyDefaultTier("OAK_STAIRS"))
        assertEquals(WorkaholicTier.UNCOMMON, WorkaholicCatalog.classifyDefaultTier("WHITE_WOOL"))
        assertFalse(WorkaholicCatalog.isDefaultExcludedName("DIAMOND"))
    }
}
