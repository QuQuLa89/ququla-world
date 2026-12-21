package com.ququla89.ququlaworld.seed.storage

import com.ququla89.ququlaworld.seed.service.SeedRank
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

data class PlayerSeedRecord(
    val playerId: UUID,
    val seedId: String,
    val sievedCount: Long,
    val foundCount: Long,
    val deliveredCount: Long,
    val highestRank: SeedRank?,
    val firstFoundAtEpochSec: Long?,
)

data class SeedPlayerSummary(
    val discoveredSeeds: Int,
    val totalSieved: Long,
    val totalFound: Long,
    val totalDelivered: Long,
    val hasExquisiteFind: Boolean,
)

class SeedDatabase(dbFile: File) : Closeable {
    private val connection: Connection

    init {
        dbFile.parentFile?.mkdirs()
        connection = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
        connection.createStatement().use { stmt ->
            stmt.execute("PRAGMA journal_mode=WAL;")
            stmt.execute("PRAGMA busy_timeout=5000;")
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS player_seed_records (
                    player_id TEXT NOT NULL,
                    seed_id TEXT NOT NULL,
                    sieved_count INTEGER NOT NULL DEFAULT 0,
                    found_count INTEGER NOT NULL DEFAULT 0,
                    delivered_count INTEGER NOT NULL DEFAULT 0,
                    highest_rank TEXT,
                    first_found_at INTEGER,
                    PRIMARY KEY (player_id, seed_id)
                );
                """.trimIndent(),
            )
        }
    }

    @Synchronized
    fun recordSieveResult(
        playerId: UUID,
        seedId: String,
        sievedDelta: Int,
        foundDelta: Int,
        highestFoundRank: SeedRank?,
        nowEpochSec: Long,
    ) {
        if (sievedDelta <= 0 && foundDelta <= 0) return
        val existing = getPlayerRecord(playerId, seedId)
        val mergedRank =
            when {
                highestFoundRank == null -> existing?.highestRank
                existing?.highestRank == null -> highestFoundRank
                highestFoundRank.tier > existing.highestRank.tier -> highestFoundRank
                else -> existing.highestRank
            }
        val firstFoundAt =
            existing?.firstFoundAtEpochSec
                ?: if (foundDelta > 0) nowEpochSec else null

        val sql =
            """
            INSERT INTO player_seed_records (
                player_id, seed_id, sieved_count, found_count, delivered_count, highest_rank, first_found_at
            ) VALUES (?, ?, ?, ?, 0, ?, ?)
            ON CONFLICT(player_id, seed_id) DO UPDATE SET
                sieved_count = sieved_count + excluded.sieved_count,
                found_count = found_count + excluded.found_count,
                highest_rank = excluded.highest_rank,
                first_found_at = excluded.first_found_at;
            """.trimIndent()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, playerId.toString())
            stmt.setString(2, seedId)
            stmt.setLong(3, sievedDelta.coerceAtLeast(0).toLong())
            stmt.setLong(4, foundDelta.coerceAtLeast(0).toLong())
            if (mergedRank != null) {
                stmt.setString(5, mergedRank.name)
            } else {
                stmt.setNull(5, java.sql.Types.VARCHAR)
            }
            if (firstFoundAt != null) {
                stmt.setLong(6, firstFoundAt)
            } else {
                stmt.setNull(6, java.sql.Types.INTEGER)
            }
            stmt.executeUpdate()
        }
    }

    @Synchronized
    fun recordDelivered(playerId: UUID, seedId: String, count: Int, rank: SeedRank, nowEpochSec: Long) {
        if (count <= 0) return
        val existing = getPlayerRecord(playerId, seedId)
        val mergedRank =
            if (existing?.highestRank == null || rank.tier > existing.highestRank.tier) {
                rank
            } else {
                existing.highestRank
            }
        val firstFoundAt = existing?.firstFoundAtEpochSec ?: nowEpochSec

        val sql =
            """
            INSERT INTO player_seed_records (
                player_id, seed_id, sieved_count, found_count, delivered_count, highest_rank, first_found_at
            ) VALUES (?, ?, 0, 0, ?, ?, ?)
            ON CONFLICT(player_id, seed_id) DO UPDATE SET
                delivered_count = delivered_count + excluded.delivered_count,
                highest_rank = excluded.highest_rank,
                first_found_at = excluded.first_found_at;
            """.trimIndent()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, playerId.toString())
            stmt.setString(2, seedId)
            stmt.setLong(3, count.toLong())
            stmt.setString(4, mergedRank.name)
            stmt.setLong(5, firstFoundAt)
            stmt.executeUpdate()
        }
    }

    @Synchronized
    fun getPlayerRecord(playerId: UUID, seedId: String): PlayerSeedRecord? {
        val sql =
            """
            SELECT player_id, seed_id, sieved_count, found_count, delivered_count, highest_rank, first_found_at
            FROM player_seed_records
            WHERE player_id = ? AND seed_id = ?;
            """.trimIndent()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, playerId.toString())
            stmt.setString(2, seedId)
            stmt.executeQuery().use { rs ->
                return if (rs.next()) readRow(rs) else null
            }
        }
    }

    @Synchronized
    fun getPlayerRecords(playerId: UUID): Map<String, PlayerSeedRecord> {
        val sql =
            """
            SELECT player_id, seed_id, sieved_count, found_count, delivered_count, highest_rank, first_found_at
            FROM player_seed_records
            WHERE player_id = ?;
            """.trimIndent()
        val map = linkedMapOf<String, PlayerSeedRecord>()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, playerId.toString())
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val rec = readRow(rs)
                    map[rec.seedId] = rec
                }
            }
        }
        return map
    }

    @Synchronized
    fun getPlayerSummary(playerId: UUID): SeedPlayerSummary {
        val records = getPlayerRecords(playerId).values
        return SeedPlayerSummary(
            discoveredSeeds = records.count { it.foundCount > 0L },
            totalSieved = records.sumOf { it.sievedCount },
            totalFound = records.sumOf { it.foundCount },
            totalDelivered = records.sumOf { it.deliveredCount },
            hasExquisiteFind = records.any { it.foundCount > 0L && it.highestRank == SeedRank.EXQUISITE },
        )
    }

    private fun readRow(rs: java.sql.ResultSet): PlayerSeedRecord {
        val firstRaw = rs.getLong("first_found_at")
        val firstFoundAt = if (rs.wasNull()) null else firstRaw
        return PlayerSeedRecord(
            playerId = UUID.fromString(rs.getString("player_id")),
            seedId = rs.getString("seed_id"),
            sievedCount = rs.getLong("sieved_count"),
            foundCount = rs.getLong("found_count"),
            deliveredCount = rs.getLong("delivered_count"),
            highestRank = SeedRank.fromName(rs.getString("highest_rank")),
            firstFoundAtEpochSec = firstFoundAt,
        )
    }

    override fun close() {
        connection.close()
    }
}
