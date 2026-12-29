package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.config.WorldBeerConfig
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

class WorldBeerConfigTest {
    @Test
    fun `bundled config parses cleanly with zero warnings and 37 ingredients 10 recipes`() {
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

        val parsed = WorldBeerConfig.from(yaml, logger)
        assertTrue(warnings.isEmpty(), "Unexpected config warnings: $warnings")
        assertEquals(120L, parsed.durationSeconds)
        assertEquals(15L, parsed.addIngredientExtendSeconds)
        assertEquals(9, parsed.maxBottlesPerBatch)
        assertEquals(37, parsed.ingredientsByMaterial.size)
        assertEquals(10, parsed.recipesById.size)
        assertEquals("house_brew", parsed.fallbackRecipe.id)
        assertTrue(parsed.ingredientsByMaterial.containsKey(Material.OAK_LEAVES))
        assertTrue(parsed.ingredientsByMaterial.containsKey(Material.DANDELION))
        assertEquals(14.0, parsed.highAbvThreshold)
        assertEquals(6, parsed.highAbvNauseaBaseSeconds)
        assertEquals(12, parsed.highAbvNauseaMaxSeconds)
        assertEquals(8, parsed.overBrewedNauseaSeconds)
        assertEquals(8, parsed.overBrewedHungerSeconds)
        assertTrue(
            parsed.recipesById.values.all { it.buffs.isNotEmpty() },
            "All beer recipes in bundled config must define at least one buff",
        )
    }

    @Test
    fun `config falls back on invalid values and empty sections`() {
        val yaml = YamlConfiguration()
        yaml.set("brewing.duration-seconds", -10L)
        yaml.set("brewing.add-ingredient-extend-seconds", -5L)
        yaml.set("brewing.max-bottles-per-batch", 100)
        yaml.set("ingredients.NOT_A_MAT.abv", 10.0)
        yaml.set("ingredients.WHEAT.abv", 99.0)
        yaml.set("recipes.bad.base-points", -1L)

        val parsed = WorldBeerConfig.from(yaml)
        assertEquals(WorldBeerConfig.DEFAULT_DURATION_SECONDS, parsed.durationSeconds)
        assertEquals(WorldBeerConfig.DEFAULT_EXTEND_SECONDS, parsed.addIngredientExtendSeconds)
        assertEquals(WorldBeerConfig.DEFAULT_MAX_BOTTLES, parsed.maxBottlesPerBatch)
        assertEquals(37, parsed.ingredientsByMaterial.size)
        assertEquals(10, parsed.recipesById.size)

        // max-bottles-per-batch above MAX_STACK_SIZE (16) falls back to default
        val overStack = YamlConfiguration()
        overStack.set("brewing.max-bottles-per-batch", 17)
        assertEquals(WorldBeerConfig.DEFAULT_MAX_BOTTLES, WorldBeerConfig.from(overStack).maxBottlesPerBatch)
    }
}
