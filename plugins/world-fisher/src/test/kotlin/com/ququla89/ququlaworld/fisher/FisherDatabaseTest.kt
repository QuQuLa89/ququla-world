package com.ququla89.ququlaworld.fisher

import com.ququla89.ququlaworld.fisher.config.WorldFisherConfig
import com.ququla89.ququlaworld.fisher.service.AnomalyDirection
import com.ququla89.ququlaworld.fisher.service.AnomalyTier
import com.ququla89.ququlaworld.fisher.service.CaughtFish
import com.ququla89.ququlaworld.fisher.storage.FisherDatabase
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FisherDatabaseTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `recordCatch tracks discovery min max odd count and summary`() {
        val config = WorldFisherConfig.from(YamlConfiguration(), Logger.getLogger("FishDbTest"))
        val ayu = config.fishes.getValue("ayu")
        val maguro = config.fishes.getValue("maguro")
        val playerId = UUID.randomUUID()

        FisherDatabase(tempDir.resolve("fisher.db").toFile()).use { db ->
            val first =
                db.recordCatch(
                    playerId,
                    CaughtFish(ayu, 20.0, 0.10, 0.1, AnomalyTier.NORMAL, AnomalyDirection.BALANCED, "river"),
                )
            assertTrue(first.isFirstDiscovery)
            assertFalse(first.isNewMaxSize)
            assertFalse(first.isNewMinSize)
            assertFalse(first.isNewBestAnomaly)

            val biggerOdd =
                db.recordCatch(
                    playerId,
                    CaughtFish(ayu, 42.5, 0.04, 1.57, AnomalyTier.ODD, AnomalyDirection.LIGHT, "river"),
                )
            assertFalse(biggerOdd.isFirstDiscovery)
            assertTrue(biggerOdd.isNewMaxSize)
            assertFalse(biggerOdd.isNewMinSize)
            assertTrue(biggerOdd.isNewBestAnomaly)

            val smaller =
                db.recordCatch(
                    playerId,
                    CaughtFish(ayu, 12.0, 0.08, 0.2, AnomalyTier.NORMAL, AnomalyDirection.BALANCED, "river"),
                )
            assertTrue(smaller.isNewMinSize)
            assertFalse(smaller.isNewMaxSize)

            db.recordCatch(
                playerId,
                CaughtFish(maguro, 250.0, 40.0, 1.9, AnomalyTier.LEGENDARY_ODD, AnomalyDirection.LIGHT, "ocean"),
            )

            val records = db.getPlayerRecords(playerId)
            assertEquals(2, records.size)
            val ayuRec = records.getValue("ayu")
            assertEquals(3L, ayuRec.catchCount)
            assertEquals(1L, ayuRec.oddCount)
            assertEquals(42.5, ayuRec.maxSizeCm)
            assertEquals(12.0, ayuRec.minSizeCm)
            assertEquals(0.10, ayuRec.maxWeightKg)
            assertEquals(0.04, ayuRec.minWeightKg)
            assertEquals(AnomalyTier.ODD, ayuRec.bestAnomalyTier)

            val summary = db.getPlayerSummary(playerId)
            assertEquals(2, summary.discoveredSpecies)
            assertEquals(4L, summary.totalCatches)
            assertEquals(2L, summary.totalOddCatches)
        }
    }
}
