package com.ququla89.ququlaworld.core.storage

import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement
import java.util.UUID

data class ChestPos(
    val world: String,
    val x: Int,
    val y: Int,
    val z: Int,
)

data class PendingSummary(
    val count: Int,
    val totalPoints: Long,
    val nextDeliveryAtEpochSec: Long?,
)

data class SettledBatch(
    val playerId: UUID,
    val totalPoints: Long,
    val deliveryCount: Int,
    val newBalance: Long,
)

class WorldCoreDatabase(
    dbFile: File,
) : Closeable {
    private val lock = Any()
    private val connection: Connection

    init {
        dbFile.parentFile?.mkdirs()
        Class.forName("org.sqlite.JDBC")
        connection = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
        connection.createStatement().use { stmt ->
            stmt.execute("PRAGMA journal_mode=WAL;")
            stmt.execute("PRAGMA busy_timeout=5000;")
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS players (
                    uuid TEXT PRIMARY KEY,
                    points INTEGER NOT NULL DEFAULT 0,
                    total_delivered_items INTEGER NOT NULL DEFAULT 0,
                    starter_chest_granted INTEGER NOT NULL DEFAULT 0
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS delivery_chests (
                    world TEXT NOT NULL,
                    x INTEGER NOT NULL,
                    y INTEGER NOT NULL,
                    z INTEGER NOT NULL,
                    owner_uuid TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    PRIMARY KEY (world, x, y, z)
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS pending_deliveries (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    player_uuid TEXT NOT NULL,
                    points INTEGER NOT NULL,
                    item_count INTEGER NOT NULL,
                    summary TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    deliver_at INTEGER NOT NULL,
                    settled INTEGER NOT NULL DEFAULT 0
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE INDEX IF NOT EXISTS idx_pending_deliveries_player_due
                ON pending_deliveries (player_uuid, settled, deliver_at);
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS player_achievements (
                    player_uuid TEXT NOT NULL,
                    achievement_id TEXT NOT NULL,
                    unlocked_at INTEGER NOT NULL,
                    PRIMARY KEY (player_uuid, achievement_id)
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS player_delivery_stats (
                    player_uuid TEXT NOT NULL,
                    category_key TEXT NOT NULL,
                    total_count INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (player_uuid, category_key)
                );
                """.trimIndent(),
            )
        }
    }

    fun ensurePlayer(playerId: UUID) {
        synchronized(lock) {
            ensurePlayerInternal(playerId)
        }
    }

    fun claimStarterChestGrant(playerId: UUID): Boolean =
        synchronized(lock) {
            inTransaction {
                ensurePlayerInternal(playerId)
                val updated =
                    connection
                        .prepareStatement(
                            """
                            UPDATE players
                            SET starter_chest_granted = 1
                            WHERE uuid = ? AND starter_chest_granted = 0
                            """.trimIndent(),
                        ).use { ps ->
                            ps.setString(1, playerId.toString())
                            ps.executeUpdate()
                        }
                updated > 0
            }
        }

    fun getPoints(playerId: UUID): Long =
        synchronized(lock) {
            ensurePlayerInternal(playerId)
            getPointsInternal(playerId)
        }

    fun addPoints(
        playerId: UUID,
        delta: Long,
    ): Long =
        synchronized(lock) {
            require(delta >= 0L) { "delta must be non-negative: $delta" }
            inTransaction {
                ensurePlayerInternal(playerId)
                if (delta > 0L) {
                    connection.prepareStatement("UPDATE players SET points = points + ? WHERE uuid = ?").use { ps ->
                        ps.setLong(1, delta)
                        ps.setString(2, playerId.toString())
                        ps.executeUpdate()
                    }
                }
                getPointsInternal(playerId)
            }
        }

    fun deductPoints(
        playerId: UUID,
        amount: Long,
    ): Long =
        synchronized(lock) {
            require(amount >= 0L) { "amount must be non-negative: $amount" }
            inTransaction {
                ensurePlayerInternal(playerId)
                if (amount > 0L) {
                    connection
                        .prepareStatement(
                            "UPDATE players SET points = MAX(0, points - ?) WHERE uuid = ?",
                        ).use { ps ->
                            ps.setLong(1, amount)
                            ps.setString(2, playerId.toString())
                            ps.executeUpdate()
                        }
                }
                getPointsInternal(playerId)
            }
        }

    fun loadAllDeliveryChests(): Map<ChestPos, UUID> =
        synchronized(lock) {
            val result = linkedMapOf<ChestPos, UUID>()
            connection
                .prepareStatement(
                    "SELECT world, x, y, z, owner_uuid FROM delivery_chests",
                ).use { ps ->
                    ps.executeQuery().use { rs ->
                        while (rs.next()) {
                            val pos =
                                ChestPos(
                                    world = rs.getString("world"),
                                    x = rs.getInt("x"),
                                    y = rs.getInt("y"),
                                    z = rs.getInt("z"),
                                )
                            result[pos] = UUID.fromString(rs.getString("owner_uuid"))
                        }
                    }
                }
            result
        }

    fun saveDeliveryChest(
        pos: ChestPos,
        ownerId: UUID,
        createdAt: Long,
    ) {
        synchronized(lock) {
            connection
                .prepareStatement(
                    """
                    INSERT INTO delivery_chests (world, x, y, z, owner_uuid, created_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT(world, x, y, z) DO UPDATE SET
                        owner_uuid = excluded.owner_uuid,
                        created_at = excluded.created_at
                    """.trimIndent(),
                ).use { ps ->
                    ps.setString(1, pos.world)
                    ps.setInt(2, pos.x)
                    ps.setInt(3, pos.y)
                    ps.setInt(4, pos.z)
                    ps.setString(5, ownerId.toString())
                    ps.setLong(6, createdAt)
                    ps.executeUpdate()
                }
        }
    }

    fun deleteDeliveryChest(pos: ChestPos): Boolean =
        synchronized(lock) {
            connection
                .prepareStatement(
                    "DELETE FROM delivery_chests WHERE world = ? AND x = ? AND y = ? AND z = ?",
                ).use { ps ->
                    ps.setString(1, pos.world)
                    ps.setInt(2, pos.x)
                    ps.setInt(3, pos.y)
                    ps.setInt(4, pos.z)
                    ps.executeUpdate() > 0
                }
        }

    fun createPendingDeliveryAndRecordStats(
        playerId: UUID,
        points: Long,
        itemCount: Int,
        summary: String,
        createdAt: Long,
        deliverAt: Long,
        categoryCounts: Map<String, Long>,
    ): Long =
        synchronized(lock) {
            inTransaction {
                ensurePlayerInternal(playerId)
                val deliveryId =
                    connection
                        .prepareStatement(
                            """
                            INSERT INTO pending_deliveries (player_uuid, points, item_count, summary, created_at, deliver_at, settled)
                            VALUES (?, ?, ?, ?, ?, ?, 0)
                            """.trimIndent(),
                            Statement.RETURN_GENERATED_KEYS,
                        ).use { ps ->
                            ps.setString(1, playerId.toString())
                            ps.setLong(2, points)
                            ps.setInt(3, itemCount)
                            ps.setString(4, summary)
                            ps.setLong(5, createdAt)
                            ps.setLong(6, deliverAt)
                            ps.executeUpdate()
                            ps.generatedKeys.use { keys ->
                                if (keys.next()) keys.getLong(1) else 0L
                            }
                        }

                connection
                    .prepareStatement(
                        "UPDATE players SET total_delivered_items = total_delivered_items + ? WHERE uuid = ?",
                    ).use { ps ->
                        ps.setLong(1, itemCount.toLong())
                        ps.setString(2, playerId.toString())
                        ps.executeUpdate()
                    }

                if (categoryCounts.isNotEmpty()) {
                    connection
                        .prepareStatement(
                            """
                            INSERT INTO player_delivery_stats (player_uuid, category_key, total_count)
                            VALUES (?, ?, ?)
                            ON CONFLICT(player_uuid, category_key) DO UPDATE SET
                                total_count = player_delivery_stats.total_count + excluded.total_count
                            """.trimIndent(),
                        ).use { ps ->
                            for ((categoryKey, count) in categoryCounts) {
                                if (count <= 0L) continue
                                ps.setString(1, playerId.toString())
                                ps.setString(2, categoryKey)
                                ps.setLong(3, count)
                                ps.addBatch()
                            }
                            ps.executeBatch()
                        }
                }

                deliveryId
            }
        }

    fun settleDueDeliveriesForPlayer(
        playerId: UUID,
        nowEpochSec: Long,
    ): SettledBatch? =
        synchronized(lock) {
            var hasDue = false
            connection
                .prepareStatement(
                    """
                    SELECT 1
                    FROM pending_deliveries
                    WHERE player_uuid = ? AND settled = 0 AND deliver_at <= ?
                    LIMIT 1
                    """.trimIndent(),
                ).use { ps ->
                    ps.setString(1, playerId.toString())
                    ps.setLong(2, nowEpochSec)
                    ps.executeQuery().use { rs ->
                        hasDue = rs.next()
                    }
                }
            if (!hasDue) {
                return@synchronized null
            }

            inTransaction {
                ensurePlayerInternal(playerId)
                var totalPoints = 0L
                var count = 0
                connection
                    .prepareStatement(
                        """
                        SELECT COUNT(*) AS cnt, COALESCE(SUM(points), 0) AS total_pt
                        FROM pending_deliveries
                        WHERE player_uuid = ? AND settled = 0 AND deliver_at <= ?
                        """.trimIndent(),
                    ).use { ps ->
                        ps.setString(1, playerId.toString())
                        ps.setLong(2, nowEpochSec)
                        ps.executeQuery().use { rs ->
                            if (rs.next()) {
                                count = rs.getInt("cnt")
                                totalPoints = rs.getLong("total_pt")
                            }
                        }
                    }

                if (count <= 0) {
                    return@inTransaction null
                }

                connection
                    .prepareStatement(
                        """
                        UPDATE pending_deliveries
                        SET settled = 1
                        WHERE player_uuid = ? AND settled = 0 AND deliver_at <= ?
                        """.trimIndent(),
                    ).use { ps ->
                        ps.setString(1, playerId.toString())
                        ps.setLong(2, nowEpochSec)
                        ps.executeUpdate()
                    }

                if (totalPoints > 0L) {
                    connection.prepareStatement("UPDATE players SET points = points + ? WHERE uuid = ?").use { ps ->
                        ps.setLong(1, totalPoints)
                        ps.setString(2, playerId.toString())
                        ps.executeUpdate()
                    }
                }

                val newBalance = getPointsInternal(playerId)
                SettledBatch(
                    playerId = playerId,
                    totalPoints = totalPoints,
                    deliveryCount = count,
                    newBalance = newBalance,
                )
            }
        }

    fun getDeliveryStat(
        playerId: UUID,
        categoryKey: String,
    ): Long =
        synchronized(lock) {
            connection
                .prepareStatement(
                    "SELECT total_count FROM player_delivery_stats WHERE player_uuid = ? AND category_key = ?",
                ).use { ps ->
                    ps.setString(1, playerId.toString())
                    ps.setString(2, categoryKey)
                    ps.executeQuery().use { rs ->
                        if (rs.next()) rs.getLong("total_count") else 0L
                    }
                }
        }

    fun getTotalDeliveredItems(playerId: UUID): Long =
        synchronized(lock) {
            ensurePlayerInternal(playerId)
            connection.prepareStatement("SELECT total_delivered_items FROM players WHERE uuid = ?").use { ps ->
                ps.setString(1, playerId.toString())
                ps.executeQuery().use { rs ->
                    if (rs.next()) rs.getLong("total_delivered_items") else 0L
                }
            }
        }

    fun unlockAchievement(
        playerId: UUID,
        achievementId: String,
        unlockedAt: Long,
    ): Boolean =
        synchronized(lock) {
            ensurePlayerInternal(playerId)
            connection
                .prepareStatement(
                    """
                    INSERT OR IGNORE INTO player_achievements (player_uuid, achievement_id, unlocked_at)
                    VALUES (?, ?, ?)
                    """.trimIndent(),
                ).use { ps ->
                    ps.setString(1, playerId.toString())
                    ps.setString(2, achievementId)
                    ps.setLong(3, unlockedAt)
                    ps.executeUpdate() > 0
                }
        }

    fun getUnlockedAchievements(playerId: UUID): Set<String> =
        synchronized(lock) {
            val result = linkedSetOf<String>()
            connection
                .prepareStatement(
                    "SELECT achievement_id FROM player_achievements WHERE player_uuid = ? ORDER BY unlocked_at ASC",
                ).use { ps ->
                    ps.setString(1, playerId.toString())
                    ps.executeQuery().use { rs ->
                        while (rs.next()) {
                            result.add(rs.getString("achievement_id"))
                        }
                    }
                }
            result
        }

    fun getPendingSummary(playerId: UUID): PendingSummary =
        synchronized(lock) {
            connection
                .prepareStatement(
                    """
                    SELECT COUNT(*) AS cnt, COALESCE(SUM(points), 0) AS total_pt, MIN(deliver_at) AS next_at
                    FROM pending_deliveries
                    WHERE player_uuid = ? AND settled = 0
                    """.trimIndent(),
                ).use { ps ->
                    ps.setString(1, playerId.toString())
                    ps.executeQuery().use { rs ->
                        if (rs.next()) {
                            val nextObj = rs.getObject("next_at")
                            val nextAt = if (nextObj != null) rs.getLong("next_at") else null
                            PendingSummary(
                                count = rs.getInt("cnt"),
                                totalPoints = rs.getLong("total_pt"),
                                nextDeliveryAtEpochSec = nextAt,
                            )
                        } else {
                            PendingSummary(0, 0L, null)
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

    private fun ensurePlayerInternal(playerId: UUID) {
        connection.prepareStatement("INSERT OR IGNORE INTO players (uuid) VALUES (?)").use { ps ->
            ps.setString(1, playerId.toString())
            ps.executeUpdate()
        }
    }

    private fun getPointsInternal(playerId: UUID): Long =
        connection.prepareStatement("SELECT points FROM players WHERE uuid = ?").use { ps ->
            ps.setString(1, playerId.toString())
            ps.executeQuery().use { rs ->
                if (rs.next()) rs.getLong("points") else 0L
            }
        }

    private inline fun <T> inTransaction(block: () -> T): T {
        val prevAutoCommit = connection.autoCommit
        connection.autoCommit = false
        try {
            val result = block()
            connection.commit()
            return result
        } catch (ex: Throwable) {
            try {
                connection.rollback()
            } catch (_: Throwable) {
            }
            throw ex
        } finally {
            connection.autoCommit = prevAutoCommit
        }
    }
}
