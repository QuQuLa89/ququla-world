package com.ququla89.ququlaworld.meat

import com.ququla89.ququlaworld.meat.config.WorldMeatConfig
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
import kotlin.test.assertTrue

class WorldMeatConfigTest {
    @Test
    fun `bundled config parses cleanly with zero warnings and 7 meats 12 woods`() {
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

        val parsed = WorldMeatConfig.from(yaml, logger)
        assertTrue(warnings.isEmpty(), "Unexpected config warnings: $warnings")
        assertEquals(120L, parsed.durationSeconds)
        assertEquals(7, parsed.meatsById.size)
        assertEquals(7, parsed.meatsByRawMaterial.size)
        assertEquals(13, parsed.woodsByMaterial.size)
        assertEquals(Material.COOKED_BEEF, parsed.meatsById["beef"]?.smokedMaterial)
        assertEquals(85.0, parsed.woodsByMaterial[Material.CHERRY_LOG]?.aroma)
        assertEquals(10, parsed.overSmokedHungerSeconds)
        assertTrue(
            parsed.meatsById.values.all { it.buff != null },
            "All meats in bundled config must define a buff",
        )
    }

    @Test
    fun `config falls back on invalid values and empty sections`() {
        val yaml = YamlConfiguration()
        yaml.set("smoking.duration-seconds", -10L)
        yaml.set("meats.bad.raw-material", "NOT_A_MATERIAL")
        yaml.set("meats.bad.smoked-material", "COOKED_BEEF")
        yaml.set("meats.bad.base-points", 10L)
        yaml.set("meats.dup1.name", "テスト肉1")
        yaml.set("meats.dup1.raw-material", "BEEF")
        yaml.set("meats.dup1.smoked-material", "COOKED_BEEF")
        yaml.set("meats.dup1.base-points", 10L)
        yaml.set("meats.dup2.name", "重複肉")
        yaml.set("meats.dup2.raw-material", "BEEF")
        yaml.set("meats.dup2.smoked-material", "COOKED_BEEF")
        yaml.set("meats.dup2.base-points", 10L)
        yaml.set("woods.OAK_LOG.aroma", 150.0)
        yaml.set("woods.OAK_LOG.umami", 50.0)

        val parsed = WorldMeatConfig.from(yaml)
        assertEquals(WorldMeatConfig.DEFAULT_DURATION_SECONDS, parsed.durationSeconds)
        assertEquals(1, parsed.meatsById.size)
        assertEquals("テスト肉1", parsed.meatsById["dup1"]?.displayName)
        assertEquals(13, parsed.woodsByMaterial.size)

        val emptyParsed = WorldMeatConfig.from(YamlConfiguration())
        assertEquals(7, emptyParsed.meatsById.size)
        assertEquals(13, emptyParsed.woodsByMaterial.size)
    }
}
