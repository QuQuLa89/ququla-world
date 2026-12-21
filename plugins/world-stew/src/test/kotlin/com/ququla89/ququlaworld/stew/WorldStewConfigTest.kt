package com.ququla89.ququlaworld.stew

import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.config.WorldStewConfig
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorldStewConfigTest {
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
