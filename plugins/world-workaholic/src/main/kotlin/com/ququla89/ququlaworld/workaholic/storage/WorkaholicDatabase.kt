package com.ququla89.ququlaworld.workaholic.storage

import org.sqlite.JDBC
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.util.Properties
import java.util.UUID

data class WorkaholicProgressRecord(
    val playerId: UUID,
    val materialName: String,
    val deliveredCount: Long,
    val completed: Boolean,
    val completedAtEpochSec: Long?,
    val bonusAwarded: Long,
)

data class WorkaholicRecordOutcome(
    val previousCount: Long,
    val newCount: Long,
    val newlyCompleted: Boolean,
    val bonusAwardedNow: Long,
)

data class WorkaholicPlayerSummary(
    val startedMaterials: Int,
    val completedMaterials: Int,
    val totalDeliveredItems: Long,
    val totalBonusGold: Long,
)

class WorkaholicDatabase(dbFile: File) : Closeable {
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
                CREATE TABLE IF NOT EXISTS player_workaholic_progress (
                    player_uuid TEXT NOT NULL,
                    material TEXT NOT NULL,
                    delivered_count INTEGER NOT NULL DEFAULT 0,
                    completed INTEGER NOT NULL DEFAULT 0,
                    completed_at INTEGER,
                    bonus_awarded INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (player_uuid, material)
                )
                """.trimIndent(),
            )
        }
    }

    fun recordDelivery(
        playerId: UUID,
        materialName: String,
        deltaCount: Int,
        targetCount: Long,
        bonusGold: Long,
        nowEpochSec: Long,
    ): WorkaholicRecordOutcome = synchronized(lock) {
        require(deltaCount > 0) { "deltaCount must be positive: $deltaCount" }
        val uuid = playerId.toString()
        val prevAutoCommit = connection.autoCommit
        connection.autoCommit = false
        try {
            var previousCount = 0L
            var previousCompleted = false
            connection
                .prepareStatement(
                    """
                    SELECT delivered_count, completed
                    FROM player_workaholic_progress
                    WHERE player_uuid = ? AND material = ?
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, uuid)
                    stmt.setString(2, materialName)
                    stmt.executeQuery().use { rs ->
                        if (rs.next()) {
                            previousCount = rs.getLong("delivered_count")
                            previousCompleted = rs.getInt("completed") != 0
                        }
                    }
                }

            val newCount = previousCount + deltaCount.toLong()
            val newlyCompleted = !previousCompleted && newCount >= targetCount
            val completedFlag = if (previousCompleted || newlyCompleted) 1 else 0
            val bonusNow = if (newlyCompleted) bonusGold.coerceAtLeast(0L) else 0L

            if (previousCount == 0L && !previousCompleted) {
                connection
                    .prepareStatement(
                        """
                        INSERT INTO player_workaholic_progress
                            (player_uuid, material, delivered_count, completed, completed_at, bonus_awarded)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                    ).use { stmt ->
                        stmt.setString(1, uuid)
                        stmt.setString(2, materialName)
                        stmt.setLong(3, newCount)
                        stmt.setInt(4, completedFlag)
                        if (newlyCompleted) {
                            stmt.setLong(5, nowEpochSec)
                        } else {
                            stmt.setNull(5, java.sql.Types.INTEGER)
                        }
                        stmt.setLong(6, bonusNow)
                        stmt.executeUpdate()
                    }
            } else {
                connection
                    .prepareStatement(
                        """
                        UPDATE player_workaholic_progress
                        SET delivered_count = ?,
                            completed = ?,
                            completed_at = CASE WHEN ? = 1 THEN ? ELSE completed_at END,
                            bonus_awarded = CASE WHEN ? = 1 THEN ? ELSE bonus_awarded END
                        WHERE player_uuid = ? AND material = ?
                        """.trimIndent(),
                    ).use { stmt ->
                        val newlyFlag = if (newlyCompleted) 1 else 0
                        stmt.setLong(1, newCount)
                        stmt.setInt(2, completedFlag)
                        stmt.setInt(3, newlyFlag)
                        stmt.setLong(4, nowEpochSec)
                        stmt.setInt(5, newlyFlag)
                        stmt.setLong(6, bonusNow)
                        stmt.setString(7, uuid)
                        stmt.setString(8, materialName)
                        stmt.executeUpdate()
                    }
            }

            connection.commit()
            WorkaholicRecordOutcome(
                previousCount = previousCount,
                newCount = newCount,
                newlyCompleted = newlyCompleted,
                bonusAwardedNow = bonusNow,
            )
        } catch (e: Exception) {
            try {
                connection.rollback()
            } catch (_: Exception) {
                // Keep original exception
            }
            throw e
        } finally {
            connection.autoCommit = prevAutoCommit
        }
    }

    fun getPlayerRecords(playerId: UUID): Map<String, WorkaholicProgressRecord> = synchronized(lock) {
        val result = LinkedHashMap<String, WorkaholicProgressRecord>()
        connection
            .prepareStatement(
                """
                SELECT material, delivered_count, completed, completed_at, bonus_awarded
                FROM player_workaholic_progress
                WHERE player_uuid = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, playerId.toString())
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        val material = rs.getString("material")
                        val rawCompletedAt = rs.getLong("completed_at")
                        val completedAt = if (rs.wasNull()) null else rawCompletedAt
                        result[material] =
                            WorkaholicProgressRecord(
                                playerId = playerId,
                                materialName = material,
                                deliveredCount = rs.getLong("delivered_count"),
                                completed = rs.getInt("completed") != 0,
                                completedAtEpochSec = completedAt,
                                bonusAwarded = rs.getLong("bonus_awarded"),
                            )
                    }
                }
            }
        result
    }

    fun getPlayerSummary(playerId: UUID): WorkaholicPlayerSummary = synchronized(lock) {
        connection
            .prepareStatement(
                """
                SELECT
                    COUNT(*) AS started_count,
                    COALESCE(SUM(CASE WHEN completed = 1 THEN 1 ELSE 0 END), 0) AS completed_count,
                    COALESCE(SUM(delivered_count), 0) AS total_delivered,
                    COALESCE(SUM(bonus_awarded), 0) AS total_bonus
                FROM player_workaholic_progress
                WHERE player_uuid = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, playerId.toString())
                stmt.executeQuery().use { rs ->
                    if (rs.next()) {
                        WorkaholicPlayerSummary(
                            startedMaterials = rs.getInt("started_count"),
                            completedMaterials = rs.getInt("completed_count"),
                            totalDeliveredItems = rs.getLong("total_delivered"),
                            totalBonusGold = rs.getLong("total_bonus"),
                        )
                    } else {
                        WorkaholicPlayerSummary(0, 0, 0L, 0L)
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
}
