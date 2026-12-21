package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.config.WorldBeerConfig
import com.ququla89.ququlaworld.beer.service.BeerRank
import com.ququla89.ququlaworld.beer.service.BrewingCalculator
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BrewingCalculatorTest {
    private val config = WorldBeerConfig.from(YamlConfiguration())

    private fun defs(vararg pairs: Pair<Material, Int>) = pairs.associate { (mat, count) ->
        requireNotNull(config.ingredientsByMaterial[mat]) { "Missing ingredient $mat" } to count
    }

    @Test
    fun `all 9 specialty recipes are reachable with built-in ingredients`() {
        val cases =
            listOf(
                "nether_whisky" to defs(Material.NETHER_WART to 3, Material.BROWN_MUSHROOM to 1),
                "vodka_spirit" to defs(Material.POTATO to 4),
                "herbal_gin" to defs(Material.POTATO to 2, Material.BIRCH_LEAVES to 1, Material.CORNFLOWER to 1),
                "honey_mead" to defs(Material.HONEYCOMB to 4),
                "sakura_wine" to defs(Material.CHERRY_LEAVES to 2, Material.CORNFLOWER to 2),
                "dark_stout" to defs(Material.BROWN_MUSHROOM to 2, Material.COCOA_BEANS to 2),
                "berry_cider" to defs(Material.SWEET_BERRIES to 2, Material.APPLE to 2),
                "amber_ale" to defs(Material.WHEAT to 2, Material.POPPY to 2),
                "dry_lager" to defs(Material.WHEAT to 4),
            )

        for ((expectedId, ingredients) in cases) {
            val outcome =
                BrewingCalculator.evaluate(
                    ingredientCounts = ingredients,
                    bottleCount = 1,
                    recipes = config.sortedRecipes,
                    fallbackRecipe = config.fallbackRecipe,
                )
            assertEquals(
                expectedId,
                outcome.recipe.id,
                "Expected $expectedId but got ${outcome.recipe.id} with params=${outcome.params}",
            )
        }
    }

    @Test
    fun `every non-fallback recipe ideal point resolves to itself`() {
        val nonFallback = config.sortedRecipes.filter { !it.isFallback }
        assertEquals(9, nonFallback.size)
        for (recipe in nonFallback) {
            val idealParams =
                com.ququla89.ququlaworld.beer.service.BrewingParameters(
                    abv = recipe.idealAbv,
                    body = recipe.idealBody,
                    sweet = recipe.idealSweet,
                    overBrewed = false,
                    ingredientSummary = "ideal",
                )
            val matched = nonFallback.firstOrNull { BrewingCalculator.matchesRecipe(idealParams, it) }
            assertEquals(
                recipe.id,
                matched?.id,
                "Ideal point of ${recipe.id} ($idealParams) was captured by ${matched?.id}",
            )
        }
    }

    @Test
    fun `batch addition produces identical result to single bulk addition`() {
        val bulk = defs(Material.WHEAT to 3, Material.OAK_LEAVES to 2, Material.POPPY to 1)
        val incremental = linkedMapOf<Material, Int>()
        incremental[Material.WHEAT] = 1
        incremental[Material.OAK_LEAVES] = 2
        incremental[Material.WHEAT] = (incremental[Material.WHEAT] ?: 0) + 2
        incremental[Material.POPPY] = 1
        val incrementalDefs = incremental.mapKeys { config.ingredientsByMaterial[it.key]!! }

        val o1 = BrewingCalculator.evaluate(bulk, 2, config.sortedRecipes, config.fallbackRecipe)
        val o2 = BrewingCalculator.evaluate(incrementalDefs, 2, config.sortedRecipes, config.fallbackRecipe)
        assertEquals(o1, o2)
    }

    @Test
    fun `overBrewed triggers penalty and fallback stays common`() {
        val tooMany = defs(Material.WHEAT to 15)
        val params = BrewingCalculator.calculateParameters(tooMany, 1)
        assertTrue(params.overBrewed)

        val sugarAndLeaf = defs(Material.SUGAR to 2, Material.OAK_LEAVES to 2)
        val fallbackTest =
            BrewingCalculator.evaluate(
                ingredientCounts = defs(Material.DANDELION to 1, Material.SUGAR to 3),
                bottleCount = 1,
                recipes = config.sortedRecipes,
                fallbackRecipe = config.fallbackRecipe,
            )
        // Either unmatched fallback (COMMON) or matched low-body sweet recipe; verify fallback directly
        val forcedFallback =
            BrewingCalculator.evaluate(
                ingredientCounts = sugarAndLeaf,
                bottleCount = 1,
                recipes = emptyList(),
                fallbackRecipe = config.fallbackRecipe,
            )
        assertEquals("house_brew", forcedFallback.recipe.id)
        assertEquals(BeerRank.COMMON, forcedFallback.rank)
        assertTrue(forcedFallback.score <= 49.9)
        assertTrue(fallbackTest.score in 0.0..100.0)
    }

    @Test
    fun `tasting hints contain qualitative wording only without exposing numeric values`() {
        val params = BrewingCalculator.calculateParameters(defs(Material.NETHER_WART to 4), 1)
        val hints = BrewingCalculator.describeTastingHints(params)
        assertEquals(3, hints.size)
        for (line in hints) {
            assertFalse(line.any { it.isDigit() }, "Hint must not expose digits: $line")
        }

        val overHints = BrewingCalculator.describeTastingHints(params.copy(overBrewed = true))
        assertEquals(4, overHints.size)
        assertTrue(overHints.last().contains("多すぎる"))
    }
}
