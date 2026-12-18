package com.ququla89.ququlaworld.core

import com.ququla89.ququlaworld.core.storage.ChestPos
import com.ququla89.ququlaworld.core.storage.WorldCoreDatabase
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldCoreDatabaseTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `starter chest grant succeeds once per player`() {
        val playerId = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("test.db").toFile()).use { db ->
            assertTrue(db.claimStarterChestGrant(playerId))
            assertFalse(db.claimStarterChestGrant(playerId))
        }
    }

    @Test
    fun `add and deduct points clamp balance at zero`() {
        val playerId = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("test.db").toFile()).use { db ->
            assertEquals(0L, db.getPoints(playerId))
            assertEquals(120L, db.addPoints(playerId, 120L))
            assertEquals(70L, db.deductPoints(playerId, 50L))
            assertEquals(0L, db.deductPoints(playerId, 999L))
            assertEquals(0L, db.getPoints(playerId))
        }
    }

    @Test
    fun `delivery chest positions persist and delete cleanly`() {
        val ownerId = UUID.randomUUID()
        val pos1 = ChestPos("world", 10, 64, -20)
        val pos2 = ChestPos("world", 11, 64, -20)

        WorldCoreDatabase(tempDir.resolve("test.db").toFile()).use { db ->
            db.saveDeliveryChest(pos1, ownerId, 1_000L)
            db.saveDeliveryChest(pos2, ownerId, 1_001L)

            val loaded = db.loadAllDeliveryChests()
            assertEquals(2, loaded.size)
            assertEquals(ownerId, loaded[pos1])
            assertEquals(ownerId, loaded[pos2])

            assertTrue(db.deleteDeliveryChest(pos1))
            assertFalse(db.deleteDeliveryChest(pos1))
            assertEquals(mapOf(pos2 to ownerId), db.loadAllDeliveryChests())
        }
    }

    @Test
    fun `pending deliveries settle only when due and never settle twice`() {
        val playerId = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("test.db").toFile()).use { db ->
            db.createPendingDeliveryAndRecordStats(
                playerId = playerId,
                points = 50L,
                itemCount = 10,
                summary = "WHEATx10",
                createdAt = 1_000L,
                deliverAt = 2_000L,
                categoryCounts = mapOf("WHEAT" to 10L),
            )
            db.createPendingDeliveryAndRecordStats(
                playerId = playerId,
                points = 80L,
                itemCount = 20,
                summary = "COBBLESTONEx20",
                createdAt = 1_000L,
                deliverAt = 5_000L,
                categoryCounts = mapOf("COBBLESTONE" to 20L),
            )

            assertEquals(30L, db.getTotalDeliveredItems(playerId))
            assertEquals(10L, db.getDeliveryStat(playerId, "WHEAT"))
            assertEquals(20L, db.getDeliveryStat(playerId, "COBBLESTONE"))

            // Not due yet
            assertNull(db.settleDueDeliveriesForPlayer(playerId, 1_999L))
            val beforeSummary = db.getPendingSummary(playerId)
            assertEquals(2, beforeSummary.count)
            assertEquals(130L, beforeSummary.totalPoints)
            assertEquals(2_000L, beforeSummary.nextDeliveryAtEpochSec)

            // First delivery due
            val firstBatch = db.settleDueDeliveriesForPlayer(playerId, 2_000L)
            assertNotNull(firstBatch)
            assertEquals(50L, firstBatch.totalPoints)
            assertEquals(1, firstBatch.deliveryCount)
            assertEquals(50L, firstBatch.newBalance)

            // No duplicate settlement at same timestamp
            assertNull(db.settleDueDeliveriesForPlayer(playerId, 2_000L))

            // Second delivery due
            val secondBatch = db.settleDueDeliveriesForPlayer(playerId, 5_000L)
            assertNotNull(secondBatch)
            assertEquals(80L, secondBatch.totalPoints)
            assertEquals(130L, secondBatch.newBalance)

            val afterSummary = db.getPendingSummary(playerId)
            assertEquals(0, afterSummary.count)
            assertEquals(0L, afterSummary.totalPoints)
            assertNull(afterSummary.nextDeliveryAtEpochSec)
        }
    }

    @Test
    fun `unlockAchievement ignores duplicates`() {
        val playerId = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("test.db").toFile()).use { db ->
            assertTrue(db.unlockAchievement(playerId, "worldcore:first_delivery", 100L))
            assertFalse(db.unlockAchievement(playerId, "worldcore:first_delivery", 200L))
            assertEquals(setOf("worldcore:first_delivery"), db.getUnlockedAchievements(playerId))
        }
    }
}
