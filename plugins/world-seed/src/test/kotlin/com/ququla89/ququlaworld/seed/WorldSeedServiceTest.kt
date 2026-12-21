package com.ququla89.ququlaworld.seed

import com.ququla89.ququlaworld.seed.config.SeedDefinition
import com.ququla89.ququlaworld.seed.config.SeedRankWeights
import com.ququla89.ququlaworld.seed.config.WorldSeedConfig
import com.ququla89.ququlaworld.seed.service.SeedRank
import com.ququla89.ququlaworld.seed.service.WorldSeedService
import com.ququla89.ququlaworld.seed.storage.SeedDatabase
import org.bukkit.Material
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorldSeedServiceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `sieveAll and recordDelivery unlock all five achievements`() {
        val playerId = UUID.randomUUID()
        val unlocked = linkedSetOf<String>()
        val config =
            WorldSeedConfig(
                maxBatchSeeds = 576,
                rankWeights = SeedRankWeights(common = 0.0, fine = 0.0, prime = 0.0, exquisite = 1.0),
                seeds =
                mapOf(
                    Material.WHEAT_SEEDS to
                        SeedDefinition(Material.WHEAT_SEEDS, "wheat_seeds", "厳選・小麦の種", 18L, 1.0, 0.0, ""),
                    Material.MELON_SEEDS to
                        SeedDefinition(Material.MELON_SEEDS, "melon_seeds", "厳選・スイカの種", 22L, 1.0, 0.0, ""),
                ),
            )

        SeedDatabase(tempDir.resolve("seed-svc.db").toFile()).use { db ->
            val service =
                WorldSeedService(
                    database = db,
                    config = config,
                    random = Random(1),
                    unlockAchievement = { _, id -> unlocked.add(id) },
                )

            val summary = service.sieveAll(playerId, mapOf(Material.WHEAT_SEEDS to 2, Material.MELON_SEEDS to 1))
            assertEquals(3, summary.totalInput)
            assertEquals(3, summary.totalSelected)
            assertTrue(WorldSeedService.ACHIEVEMENT_FIRST_FIND in unlocked)
            assertTrue(WorldSeedService.ACHIEVEMENT_EXQUISITE_FIND in unlocked)
            assertTrue(WorldSeedService.ACHIEVEMENT_COMPLETE_SEEDS in unlocked)

            service.recordDelivery(playerId, "wheat_seeds", 1, SeedRank.EXQUISITE)
            assertTrue(WorldSeedService.ACHIEVEMENT_FIRST_DELIVERY in unlocked)
            assertTrue(WorldSeedService.ACHIEVEMENT_EXQUISITE_DELIVERY in unlocked)
        }
    }
}
