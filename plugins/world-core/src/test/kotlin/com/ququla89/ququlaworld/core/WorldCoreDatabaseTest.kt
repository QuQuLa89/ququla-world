package com.ququla89.ququlaworld.core

import com.ququla89.ququlaworld.core.storage.ChestPos
import com.ququla89.ququlaworld.core.storage.DonationDbResult
import com.ququla89.ququlaworld.core.storage.MedalPurchaseDbResult
import com.ququla89.ququlaworld.core.storage.RankUpgradeDbResult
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

    @Test
    fun `nobility rank upgrade validates balance and expected current level atomically`() {
        val playerId = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("nobility.db").toFile()).use { db ->
            db.addPoints(playerId, 1_000L)

            val failBalance = db.upgradeNobilityRank(playerId, 0, 1, 1_500L, "QuQuLa89", 100L)
            assertTrue(failBalance is RankUpgradeDbResult.InsufficientPoints)
            assertEquals(1_000L, db.getPoints(playerId))
            assertEquals(0, db.getPlayerNobility(playerId).rankLevel)

            val ok = db.upgradeNobilityRank(playerId, 0, 1, 500L, "QuQuLa89", 101L)
            assertEquals(RankUpgradeDbResult.Success(1, 500L), ok)
            assertEquals(1, db.getPlayerNobility(playerId).rankLevel)

            val mismatch = db.upgradeNobilityRank(playerId, 0, 1, 500L, "QuQuLa89", 102L)
            assertEquals(RankUpgradeDbResult.RankMismatch(1), mismatch)
            assertEquals(500L, db.getPoints(playerId))
        }
    }

    @Test
    fun `medal purchase prevents duplicates checks balance and guards equip`() {
        val playerId = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("medals.db").toFile()).use { db ->
            assertFalse(db.setEquippedMedal(playerId, "bronze_crest", 100L))

            db.addPoints(playerId, 1_200L)
            val fail = db.purchaseMedal(playerId, "silver_lion", 5_000L, "QuQuLa89", 101L)
            assertTrue(fail is MedalPurchaseDbResult.InsufficientPoints)

            val ok = db.purchaseMedal(playerId, "bronze_crest", 1_000L, "QuQuLa89", 102L)
            assertEquals(MedalPurchaseDbResult.Success("bronze_crest", 200L), ok)

            val dup = db.purchaseMedal(playerId, "bronze_crest", 1_000L, "QuQuLa89", 103L)
            assertEquals(MedalPurchaseDbResult.AlreadyOwned, dup)
            assertEquals(200L, db.getPoints(playerId))

            assertTrue(db.setEquippedMedal(playerId, "bronze_crest", 104L))
            assertEquals("bronze_crest", db.getPlayerNobility(playerId).equippedMedalId)
            assertTrue(db.setEquippedMedal(playerId, null, 105L))
            assertNull(db.getPlayerNobility(playerId).equippedMedalId)
        }
    }

    @Test
    fun `donation triggers event carries over pool extends active event and ranks donors`() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("donation.db").toFile()).use { db ->
            db.addPoints(alice, 2_000L)
            db.addPoints(bob, 1_000L)

            val first =
                db.donateToKingdom(
                    playerId = alice,
                    playerName = "Alice",
                    amount = 1_200L,
                    goalPoints = 1_000L,
                    eventDurationSeconds = 7_200L,
                    eventId = "worldcore:kingdom_thanksgiving",
                    nowEpochSec = 10_000L,
                ) as DonationDbResult.Success
            assertEquals(800L, first.newBalance)
            assertEquals(200L, first.currentPool)
            assertEquals(1, first.eventTriggeredCount)
            assertEquals(17_200L, first.eventEndsAtEpochSec)

            val second =
                db.donateToKingdom(
                    playerId = bob,
                    playerName = "Bob",
                    amount = 900L,
                    goalPoints = 1_000L,
                    eventDurationSeconds = 7_200L,
                    eventId = "worldcore:kingdom_thanksgiving",
                    nowEpochSec = 10_500L,
                ) as DonationDbResult.Success
            assertEquals(100L, second.newBalance)
            assertEquals(100L, second.currentPool)
            assertEquals(1, second.eventTriggeredCount)
            assertEquals(24_400L, second.eventEndsAtEpochSec)

            val ranking = db.getTopDonors(5)
            assertEquals(listOf("Alice", "Bob"), ranking.map { it.playerName })
            assertEquals(listOf(1_200L, 900L), ranking.map { it.totalDonated })

            val fail =
                db.donateToKingdom(
                    playerId = bob,
                    playerName = "Bob",
                    amount = 500L,
                    goalPoints = 1_000L,
                    eventDurationSeconds = 7_200L,
                    eventId = "worldcore:kingdom_thanksgiving",
                    nowEpochSec = 10_600L,
                )
            assertTrue(fail is DonationDbResult.InsufficientPoints)
        }
    }
}
