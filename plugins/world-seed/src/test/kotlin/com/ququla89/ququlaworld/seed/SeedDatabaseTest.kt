package com.ququla89.ququlaworld.seed

import com.ququla89.ququlaworld.seed.service.SeedRank
import com.ququla89.ququlaworld.seed.storage.SeedDatabase
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeedDatabaseTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `records accumulate sieved found delivered counts and keep highest rank`() {
        val playerId = UUID.randomUUID()
        SeedDatabase(tempDir.resolve("seed-db.db").toFile()).use { db ->
            db.recordSieveResult(
                playerId,
                "wheat_seeds",
                sievedDelta = 64,
                foundDelta = 0,
                highestFoundRank = null,
                nowEpochSec = 100L,
            )
            val missOnly = db.getPlayerRecord(playerId, "wheat_seeds")
            assertNotNull(missOnly)
            assertEquals(64L, missOnly.sievedCount)
            assertEquals(0L, missOnly.foundCount)
            assertNull(missOnly.highestRank)
            assertNull(missOnly.firstFoundAtEpochSec)

            db.recordSieveResult(
                playerId,
                "wheat_seeds",
                sievedDelta = 32,
                foundDelta = 2,
                highestFoundRank = SeedRank.FINE,
                nowEpochSec = 200L,
            )
            db.recordSieveResult(
                playerId,
                "wheat_seeds",
                sievedDelta = 10,
                foundDelta = 1,
                highestFoundRank = SeedRank.EXQUISITE,
                nowEpochSec = 300L,
            )
            db.recordDelivered(playerId, "wheat_seeds", 3, SeedRank.COMMON, 400L)

            val updated = db.getPlayerRecord(playerId, "wheat_seeds")!!
            assertEquals(106L, updated.sievedCount)
            assertEquals(3L, updated.foundCount)
            assertEquals(3L, updated.deliveredCount)
            assertEquals(SeedRank.EXQUISITE, updated.highestRank)
            assertEquals(200L, updated.firstFoundAtEpochSec)

            val summary = db.getPlayerSummary(playerId)
            assertEquals(1, summary.discoveredSeeds)
            assertEquals(106L, summary.totalSieved)
            assertEquals(3L, summary.totalFound)
            assertEquals(3L, summary.totalDelivered)
            assertTrue(summary.hasExquisiteFind)
        }
    }

    @Test
    fun `recordDelivered does not overwrite highest rank or first found timestamp`() {
        val playerId = UUID.randomUUID()
        SeedDatabase(tempDir.resolve("seed-deliver-rank.db").toFile()).use { db ->
            db.recordDelivered(playerId, "wheat_seeds", 2, SeedRank.EXQUISITE, 100L)
            val beforeFind = db.getPlayerRecord(playerId, "wheat_seeds")!!
            assertEquals(2L, beforeFind.deliveredCount)
            assertEquals(null, beforeFind.highestRank)
            assertEquals(null, beforeFind.firstFoundAtEpochSec)

            db.recordSieveResult(
                playerId = playerId,
                seedId = "wheat_seeds",
                sievedDelta = 10,
                foundDelta = 1,
                highestFoundRank = SeedRank.FINE,
                nowEpochSec = 200L,
            )
            db.recordDelivered(playerId, "wheat_seeds", 1, SeedRank.EXQUISITE, 300L)
            val afterDeliver = db.getPlayerRecord(playerId, "wheat_seeds")!!
            assertEquals(3L, afterDeliver.deliveredCount)
            assertEquals(SeedRank.FINE, afterDeliver.highestRank)
            assertEquals(200L, afterDeliver.firstFoundAtEpochSec)
        }
    }
}
