package com.ququla89.ququlaworld.fisher

import com.ququla89.ququlaworld.fisher.config.WorldFisherConfig
import com.ququla89.ququlaworld.fisher.service.AnomalyDirection
import com.ququla89.ququlaworld.fisher.service.AnomalyTier
import com.ququla89.ququlaworld.fisher.service.CaughtFish
import com.ququla89.ququlaworld.fisher.service.CustomFishData
import com.ququla89.ququlaworld.fisher.service.WorldFisherService
import com.ququla89.ququlaworld.fisher.storage.FisherDatabase
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import java.util.logging.Logger
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldFisherServiceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `appraiseCustomFish unlocks achievements on delivery and blocks unknown fish fallback`() {
        val config = WorldFisherConfig.from(YamlConfiguration(), Logger.getLogger("FishSvcTest"))
        FisherDatabase(tempDir.resolve("svc.db").toFile()).use { db ->
            val service = WorldFisherService(db, config)

            val normal =
                service.appraiseCustomFish(
                    CustomFishData("iwashi", 20.0, 0.08, 0.0, AnomalyTier.NORMAL, AnomalyDirection.BALANCED),
                    amount = 1,
                )
            assertEquals(8L, normal.points)
            assertEquals(1, normal.itemCount)
            assertEquals("worldfisher:iwashi", normal.categoryKey)
            assertEquals(setOf(WorldFisherService.ACHIEVEMENT_FIRST_FISH_DELIVERY), normal.achievementsToUnlock)

            val odd =
                service.appraiseCustomFish(
                    CustomFishData("iwashi", 20.0, 0.02, 1.38, AnomalyTier.ODD, AnomalyDirection.LIGHT),
                    amount = 2,
                )
            assertEquals(40L, odd.points)
            assertEquals(2, odd.itemCount)
            assertEquals(
                setOf(
                    WorldFisherService.ACHIEVEMENT_FIRST_FISH_DELIVERY,
                    WorldFisherService.ACHIEVEMENT_ODD_FISH_DELIVERY,
                ),
                odd.achievementsToUnlock,
            )

            val legendary =
                service.appraiseCustomFish(
                    CustomFishData("iwashi", 20.0, 0.01, 2.07, AnomalyTier.LEGENDARY_ODD, AnomalyDirection.LIGHT),
                    amount = 1,
                )
            assertEquals(40L, legendary.points)
            assertEquals(
                setOf(
                    WorldFisherService.ACHIEVEMENT_FIRST_FISH_DELIVERY,
                    WorldFisherService.ACHIEVEMENT_ODD_FISH_DELIVERY,
                    WorldFisherService.ACHIEVEMENT_LEGENDARY_ODD_DELIVERY,
                ),
                legendary.achievementsToUnlock,
            )

            val unknown =
                service.appraiseCustomFish(
                    CustomFishData("removed_fish", 20.0, 0.08, 0.0, AnomalyTier.NORMAL, AnomalyDirection.BALANCED),
                    amount = 1,
                )
            assertEquals(0L, unknown.points)
            assertEquals(0, unknown.itemCount)
        }
    }

    @Test
    fun `tryCatchCustomFish respects catch chance zero and one`() {
        val playerId = UUID.randomUUID()
        val zeroYaml = YamlConfiguration().apply { set("fishing.catch-chance", 0.0) }
        val oneYaml = YamlConfiguration().apply { set("fishing.catch-chance", 1.0) }

        FisherDatabase(tempDir.resolve("chance.db").toFile()).use { db ->
            val zeroService =
                WorldFisherService(db, WorldFisherConfig.from(zeroYaml, Logger.getLogger("FishSvcTest")), Random(1))
            assertNull(zeroService.tryCatchCustomFish(playerId, "river"))

            val oneService =
                WorldFisherService(db, WorldFisherConfig.from(oneYaml, Logger.getLogger("FishSvcTest")), Random(1))
            val caught = oneService.tryCatchCustomFish(playerId, "river")
            assertNotNull(caught)
            assertTrue(caught.update.isFirstDiscovery)
        }
    }

    @Test
    fun `getPlayerSummary counts only active configured species`() {
        val playerId = UUID.randomUUID()
        val fullConfig = WorldFisherConfig.from(YamlConfiguration(), Logger.getLogger("FishSvcTest"))
        val reducedYaml =
            YamlConfiguration().apply {
                set("fishes.iwashi.name", "マイワシ")
                set("fishes.iwashi.material", "COD")
                set("fishes.iwashi.base-size-cm", 20.0)
                set("fishes.iwashi.base-weight-kg", 0.08)
                set("fishes.iwashi.base-points", 8L)
                set("fishes.iwashi.weight", 10)
            }
        val reducedConfig = WorldFisherConfig.from(reducedYaml, Logger.getLogger("FishSvcTest"))

        FisherDatabase(tempDir.resolve("summary.db").toFile()).use { db ->
            db.recordCatch(
                playerId,
                CaughtFish(
                    fullConfig.fishes.getValue("iwashi"),
                    20.0,
                    0.08,
                    0.0,
                    AnomalyTier.NORMAL,
                    AnomalyDirection.BALANCED,
                    "ocean",
                ),
            )
            db.recordCatch(
                playerId,
                CaughtFish(
                    fullConfig.fishes.getValue("maguro"),
                    200.0,
                    40.0,
                    1.32,
                    AnomalyTier.ODD,
                    AnomalyDirection.LIGHT,
                    "ocean",
                ),
            )

            val reducedService = WorldFisherService(db, reducedConfig)
            val summary = reducedService.getPlayerSummary(playerId)
            assertEquals(1, summary.discoveredSpecies)
            assertEquals(2L, summary.totalCatches)
            assertEquals(1L, summary.totalOddCatches)
        }
    }
}
