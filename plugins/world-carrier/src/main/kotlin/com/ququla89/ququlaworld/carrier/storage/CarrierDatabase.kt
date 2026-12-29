package com.ququla89.ququlaworld.carrier.storage

import org.bukkit.entity.EntityType
import org.sqlite.JDBC
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.util.Properties
import java.util.UUID

enum class CapturedMobStatus {
    STORED,
    RELEASED,
    DELIVERED,
}

data class CapturedMobRecord(
    val carrierUid: String,
    val entityType: EntityType,
    val snapshotSnbt: String,
    val capturedBy: UUID,
    val capturedAtEpochSec: Long,
    val status: CapturedMobStatus,
    val updatedAtEpochSec: Long,
)

data class MobDeliveryRecord(
    val playerId: UUID,
    val entityType: EntityType,
    val deliveredCount: Long,
    val totalPoints: Long,
    val firstDeliveredAtEpochSec: Long,
    val lastDeliveredAtEpochSec: Long,
)

data class PlayerCarrierSummary(
    val deliveredSpeciesCount: Int,
    val totalDeliveredMobs: Long,
    val totalEarnedPoints: Long,
)

class CarrierDatabase(dbFile: File) : Closeable {
    private val connection: Connection
    private val lock = Any()

    init {
        dbFile.parentFile?.mkdirs()
        val jdbc = JDBC()
        connection =
            jdbc.connect("jdbc:sqlite:${dbFile.absolutePath}", Properties())
                ?: error("Failed to open SQLite connection for ${dbFile.absolutePath}")
        connection.autoCommit = true
        connection.createStatement().use { stmt ->
            stmt.execute("PRAGMA journal_mode = WAL")
            stmt.execute("PRAGMA synchronous = NORMAL")
            stmt.execute("PRAGMA busy_timeout = 5000")
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS captured_mobs (
                    carrier_uid TEXT PRIMARY KEY,
                    entity_type TEXT NOT NULL,
                    snapshot_snbt TEXT NOT NULL,
                    captured_by TEXT NOT NULL,
                    captured_at INTEGER NOT NULL,
                    status TEXT NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS player_mob_deliveries (
                    player_uuid TEXT NOT NULL,
                    entity_type TEXT NOT NULL,
                    delivered_count INTEGER NOT NULL DEFAULT 0,
                    total_points INTEGER NOT NULL DEFAULT 0,
                    first_delivered_at INTEGER NOT NULL,
                    last_delivered_at INTEGER NOT NULL,
                    PRIMARY KEY (player_uuid, entity_type)
                )
                """.trimIndent(),
            )
        }
    }

    fun saveCapturedMob(record: CapturedMobRecord) {
        synchronized(lock) {
            connection
                .prepareStatement(
                    """
                    INSERT INTO captured_mobs (
                        carrier_uid, entity_type, snapshot_snbt, captured_by, captured_at, status, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, record.carrierUid)
                    stmt.setString(2, record.entityType.name)
                    stmt.setString(3, record.snapshotSnbt)
                    stmt.setString(4, record.capturedBy.toString())
                    stmt.setLong(5, record.capturedAtEpochSec)
                    stmt.setString(6, record.status.name)
                    stmt.setLong(7, record.updatedAtEpochSec)
                    stmt.executeUpdate()
                }
        }
    }

    fun findStoredMob(carrierUid: String): CapturedMobRecord? = synchronized(lock) {
        queryByUid(carrierUid)?.takeIf { it.status == CapturedMobStatus.STORED }
    }

    fun claimForRelease(carrierUid: String, nowEpochSec: Long): CapturedMobRecord? = synchronized(lock) {
        inTransaction {
            val updatedRows =
                connection
                    .prepareStatement(
                        """
                            UPDATE captured_mobs
                            SET status = ?, updated_at = ?
                            WHERE carrier_uid = ? AND status = ?
                        """.trimIndent(),
                    ).use { stmt ->
                        stmt.setString(1, CapturedMobStatus.RELEASED.name)
                        stmt.setLong(2, nowEpochSec)
                        stmt.setString(3, carrierUid)
                        stmt.setString(4, CapturedMobStatus.STORED.name)
                        stmt.executeUpdate()
                    }
            if (updatedRows != 1) {
                null
            } else {
                queryByUid(carrierUid)
            }
        }
    }

    fun revertRelease(carrierUid: String, nowEpochSec: Long): Boolean = synchronized(lock) {
        val updatedRows =
            connection
                .prepareStatement(
                    """
                        UPDATE captured_mobs
                        SET status = ?, updated_at = ?
                        WHERE carrier_uid = ? AND status = ?
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, CapturedMobStatus.STORED.name)
                    stmt.setLong(2, nowEpochSec)
                    stmt.setString(3, carrierUid)
                    stmt.setString(4, CapturedMobStatus.RELEASED.name)
                    stmt.executeUpdate()
                }
        updatedRows == 1
    }

    fun clearReleasedSnapshot(carrierUid: String, nowEpochSec: Long): Boolean = synchronized(lock) {
        val updatedRows =
            connection
                .prepareStatement(
                    """
                        UPDATE captured_mobs
                        SET snapshot_snbt = '', updated_at = ?
                        WHERE carrier_uid = ? AND status = ?
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setLong(1, nowEpochSec)
                    stmt.setString(2, carrierUid)
                    stmt.setString(3, CapturedMobStatus.RELEASED.name)
                    stmt.executeUpdate()
                }
        updatedRows == 1
    }

    fun markDeliveredAndRecordStats(carrierUid: String, playerId: UUID, points: Long, nowEpochSec: Long): EntityType? =
        synchronized(lock) {
            inTransaction {
                val storedRecord = queryByUid(carrierUid) ?: return@inTransaction null
                if (storedRecord.status != CapturedMobStatus.STORED) {
                    return@inTransaction null
                }
                val updatedRows =
                    connection
                        .prepareStatement(
                            """
                            UPDATE captured_mobs
                            SET status = ?, snapshot_snbt = '', updated_at = ?
                            WHERE carrier_uid = ? AND status = ?
                            """.trimIndent(),
                        ).use { stmt ->
                            stmt.setString(1, CapturedMobStatus.DELIVERED.name)
                            stmt.setLong(2, nowEpochSec)
                            stmt.setString(3, carrierUid)
                            stmt.setString(4, CapturedMobStatus.STORED.name)
                            stmt.executeUpdate()
                        }
                if (updatedRows != 1) {
                    null
                } else {
                    connection
                        .prepareStatement(
                            """
                            INSERT INTO player_mob_deliveries (
                                player_uuid, entity_type, delivered_count, total_points, first_delivered_at, last_delivered_at
                            ) VALUES (?, ?, 1, ?, ?, ?)
                            ON CONFLICT(player_uuid, entity_type) DO UPDATE SET
                                delivered_count = delivered_count + 1,
                                total_points = total_points + excluded.total_points,
                                last_delivered_at = excluded.last_delivered_at
                            """.trimIndent(),
                        ).use { stmt ->
                            stmt.setString(1, playerId.toString())
                            stmt.setString(2, storedRecord.entityType.name)
                            stmt.setLong(3, points)
                            stmt.setLong(4, nowEpochSec)
                            stmt.setLong(5, nowEpochSec)
                            stmt.executeUpdate()
                        }
                    storedRecord.entityType
                }
            }
        }

    fun getPlayerDeliveries(playerId: UUID): Map<EntityType, MobDeliveryRecord> = synchronized(lock) {
        val result = LinkedHashMap<EntityType, MobDeliveryRecord>()
        connection
            .prepareStatement(
                """
                    SELECT player_uuid, entity_type, delivered_count, total_points, first_delivered_at, last_delivered_at
                    FROM player_mob_deliveries
                    WHERE player_uuid = ?
                    ORDER BY entity_type ASC
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, playerId.toString())
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        val entityType = parseEntityType(rs.getString("entity_type")) ?: continue
                        val record =
                            MobDeliveryRecord(
                                playerId = UUID.fromString(rs.getString("player_uuid")),
                                entityType = entityType,
                                deliveredCount = rs.getLong("delivered_count"),
                                totalPoints = rs.getLong("total_points"),
                                firstDeliveredAtEpochSec = rs.getLong("first_delivered_at"),
                                lastDeliveredAtEpochSec = rs.getLong("last_delivered_at"),
                            )
                        result[entityType] = record
                    }
                }
            }
        result
    }

    fun getPlayerSummary(playerId: UUID): PlayerCarrierSummary = synchronized(lock) {
        connection
            .prepareStatement(
                """
                    SELECT COUNT(*) AS species_count,
                           COALESCE(SUM(delivered_count), 0) AS total_mobs,
                           COALESCE(SUM(total_points), 0) AS total_points
                    FROM player_mob_deliveries
                    WHERE player_uuid = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, playerId.toString())
                stmt.executeQuery().use { rs ->
                    if (rs.next()) {
                        PlayerCarrierSummary(
                            deliveredSpeciesCount = rs.getInt("species_count"),
                            totalDeliveredMobs = rs.getLong("total_mobs"),
                            totalEarnedPoints = rs.getLong("total_points"),
                        )
                    } else {
                        PlayerCarrierSummary(0, 0L, 0L)
                    }
                }
            }
    }

    override fun close() {
        synchronized(lock) {
            if (!connection.isClosed) {
                connection.close()
            }
        }
    }

    private fun <T> inTransaction(block: () -> T): T {
        val previousAutoCommit = connection.autoCommit
        connection.autoCommit = false
        try {
            val result = block()
            connection.commit()
            return result
        } catch (e: Exception) {
            try {
                connection.rollback()
            } catch (_: Exception) {
            }
            throw e
        } finally {
            try {
                connection.autoCommit = previousAutoCommit
            } catch (_: Exception) {
            }
        }
    }

    private fun queryByUid(carrierUid: String): CapturedMobRecord? = connection
        .prepareStatement(
            """
                SELECT carrier_uid, entity_type, snapshot_snbt, captured_by, captured_at, status, updated_at
                FROM captured_mobs
                WHERE carrier_uid = ?
            """.trimIndent(),
        ).use { stmt ->
            stmt.setString(1, carrierUid)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return null
                val entityType = parseEntityType(rs.getString("entity_type")) ?: return null
                val status = parseStatus(rs.getString("status"))
                CapturedMobRecord(
                    carrierUid = rs.getString("carrier_uid"),
                    entityType = entityType,
                    snapshotSnbt = rs.getString("snapshot_snbt"),
                    capturedBy = UUID.fromString(rs.getString("captured_by")),
                    capturedAtEpochSec = rs.getLong("captured_at"),
                    status = status,
                    updatedAtEpochSec = rs.getLong("updated_at"),
                )
            }
        }

    private fun parseEntityType(raw: String?): EntityType? {
        if (raw.isNullOrBlank()) return null
        return try {
            EntityType.valueOf(raw)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun parseStatus(raw: String?): CapturedMobStatus =
        CapturedMobStatus.entries.firstOrNull { it.name == raw } ?: CapturedMobStatus.RELEASED
}
