package com.ququla89.ququlaworld.stew

import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.config.WorldStewConfig
import com.ququla89.ququlaworld.stew.service.AddBowlResult
import com.ququla89.ququlaworld.stew.service.AddStewIngredientResult
import com.ququla89.ququlaworld.stew.service.StewRank
import com.ququla89.ququlaworld.stew.service.WorldStewService
import com.ququla89.ququlaworld.stew.storage.CauldronPos
import com.ququla89.ququlaworld.stew.storage.StewDatabase
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldStewServiceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `full cooking lifecycle claims stew records delivery and unlocks achievements`() {
        val playerId = UUID.randomUUID()
        val pos = CauldronPos("world", 0, 70, 0)
        val config = WorldStewConfig.from(YamlConfiguration())
        val unlocked = linkedSetOf<String>()
        var nowSec = 1_000L
        val clock =
            object : Clock() {
                override fun getZone(): ZoneOffset = ZoneOffset.UTC

                override fun withZone(zone: java.time.ZoneId?): Clock = this

                override fun instant(): Instant = Instant.ofEpochSecond(nowSec)
            }

        StewDatabase(tempDir.resolve("stew-svc.db").toFile()).use { db ->
            val service =
                WorldStewService(
                    database = db,
                    config = config,
                    clock = clock,
                    unlockAchievement = { _, id -> unlocked.add(id) },
                )

            assertIs<AddBowlResult.Added>(service.addBowls(pos, playerId, StewFireType.SOUL_CAMPFIRE, 2))
            assertTrue(service.setWaterBucket(pos, playerId, StewFireType.SOUL_CAMPFIRE))
            assertIs<AddStewIngredientResult.Added>(
                service.addIngredient(pos, playerId, StewFireType.SOUL_CAMPFIRE, Material.NETHER_WART, 1),
            )
            assertIs<AddStewIngredientResult.Added>(
                service.addIngredient(pos, playerId, StewFireType.SOUL_CAMPFIRE, Material.RABBIT, 1),
            )
            assertIs<AddStewIngredientResult.Added>(
                service.addIngredient(pos, playerId, StewFireType.SOUL_CAMPFIRE, Material.HONEYCOMB, 1),
            )
            assertIs<AddStewIngredientResult.Added>(
                service.addIngredient(pos, playerId, StewFireType.SOUL_CAMPFIRE, Material.GLOW_BERRIES, 1),
            )
            assertIs<AddStewIngredientResult.Added>(
                service.addIngredient(pos, playerId, StewFireType.SOUL_CAMPFIRE, Material.CARROT, 1),
            )

            val started = service.startSimmering(pos, playerId, StewFireType.SOUL_CAMPFIRE)
            assertNotNull(started)
            assertNull(service.claimCompleted(pos, playerId))

            nowSec += config.durationSeconds
            val claimed = service.claimCompleted(pos, playerId)
            assertNotNull(claimed)
            assertEquals(2, claimed.bowlCount)
            assertEquals("nether_inferno_stew", claimed.outcome.recipe.id)
            assertEquals(StewRank.EXQUISITE, claimed.outcome.rank)
            assertTrue(WorldStewService.ACHIEVEMENT_FIRST_COOK in unlocked)
            assertTrue(WorldStewService.ACHIEVEMENT_EXQUISITE_COOK in unlocked)

            service.recordDelivery(playerId, claimed.outcome.recipe.id, 2, claimed.outcome.rank)
            assertTrue(WorldStewService.ACHIEVEMENT_FIRST_DELIVERY in unlocked)
            assertTrue(WorldStewService.ACHIEVEMENT_EXQUISITE_DELIVERY in unlocked)
        }
    }

    @Test
    fun `addIngredient enforces total ingredient cap`() {
        val playerId = UUID.randomUUID()
        val pos = CauldronPos("world", 5, 70, 5)
        val config = WorldStewConfig.from(YamlConfiguration())

        StewDatabase(tempDir.resolve("stew-cap.db").toFile()).use { db ->
            val service = WorldStewService(db, config)
            val first =
                assertIs<AddStewIngredientResult.Added>(
                    service.addIngredient(
                        pos,
                        playerId,
                        StewFireType.CAMPFIRE,
                        Material.CARROT,
                        WorldStewService.MAX_TOTAL_INGREDIENTS - 10,
                    ),
                )
            assertEquals(WorldStewService.MAX_TOTAL_INGREDIENTS - 10, first.addedCount)

            val clamped =
                assertIs<AddStewIngredientResult.Added>(
                    service.addIngredient(pos, playerId, StewFireType.CAMPFIRE, Material.CARROT, 50),
                )
            assertEquals(10, clamped.addedCount)

            assertIs<AddStewIngredientResult.Rejected>(
                service.addIngredient(pos, playerId, StewFireType.CAMPFIRE, Material.CARROT, 1),
            )
        }
    }
}
