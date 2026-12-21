package com.ququla89.ququlaworld.workaholic

import com.ququla89.ququlaworld.workaholic.storage.WorkaholicDatabase
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkaholicDatabaseTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `recordDelivery accumulates count and awards completion bonus only once`() {
        val playerId = UUID.randomUUID()
        WorkaholicDatabase(tempDir.resolve("ww-db-test.db").toFile()).use { db ->
            val first = db.recordDelivery(playerId, "WHEAT", 400, 1_000L, 500L, 100L)
            assertEquals(0L, first.previousCount)
            assertEquals(400L, first.newCount)
            assertFalse(first.newlyCompleted)
            assertEquals(0L, first.bonusAwardedNow)

            val second = db.recordDelivery(playerId, "WHEAT", 650, 1_000L, 500L, 200L)
            assertEquals(400L, second.previousCount)
            assertEquals(1_050L, second.newCount)
            assertTrue(second.newlyCompleted)
            assertEquals(500L, second.bonusAwardedNow)

            // Subsequent deliveries after completion must NOT grant the bonus again
            val third = db.recordDelivery(playerId, "WHEAT", 500, 1_000L, 500L, 300L)
            assertEquals(1_050L, third.previousCount)
            assertEquals(1_550L, third.newCount)
            assertFalse(third.newlyCompleted)
            assertEquals(0L, third.bonusAwardedNow)

            val record = db.getPlayerRecords(playerId)["WHEAT"]!!
            assertEquals(1_550L, record.deliveredCount)
            assertTrue(record.completed)
            assertEquals(200L, record.completedAtEpochSec)
            assertEquals(500L, record.bonusAwarded)

            val summary = db.getPlayerSummary(playerId)
            assertEquals(1, summary.startedMaterials)
            assertEquals(1, summary.completedMaterials)
            assertEquals(1_550L, summary.totalDeliveredItems)
            assertEquals(500L, summary.totalBonusGold)
        }
    }
}
