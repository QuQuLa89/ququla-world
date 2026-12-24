package com.ququla89.ququlaworld.stew

import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.config.WorldStewConfig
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

class WorldStewConfigTest {
    @Test
    fun `bundled config parses cleanly with zero warnings and buffs for every recipe`() {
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

        val config = WorldStewConfig.from(yaml, logger)
        assertTrue(warnings.isEmpty(), "Unexpected config warnings: $warnings")
        assertEquals(10, config.recipes.size)
        assertEquals(10, config.overStuffedHungerSeconds)
        assertEquals(8, config.overStuffedSlownessSeconds)
        assertTrue(
            config.recipes.all { it.buffs.isNotEmpty() },
            "All stew recipes in bundled config must define at least one buff",
        )
    }

    @Test
    fun `empty yaml falls back to defaults and clamps invalid values`() {
        val yaml = YamlConfiguration()
        yaml.set("cooking.duration-seconds", 1L)
        yaml.set("cooking.max-bowls", 99)
        yaml.set("cooking.max-distinct-ingredients", 20)
        yaml.set("cooking.overstuff-ratio", 0.1)

        val config = WorldStewConfig.from(yaml, Logger.getAnonymousLogger())
        assertEquals(5L, config.durationSeconds)
        assertEquals(16, config.maxBowls)
        assertEquals(7, config.maxDistinctIngredients)
        assertEquals(1.5, config.overstuffRatio)
        assertEquals(23, config.ingredients.size)
        assertEquals(9, config.specialtyRecipes.size)
        assertEquals("mystery_pot", config.fallbackRecipe.id)
    }

    @Test
    fun `parses custom recipe and guarantees fallback exists`() {
        val yaml = YamlConfiguration()
        yaml.set("ingredients.BEEF.display-name", "和牛")
        yaml.set("ingredients.BEEF.category", "MEAT")
        yaml.set("ingredients.BEEF.flavor-power", 5.0)
        yaml.set("ingredients.INVALID_MAT.category", "MEAT")
        yaml.set("recipes.custom_beef.display-name", "特製ビーフシチュー")
        yaml.set("recipes.custom_beef.base-gold", 40L)
        yaml.set("recipes.custom_beef.priority", 50)
        yaml.set("recipes.custom_beef.required-materials", listOf("BEEF"))
        yaml.set("recipes.custom_beef.min-distinct", 1)
        yaml.set("recipes.custom_beef.preferred-fire", "SOUL_CAMPFIRE")

        val config = WorldStewConfig.from(yaml, Logger.getAnonymousLogger())
        assertEquals(setOf(Material.BEEF), config.ingredients.keys)
        val recipe = config.recipeById["custom_beef"]
        assertTrue(recipe != null)
        assertEquals(StewFireType.SOUL_CAMPFIRE, recipe.preferredFire)
        assertTrue(config.recipes.any { it.isFallback })
    }
}
