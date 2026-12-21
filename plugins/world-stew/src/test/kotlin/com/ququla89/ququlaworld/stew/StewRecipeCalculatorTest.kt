package com.ququla89.ququlaworld.stew

import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.config.WorldStewConfig
import com.ququla89.ququlaworld.stew.service.StewRank
import com.ququla89.ququlaworld.stew.service.StewRecipeCalculator
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StewRecipeCalculatorTest {
    private val config = WorldStewConfig.from(YamlConfiguration())

    @Test
    fun `every specialty recipe is reachable with expected ingredients`() {
        val cases =
            listOf(
                "nether_inferno_stew" to mapOf(Material.NETHER_WART to 1, Material.BEEF to 1, Material.HONEYCOMB to 1),
                "royal_bouillabaisse" to mapOf(Material.COD to 1, Material.SALMON to 1, Material.CARROT to 1),
                "hunters_rabbit_stew" to mapOf(Material.RABBIT to 1, Material.CARROT to 1, Material.POTATO to 1),
                "crimson_borscht" to mapOf(Material.BEETROOT to 1, Material.BEEF to 1, Material.ALLIUM to 1),
                "autumn_pumpkin_potage" to mapOf(Material.PUMPKIN to 1, Material.HONEYCOMB to 1, Material.SUGAR to 1),
                "forest_mushroom_cream" to
                    mapOf(Material.BROWN_MUSHROOM to 1, Material.RED_MUSHROOM to 1, Material.HONEYCOMB to 1),
                "seaside_kelp_chowder" to mapOf(Material.KELP to 1, Material.POTATO to 1),
                "herbal_flower_broth" to mapOf(Material.DANDELION to 1, Material.ALLIUM to 1),
                "hearty_pioneer_pot" to mapOf(Material.CHICKEN to 1, Material.CARROT to 1, Material.POTATO to 1),
            )

        assertEquals(config.specialtyRecipes.map { it.id }.toSet(), cases.map { it.first }.toSet())

        for ((expectedId, ingredients) in cases) {
            val outcome = StewRecipeCalculator.evaluate(ingredients, 2, StewFireType.CAMPFIRE, config)
            assertEquals(expectedId, outcome.recipe.id, "Expected $expectedId for $ingredients")
        }
    }

    @Test
    fun `unmatched ingredients produce mystery pot at COMMON rank`() {
        val outcome = StewRecipeCalculator.evaluate(mapOf(Material.KELP to 1), 1, StewFireType.CAMPFIRE, config)
        assertEquals("mystery_pot", outcome.recipe.id)
        assertEquals(StewRank.COMMON, outcome.rank)
        assertEquals(10L, StewRecipeCalculator.calculateUnitGold(outcome.recipe.baseGold, outcome.rank))
    }

    @Test
    fun `preferred fire spices and variety reach EXQUISITE and overstuffing penalizes score`() {
        val gourmet =
            mapOf(
                Material.NETHER_WART to 1,
                Material.RABBIT to 1,
                Material.HONEYCOMB to 1,
                Material.GLOW_BERRIES to 1,
                Material.CARROT to 1,
            )
        val outcome = StewRecipeCalculator.evaluate(gourmet, 2, StewFireType.SOUL_CAMPFIRE, config)
        assertEquals("nether_inferno_stew", outcome.recipe.id)
        assertEquals(StewRank.EXQUISITE, outcome.rank)
        assertFalse(outcome.overStuffed)
        assertEquals(128L, StewRecipeCalculator.calculateUnitGold(outcome.recipe.baseGold, outcome.rank))

        val overStuffed =
            StewRecipeCalculator.evaluate(
                mapOf(Material.NETHER_WART to 5, Material.BEEF to 5, Material.HONEYCOMB to 5),
                1,
                StewFireType.SOUL_CAMPFIRE,
                config,
            )
        assertTrue(overStuffed.overStuffed)
        assertTrue(overStuffed.score < outcome.score)
    }

    @Test
    fun `aroma hints remain qualitative without exposing numeric scores`() {
        val hints =
            StewRecipeCalculator.describeAromaHints(
                mapOf(Material.RABBIT to 1, Material.CARROT to 1, Material.HONEYCOMB to 1),
                2,
                StewFireType.CAMPFIRE,
                config,
            )
        assertTrue(hints.isNotEmpty())
        assertTrue(hints.none { line -> Regex("\\d+\\.\\d+").containsMatchIn(line) })
    }
}
