package com.ququla89.ququlaworld.core.storage

import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement
import java.util.UUID

data class ChestPos(val world: String, val x: Int, val y: Int, val z: Int)

data class PendingSummary(val count: Int, val totalPoints: Long, val nextDeliveryAtEpochSec: Long?)

data class SettledBatch(val playerId: UUID, val totalPoints: Long, val deliveryCount: Int, val newBalance: Long)

data class PlayerNobilityRecord(
    val rankLevel: Int,
    val equippedMedalId: String?,
    val totalDonated: Long,
    val lastKnownName: String,
)

data class KingdomFundRecord(
    val currentPool: Long,
    val lifetimeTotal: Long,
    val activeEventId: String?,
    val eventEndsAtEpochSec: Long,
)

data class DonorRankingEntry(val playerId: UUID, val playerName: String, val totalDonated: Long)

sealed interface RankUpgradeDbResult {
    data class Success(val newRankLevel: Int, val newBalance: Long) : RankUpgradeDbResult

    data class InsufficientPoints(val currentBalance: Long, val required: Long) : RankUpgradeDbResult

    data class RankMismatch(val currentLevel: Int) : RankUpgradeDbResult
}

sealed interface MedalPurchaseDbResult {
    data class Success(val medalId: String, val newBalance: Long) : MedalPurchaseDbResult

    data class InsufficientPoints(val currentBalance: Long, val required: Long) : MedalPurchaseDbResult

    data object AlreadyOwned : MedalPurchaseDbResult
}

sealed interface DonationDbResult {
    data class Success(
        val donatedAmount: Long,
        val newBalance: Long,
        val playerTotalDonated: Long,
        val currentPool: Long,
        val lifetimeTotal: Long,
        val eventTriggeredCount: Int,
        val eventEndsAtEpochSec: Long,
    ) : DonationDbResult

    data class InsufficientPoints(val currentBalance: Long, val required: Long) : DonationDbResult
}

class WorldCoreDatabase(dbFile: File) : Closeable {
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
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS player_nobility (
                    player_uuid TEXT PRIMARY KEY,
                    rank_level INTEGER NOT NULL DEFAULT 0,
                    equipped_medal_id TEXT,
                    total_donated INTEGER NOT NULL DEFAULT 0,
                    last_known_name TEXT NOT NULL DEFAULT '',
                    updated_at INTEGER NOT NULL DEFAULT 0
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS player_medals (
                    player_uuid TEXT NOT NULL,
                    medal_id TEXT NOT NULL,
                    purchased_at INTEGER NOT NULL,
                    PRIMARY KEY (player_uuid, medal_id)
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS kingdom_fund (
                    id INTEGER PRIMARY KEY CHECK (id = 1),
                    current_pool INTEGER NOT NULL DEFAULT 0,
                    lifetime_total INTEGER NOT NULL DEFAULT 0,
                    active_event_id TEXT,
                    event_ends_at INTEGER NOT NULL DEFAULT 0
                );
                """.trimIndent(),
            )
            stmt.execute("INSERT OR IGNORE INTO kingdom_fund (id) VALUES (1);")
        }
    }

    fun ensurePlayer(playerId: UUID) {
        synchronized(lock) {
            ensurePlayerInternal(playerId)
        }
    }

    fun claimStarterChestGrant(playerId: UUID): Boolean = synchronized(lock) {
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

    fun getPoints(playerId: UUID): Long = synchronized(lock) {
        ensurePlayerInternal(playerId)
        getPointsInternal(playerId)
    }

    fun addPoints(playerId: UUID, delta: Long): Long = synchronized(lock) {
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

    fun deductPoints(playerId: UUID, amount: Long): Long = synchronized(lock) {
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

    fun loadAllDeliveryChests(): Map<ChestPos, UUID> = synchronized(lock) {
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

    fun saveDeliveryChest(pos: ChestPos, ownerId: UUID, createdAt: Long) {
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

    fun deleteDeliveryChest(pos: ChestPos): Boolean = synchronized(lock) {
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
    ): Long = synchronized(lock) {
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

    fun settleDueDeliveriesForPlayer(playerId: UUID, nowEpochSec: Long): SettledBatch? = synchronized(lock) {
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

    fun getDeliveryStat(playerId: UUID, categoryKey: String): Long = synchronized(lock) {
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

    fun getTotalDeliveredItems(playerId: UUID): Long = synchronized(lock) {
        ensurePlayerInternal(playerId)
        connection.prepareStatement("SELECT total_delivered_items FROM players WHERE uuid = ?").use { ps ->
            ps.setString(1, playerId.toString())
            ps.executeQuery().use { rs ->
                if (rs.next()) rs.getLong("total_delivered_items") else 0L
            }
        }
    }

    fun unlockAchievement(playerId: UUID, achievementId: String, unlockedAt: Long): Boolean = synchronized(lock) {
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

    fun getUnlockedAchievements(playerId: UUID): Set<String> = synchronized(lock) {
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

    fun getPendingSummary(playerId: UUID): PendingSummary = synchronized(lock) {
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

    fun updatePlayerName(playerId: UUID, playerName: String, nowEpochSec: Long) {
        synchronized(lock) {
            inTransaction {
                ensurePlayerInternal(playerId)
                ensureNobilityInternal(playerId, playerName, nowEpochSec)
                connection
                    .prepareStatement(
                        "UPDATE player_nobility SET last_known_name = ?, updated_at = ? WHERE player_uuid = ?",
                    ).use { ps ->
                        ps.setString(1, playerName)
                        ps.setLong(2, nowEpochSec)
                        ps.setString(3, playerId.toString())
                        ps.executeUpdate()
                    }
            }
        }
    }

    fun getPlayerNobility(playerId: UUID): PlayerNobilityRecord = synchronized(lock) {
        connection
            .prepareStatement(
                """
                    SELECT rank_level, equipped_medal_id, total_donated, last_known_name
                    FROM player_nobility
                    WHERE player_uuid = ?
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, playerId.toString())
                ps.executeQuery().use { rs ->
                    if (rs.next()) {
                        PlayerNobilityRecord(
                            rankLevel = rs.getInt("rank_level"),
                            equippedMedalId = rs.getString("equipped_medal_id"),
                            totalDonated = rs.getLong("total_donated"),
                            lastKnownName = rs.getString("last_known_name").orEmpty(),
                        )
                    } else {
                        PlayerNobilityRecord(0, null, 0L, "")
                    }
                }
            }
    }

    fun upgradeNobilityRank(
        playerId: UUID,
        expectedCurrentLevel: Int,
        nextLevel: Int,
        cost: Long,
        playerName: String,
        nowEpochSec: Long,
    ): RankUpgradeDbResult = synchronized(lock) {
        require(cost >= 0L) { "cost must be non-negative: $cost" }
        inTransaction {
            ensurePlayerInternal(playerId)
            ensureNobilityInternal(playerId, playerName, nowEpochSec)
            val currentLevel =
                connection
                    .prepareStatement("SELECT rank_level FROM player_nobility WHERE player_uuid = ?")
                    .use { ps ->
                        ps.setString(1, playerId.toString())
                        ps.executeQuery().use { rs -> if (rs.next()) rs.getInt("rank_level") else 0 }
                    }
            if (currentLevel != expectedCurrentLevel) {
                return@inTransaction RankUpgradeDbResult.RankMismatch(currentLevel)
            }
            val currentBalance = getPointsInternal(playerId)
            if (currentBalance < cost) {
                return@inTransaction RankUpgradeDbResult.InsufficientPoints(currentBalance, cost)
            }
            if (cost > 0L) {
                connection.prepareStatement("UPDATE players SET points = points - ? WHERE uuid = ?").use { ps ->
                    ps.setLong(1, cost)
                    ps.setString(2, playerId.toString())
                    ps.executeUpdate()
                }
            }
            connection
                .prepareStatement(
                    """
                        UPDATE player_nobility
                        SET rank_level = ?, last_known_name = ?, updated_at = ?
                        WHERE player_uuid = ?
                    """.trimIndent(),
                ).use { ps ->
                    ps.setInt(1, nextLevel)
                    ps.setString(2, playerName)
                    ps.setLong(3, nowEpochSec)
                    ps.setString(4, playerId.toString())
                    ps.executeUpdate()
                }
            RankUpgradeDbResult.Success(nextLevel, getPointsInternal(playerId))
        }
    }

    fun getOwnedMedals(playerId: UUID): Set<String> = synchronized(lock) {
        val result = linkedSetOf<String>()
        connection
            .prepareStatement(
                "SELECT medal_id FROM player_medals WHERE player_uuid = ? ORDER BY purchased_at ASC",
            ).use { ps ->
                ps.setString(1, playerId.toString())
                ps.executeQuery().use { rs ->
                    while (rs.next()) {
                        result.add(rs.getString("medal_id"))
                    }
                }
            }
        result
    }

    fun purchaseMedal(
        playerId: UUID,
        medalId: String,
        cost: Long,
        playerName: String,
        nowEpochSec: Long,
    ): MedalPurchaseDbResult = synchronized(lock) {
        require(cost >= 0L) { "cost must be non-negative: $cost" }
        inTransaction {
            ensurePlayerInternal(playerId)
            ensureNobilityInternal(playerId, playerName, nowEpochSec)
            val alreadyOwned =
                connection
                    .prepareStatement(
                        "SELECT 1 FROM player_medals WHERE player_uuid = ? AND medal_id = ? LIMIT 1",
                    ).use { ps ->
                        ps.setString(1, playerId.toString())
                        ps.setString(2, medalId)
                        ps.executeQuery().use { rs -> rs.next() }
                    }
            if (alreadyOwned) {
                return@inTransaction MedalPurchaseDbResult.AlreadyOwned
            }
            val currentBalance = getPointsInternal(playerId)
            if (currentBalance < cost) {
                return@inTransaction MedalPurchaseDbResult.InsufficientPoints(currentBalance, cost)
            }
            if (cost > 0L) {
                connection.prepareStatement("UPDATE players SET points = points - ? WHERE uuid = ?").use { ps ->
                    ps.setLong(1, cost)
                    ps.setString(2, playerId.toString())
                    ps.executeUpdate()
                }
            }
            connection
                .prepareStatement(
                    """
                        INSERT INTO player_medals (player_uuid, medal_id, purchased_at)
                        VALUES (?, ?, ?)
                    """.trimIndent(),
                ).use { ps ->
                    ps.setString(1, playerId.toString())
                    ps.setString(2, medalId)
                    ps.setLong(3, nowEpochSec)
                    ps.executeUpdate()
                }
            MedalPurchaseDbResult.Success(medalId, getPointsInternal(playerId))
        }
    }

    fun setEquippedMedal(playerId: UUID, medalId: String?, nowEpochSec: Long): Boolean = synchronized(lock) {
        inTransaction {
            ensurePlayerInternal(playerId)
            ensureNobilityInternal(playerId, "", nowEpochSec)
            if (medalId != null) {
                val owned =
                    connection
                        .prepareStatement(
                            "SELECT 1 FROM player_medals WHERE player_uuid = ? AND medal_id = ? LIMIT 1",
                        ).use { ps ->
                            ps.setString(1, playerId.toString())
                            ps.setString(2, medalId)
                            ps.executeQuery().use { rs -> rs.next() }
                        }
                if (!owned) {
                    return@inTransaction false
                }
            }
            connection
                .prepareStatement(
                    "UPDATE player_nobility SET equipped_medal_id = ?, updated_at = ? WHERE player_uuid = ?",
                ).use { ps ->
                    if (medalId != null) {
                        ps.setString(1, medalId)
                    } else {
                        ps.setNull(1, java.sql.Types.VARCHAR)
                    }
                    ps.setLong(2, nowEpochSec)
                    ps.setString(3, playerId.toString())
                    ps.executeUpdate()
                }
            true
        }
    }

    fun getKingdomFund(): KingdomFundRecord = synchronized(lock) {
        getKingdomFundInternal()
    }

    fun donateToKingdom(
        playerId: UUID,
        playerName: String,
        amount: Long,
        goalPoints: Long,
        eventDurationSeconds: Long,
        eventId: String,
        nowEpochSec: Long,
    ): DonationDbResult = synchronized(lock) {
        require(amount > 0L) { "amount must be positive: $amount" }
        require(goalPoints > 0L) { "goalPoints must be positive: $goalPoints" }
        inTransaction {
            ensurePlayerInternal(playerId)
            ensureNobilityInternal(playerId, playerName, nowEpochSec)
            val currentBalance = getPointsInternal(playerId)
            if (currentBalance < amount) {
                return@inTransaction DonationDbResult.InsufficientPoints(currentBalance, amount)
            }
            connection.prepareStatement("UPDATE players SET points = points - ? WHERE uuid = ?").use { ps ->
                ps.setLong(1, amount)
                ps.setString(2, playerId.toString())
                ps.executeUpdate()
            }
            connection
                .prepareStatement(
                    """
                        UPDATE player_nobility
                        SET total_donated = total_donated + ?, last_known_name = ?, updated_at = ?
                        WHERE player_uuid = ?
                    """.trimIndent(),
                ).use { ps ->
                    ps.setLong(1, amount)
                    ps.setString(2, playerName)
                    ps.setLong(3, nowEpochSec)
                    ps.setString(4, playerId.toString())
                    ps.executeUpdate()
                }
            val playerTotalDonated =
                connection
                    .prepareStatement("SELECT total_donated FROM player_nobility WHERE player_uuid = ?")
                    .use { ps ->
                        ps.setString(1, playerId.toString())
                        ps.executeQuery().use { rs -> if (rs.next()) rs.getLong("total_donated") else amount }
                    }

            val fund = getKingdomFundInternal()
            val addedPool = fund.currentPool + amount
            val triggers = (addedPool / goalPoints).toInt()
            val newPool = addedPool % goalPoints
            val newLifetime = fund.lifetimeTotal + amount
            val baseEnd = if (fund.eventEndsAtEpochSec > nowEpochSec) fund.eventEndsAtEpochSec else nowEpochSec
            val newEventEndsAt =
                if (triggers > 0) {
                    baseEnd + triggers.toLong() * eventDurationSeconds
                } else {
                    fund.eventEndsAtEpochSec
                }
            val newActiveEventId =
                if (newEventEndsAt > nowEpochSec) {
                    eventId
                } else {
                    null
                }

            connection
                .prepareStatement(
                    """
                        UPDATE kingdom_fund
                        SET current_pool = ?, lifetime_total = ?, active_event_id = ?, event_ends_at = ?
                        WHERE id = 1
                    """.trimIndent(),
                ).use { ps ->
                    ps.setLong(1, newPool)
                    ps.setLong(2, newLifetime)
                    if (newActiveEventId != null) {
                        ps.setString(3, newActiveEventId)
                    } else {
                        ps.setNull(3, java.sql.Types.VARCHAR)
                    }
                    ps.setLong(4, newEventEndsAt)
                    ps.executeUpdate()
                }

            DonationDbResult.Success(
                donatedAmount = amount,
                newBalance = getPointsInternal(playerId),
                playerTotalDonated = playerTotalDonated,
                currentPool = newPool,
                lifetimeTotal = newLifetime,
                eventTriggeredCount = triggers,
                eventEndsAtEpochSec = newEventEndsAt,
            )
        }
    }

    fun getTopDonors(limit: Int): List<DonorRankingEntry> = synchronized(lock) {
        if (limit <= 0) return@synchronized emptyList()
        val result = mutableListOf<DonorRankingEntry>()
        connection
            .prepareStatement(
                """
                    SELECT player_uuid, last_known_name, total_donated
                    FROM player_nobility
                    WHERE total_donated > 0
                    ORDER BY total_donated DESC, updated_at ASC
                    LIMIT ?
                """.trimIndent(),
            ).use { ps ->
                ps.setInt(1, limit)
                ps.executeQuery().use { rs ->
                    while (rs.next()) {
                        result.add(
                            DonorRankingEntry(
                                playerId = UUID.fromString(rs.getString("player_uuid")),
                                playerName = rs.getString("last_known_name").orEmpty().ifBlank { "王国市民" },
                                totalDonated = rs.getLong("total_donated"),
                            ),
                        )
                    }
                }
            }
        result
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

    private fun ensureNobilityInternal(playerId: UUID, playerName: String, nowEpochSec: Long) {
        connection
            .prepareStatement(
                """
                    INSERT OR IGNORE INTO player_nobility (player_uuid, rank_level, equipped_medal_id, total_donated, last_known_name, updated_at)
                    VALUES (?, 0, NULL, 0, ?, ?)
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, playerId.toString())
                ps.setString(2, playerName)
                ps.setLong(3, nowEpochSec)
                ps.executeUpdate()
            }
    }

    private fun getKingdomFundInternal(): KingdomFundRecord {
        connection.prepareStatement("INSERT OR IGNORE INTO kingdom_fund (id) VALUES (1)").use { ps ->
            ps.executeUpdate()
        }
        return connection
            .prepareStatement(
                """
                    SELECT current_pool, lifetime_total, active_event_id, event_ends_at
                    FROM kingdom_fund
                    WHERE id = 1
                """.trimIndent(),
            ).use { ps ->
                ps.executeQuery().use { rs ->
                    if (rs.next()) {
                        KingdomFundRecord(
                            currentPool = rs.getLong("current_pool"),
                            lifetimeTotal = rs.getLong("lifetime_total"),
                            activeEventId = rs.getString("active_event_id"),
                            eventEndsAtEpochSec = rs.getLong("event_ends_at"),
                        )
                    } else {
                        KingdomFundRecord(0L, 0L, null, 0L)
                    }
                }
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
