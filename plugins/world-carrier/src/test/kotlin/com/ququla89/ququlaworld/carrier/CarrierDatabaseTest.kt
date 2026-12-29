package com.ququla89.ququlaworld.carrier

import com.ququla89.ququlaworld.carrier.storage.CapturedMobRecord
import com.ququla89.ququlaworld.carrier.storage.CapturedMobStatus
import com.ququla89.ququlaworld.carrier.storage.CarrierDatabase
import org.bukkit.entity.EntityType
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CarrierDatabaseTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `claimForRelease is atomic and revertRelease restores STORED state`() {
        val playerId = UUID.randomUUID()
        CarrierDatabase(tempDir.resolve("carrier-release.db").toFile()).use { db ->
            val uid = UUID.randomUUID().toString()
            db.saveCapturedMob(
                CapturedMobRecord(
                    carrierUid = uid,
                    entityType = EntityType.WOLF,
                    snapshotSnbt = "{id:\"minecraft:wolf\",Health:14.0f}",
                    capturedBy = playerId,
                    capturedAtEpochSec = 100L,
                    status = CapturedMobStatus.STORED,
                    updatedAtEpochSec = 100L,
                ),
            )

            assertNotNull(db.findStoredMob(uid))

            val claimed = db.claimForRelease(uid, 200L)
            assertNotNull(claimed)
            assertEquals(CapturedMobStatus.RELEASED, claimed.status)
            assertNull(db.findStoredMob(uid))
            assertNull(db.claimForRelease(uid, 210L))

            assertTrue(db.revertRelease(uid, 220L))
            assertFalse(db.revertRelease(uid, 230L))
            assertNotNull(db.findStoredMob(uid))
        }
    }

    @Test
    fun `markDeliveredAndRecordStats updates delivery stats once per carrier uid`() {
        val playerId = UUID.randomUUID()
        CarrierDatabase(tempDir.resolve("carrier-deliver.db").toFile()).use { db ->
            val uid1 = UUID.randomUUID().toString()
            val uid2 = UUID.randomUUID().toString()
            db.saveCapturedMob(
                CapturedMobRecord(
                    carrierUid = uid1,
                    entityType = EntityType.VILLAGER,
                    snapshotSnbt = "{id:\"minecraft:villager\"}",
                    capturedBy = playerId,
                    capturedAtEpochSec = 100L,
                    status = CapturedMobStatus.STORED,
                    updatedAtEpochSec = 100L,
                ),
            )
            db.saveCapturedMob(
                CapturedMobRecord(
                    carrierUid = uid2,
                    entityType = EntityType.VILLAGER,
                    snapshotSnbt = "{id:\"minecraft:villager\"}",
                    capturedBy = playerId,
                    capturedAtEpochSec = 110L,
                    status = CapturedMobStatus.STORED,
                    updatedAtEpochSec = 110L,
                ),
            )

            assertEquals(EntityType.VILLAGER, db.markDeliveredAndRecordStats(uid1, playerId, 150L, 200L))
            // Duplicate call for the same UID must not double-count
            assertNull(db.markDeliveredAndRecordStats(uid1, playerId, 150L, 210L))
            assertNull(db.claimForRelease(uid1, 220L))

            assertEquals(EntityType.VILLAGER, db.markDeliveredAndRecordStats(uid2, playerId, 150L, 230L))

            val deliveries = db.getPlayerDeliveries(playerId)
            val villager = assertNotNull(deliveries[EntityType.VILLAGER])
            assertEquals(2L, villager.deliveredCount)
            assertEquals(300L, villager.totalPoints)

            val summary = db.getPlayerSummary(playerId)
            assertEquals(1, summary.deliveredSpeciesCount)
            assertEquals(2L, summary.totalDeliveredMobs)
            assertEquals(300L, summary.totalEarnedPoints)
        }
    }

    @Test
    fun `clearReleasedSnapshot and markDeliveredAndRecordStats wipe snapshot_snbt`() {
        val playerId = UUID.randomUUID()
        val dbFile = tempDir.resolve("carrier-wipe.db").toFile()
        CarrierDatabase(dbFile).use { db ->
            val releasedUid = UUID.randomUUID().toString()
            val deliveredUid = UUID.randomUUID().toString()
            db.saveCapturedMob(
                CapturedMobRecord(
                    carrierUid = releasedUid,
                    entityType = EntityType.SHEEP,
                    snapshotSnbt = "{id:\"minecraft:sheep\"}",
                    capturedBy = playerId,
                    capturedAtEpochSec = 100L,
                    status = CapturedMobStatus.STORED,
                    updatedAtEpochSec = 100L,
                ),
            )
            db.saveCapturedMob(
                CapturedMobRecord(
                    carrierUid = deliveredUid,
                    entityType = EntityType.COW,
                    snapshotSnbt = "{id:\"minecraft:cow\"}",
                    capturedBy = playerId,
                    capturedAtEpochSec = 100L,
                    status = CapturedMobStatus.STORED,
                    updatedAtEpochSec = 100L,
                ),
            )

            assertNotNull(db.claimForRelease(releasedUid, 200L))
            assertTrue(db.clearReleasedSnapshot(releasedUid, 210L))
            assertEquals(EntityType.COW, db.markDeliveredAndRecordStats(deliveredUid, playerId, 100L, 220L))

            java.sql.DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
                conn.prepareStatement("SELECT carrier_uid, snapshot_snbt FROM captured_mobs").use { stmt ->
                    stmt.executeQuery().use { rs ->
                        val values = mutableMapOf<String, String>()
                        while (rs.next()) {
                            values[rs.getString("carrier_uid")] = rs.getString("snapshot_snbt")
                        }
                        assertEquals("", values[releasedUid])
                        assertEquals("", values[deliveredUid])
                    }
                }
            }
        }
    }
}
