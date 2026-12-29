package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.config.WorldBeerConfig
import com.ququla89.ququlaworld.beer.service.AddBottleResult
import com.ququla89.ququlaworld.beer.service.AddIngredientResult
import com.ququla89.ququlaworld.beer.service.BeerRank
import com.ququla89.ququlaworld.beer.service.StartBrewResult
import com.ququla89.ququlaworld.beer.service.WorldBeerService
import com.ququla89.ququlaworld.beer.storage.BeerDatabase
import com.ququla89.ququlaworld.beer.storage.StillPos
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class MutableClock(private var epochSec: Long) : Clock() {
    fun advanceBy(seconds: Long) {
        epochSec += seconds
    }

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = Instant.ofEpochSecond(epochSec)
}

class WorldBeerServiceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `full lifecycle supports incremental additions during brewing and unlocks achievements`() {
        val playerId = UUID.randomUUID()
        val pos = StillPos("world", 1, 64, 1)
        val clock = MutableClock(1_000L)
        val config = WorldBeerConfig.from(YamlConfiguration())
        val unlocked = linkedSetOf<String>()

        BeerDatabase(tempDir.resolve("beer-svc.db").toFile()).use { db ->
            val service =
                WorldBeerService(
                    database = db,
                    config = config,
                    clock = clock,
                    unlockAchievement = { _, id -> unlocked.add(id) },
                )

            val bottleRes = assertIs<AddBottleResult.Added>(service.addWaterBottles(pos, playerId, 3))
            assertEquals(3, bottleRes.totalBottles)

            // Reject overflow beyond maxBottlesPerBatch (9)
            val overflow = assertIs<AddBottleResult.Added>(service.addWaterBottles(pos, playerId, 10))
            assertEquals(6, overflow.addedCount)
            assertEquals(9, overflow.totalBottles)
            assertEquals(9, service.removeAllWaterBottles(pos))
            assertIs<AddBottleResult.Added>(service.addWaterBottles(pos, playerId, 1))

            // Add initial ingredients (honeycomb + apple blend -> EXQUISITE honey_mead) & start brewing
            assertIs<AddIngredientResult.Added>(service.addIngredients(pos, playerId, Material.HONEYCOMB, 1))
            assertIs<AddIngredientResult.Added>(service.addIngredients(pos, playerId, Material.APPLE, 1))
            val started = assertIs<StartBrewResult.Started>(service.startBrewing(pos, playerId))
            assertEquals(1_120L, started.batch.readyAtEpochSec)

            // Near completion, add more honeycomb -> extends remaining time to 15s
            clock.advanceBy(115L) // remaining 5s
            val addedLate =
                assertIs<AddIngredientResult.Added>(service.addIngredients(pos, playerId, Material.HONEYCOMB, 1))
            assertTrue(addedLate.extended)
            assertEquals(1_130L, addedLate.batch.readyAtEpochSec)

            // Advance past completion & claim
            clock.advanceBy(20L)
            val claimed = assertNotNull(service.claimCompleted(pos, playerId))
            assertEquals("honey_mead", claimed.outcome.recipe.id)
            assertEquals(BeerRank.EXQUISITE, claimed.outcome.rank)
            assertTrue(WorldBeerService.ACHIEVEMENT_FIRST_BREW in unlocked)
            assertTrue(WorldBeerService.ACHIEVEMENT_EXQUISITE_BREW in unlocked)

            // Deliver appraised beer
            val appraisal = assertNotNull(service.appraiseBeer("honey_mead", BeerRank.EXQUISITE, 1))
            assertEquals(88L, appraisal.points) // 22 * 4.0
            service.recordBeerDelivered(playerId, "honey_mead", BeerRank.EXQUISITE, 1)
            assertTrue(WorldBeerService.ACHIEVEMENT_FIRST_DELIVERY in unlocked)
            assertTrue(WorldBeerService.ACHIEVEMENT_EXQUISITE_DELIVERY in unlocked)
        }
    }

    @Test
    fun `addIngredients enforces total ingredient cap`() {
        val playerId = UUID.randomUUID()
        val pos = StillPos("world", 9, 64, 9)
        val config = WorldBeerConfig.from(YamlConfiguration())

        BeerDatabase(tempDir.resolve("beer-cap.db").toFile()).use { db ->
            val service = WorldBeerService(db, config)
            val first =
                assertIs<AddIngredientResult.Added>(
                    service.addIngredients(pos, playerId, Material.WHEAT, WorldBeerService.MAX_TOTAL_INGREDIENTS - 5),
                )
            assertEquals(WorldBeerService.MAX_TOTAL_INGREDIENTS - 5, first.addedCount)

            val clamped =
                assertIs<AddIngredientResult.Added>(
                    service.addIngredients(pos, playerId, Material.WHEAT, 20),
                )
            assertEquals(5, clamped.addedCount)

            assertIs<AddIngredientResult.Rejected>(
                service.addIngredients(pos, playerId, Material.WHEAT, 1),
            )
        }
    }
}
