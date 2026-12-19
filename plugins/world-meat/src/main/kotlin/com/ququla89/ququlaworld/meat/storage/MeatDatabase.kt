package com.ququla89.ququlaworld.meat.storage

import com.ququla89.ququlaworld.meat.service.CampfireKind
import com.ququla89.ququlaworld.meat.service.SmokeRank
import com.ququla89.ququlaworld.meat.service.SmokingOutcome
import org.sqlite.JDBC
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.util.Properties
import java.util.UUID

data class BarrelPos(
    val world: String,
    val x: Int,
    val y: Int,
    val z: Int,
)

data class SmokingJob(
    val pos: BarrelPos,
    val ownerId: UUID,
    val campfireKind: CampfireKind,
    val fingerprint: String,
    val startedAtEpochSec: Long,
    val readyAtEpochSec: Long,
)

data class MeatRecord(
    val playerId: UUID,
    val meatId: String,
    val smokedCount: Long,
    val deliveredCount: Long,
    val bestRank: SmokeRank?,
    val bestAroma: Double?,
    val bestUmami: Double?,
)

class MeatDatabase(
    dbFile: File,
) : Closeable {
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
                CREATE TABLE IF NOT EXISTS active_smoking_jobs (
                    world TEXT NOT NULL,
                    x INTEGER NOT NULL,
                    y INTEGER NOT NULL,
                    z INTEGER NOT NULL,
                    owner_uuid TEXT NOT NULL,
                    campfire_type TEXT NOT NULL,
                    fingerprint TEXT NOT NULL,
                    started_at INTEGER NOT NULL,
                    ready_at INTEGER NOT NULL,
                    PRIMARY KEY (world, x, y, z)
                )
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS player_meat_records (
                    player_uuid TEXT NOT NULL,
                    meat_id TEXT NOT NULL,
                    smoked_count INTEGER NOT NULL DEFAULT 0,
                    delivered_count INTEGER NOT NULL DEFAULT 0,
                    best_rank TEXT,
                    best_aroma REAL,
                    best_umami REAL,
                    PRIMARY KEY (player_uuid, meat_id)
                )
                """.trimIndent(),
            )
        }
    }

    fun loadAllJobs(): Map<BarrelPos, SmokingJob> =
        synchronized(lock) {
            val result = LinkedHashMap<BarrelPos, SmokingJob>()
            connection
                .prepareStatement(
                    """
                    SELECT world, x, y, z, owner_uuid, campfire_type, fingerprint, started_at, ready_at
                    FROM active_smoking_jobs
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.executeQuery().use { rs ->
                        while (rs.next()) {
                            val pos =
                                BarrelPos(
                                    world = rs.getString("world"),
                                    x = rs.getInt("x"),
                                    y = rs.getInt("y"),
                                    z = rs.getInt("z"),
                                )
                            result[pos] =
                                SmokingJob(
                                    pos = pos,
                                    ownerId = UUID.fromString(rs.getString("owner_uuid")),
                                    campfireKind = CampfireKind.fromName(rs.getString("campfire_type")),
                                    fingerprint = rs.getString("fingerprint"),
                                    startedAtEpochSec = rs.getLong("started_at"),
                                    readyAtEpochSec = rs.getLong("ready_at"),
                                )
                        }
                    }
                }
            result
        }

    fun upsertJob(job: SmokingJob) {
        synchronized(lock) {
            connection
                .prepareStatement(
                    """
                    INSERT INTO active_smoking_jobs (
                        world, x, y, z, owner_uuid, campfire_type, fingerprint, started_at, ready_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(world, x, y, z) DO UPDATE SET
                        owner_uuid = excluded.owner_uuid,
                        campfire_type = excluded.campfire_type,
                        fingerprint = excluded.fingerprint,
                        started_at = excluded.started_at,
                        ready_at = excluded.ready_at
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, job.pos.world)
                    stmt.setInt(2, job.pos.x)
                    stmt.setInt(3, job.pos.y)
                    stmt.setInt(4, job.pos.z)
                    stmt.setString(5, job.ownerId.toString())
                    stmt.setString(6, job.campfireKind.name)
                    stmt.setString(7, job.fingerprint)
                    stmt.setLong(8, job.startedAtEpochSec)
                    stmt.setLong(9, job.readyAtEpochSec)
                    stmt.executeUpdate()
                }
        }
    }

    fun deleteJob(pos: BarrelPos): Boolean =
        synchronized(lock) {
            connection
                .prepareStatement(
                    "DELETE FROM active_smoking_jobs WHERE world = ? AND x = ? AND y = ? AND z = ?",
                ).use { stmt ->
                    stmt.setString(1, pos.world)
                    stmt.setInt(2, pos.x)
                    stmt.setInt(3, pos.y)
                    stmt.setInt(4, pos.z)
                    stmt.executeUpdate() > 0
                }
        }

    fun recordSmoked(
        playerId: UUID,
        meatId: String,
        count: Int,
        outcome: SmokingOutcome,
    ) {
        if (count <= 0) return
        synchronized(lock) {
            inTransaction {
                val existing = queryRecord(playerId.toString(), meatId)
                if (existing == null) {
                    connection
                        .prepareStatement(
                            """
                            INSERT INTO player_meat_records (
                                player_uuid, meat_id, smoked_count, delivered_count, best_rank, best_aroma, best_umami
                            ) VALUES (?, ?, ?, 0, ?, ?, ?)
                            """.trimIndent(),
                        ).use { stmt ->
                            stmt.setString(1, playerId.toString())
                            stmt.setString(2, meatId)
                            stmt.setLong(3, count.toLong())
                            stmt.setString(4, outcome.rank.name)
                            stmt.setDouble(5, outcome.aroma)
                            stmt.setDouble(6, outcome.umami)
                            stmt.executeUpdate()
                        }
                } else {
                    val bestRank =
                        if (existing.bestRank == null || outcome.rank.order > existing.bestRank.order) {
                            outcome.rank
                        } else {
                            existing.bestRank
                        }
                    val bestAroma = maxOf(existing.bestAroma ?: outcome.aroma, outcome.aroma)
                    val bestUmami = maxOf(existing.bestUmami ?: outcome.umami, outcome.umami)
                    connection
                        .prepareStatement(
                            """
                            UPDATE player_meat_records
                            SET smoked_count = smoked_count + ?,
                                best_rank = ?,
                                best_aroma = ?,
                                best_umami = ?
                            WHERE player_uuid = ? AND meat_id = ?
                            """.trimIndent(),
                        ).use { stmt ->
                            stmt.setLong(1, count.toLong())
                            stmt.setString(2, bestRank.name)
                            stmt.setDouble(3, bestAroma)
                            stmt.setDouble(4, bestUmami)
                            stmt.setString(5, playerId.toString())
                            stmt.setString(6, meatId)
                            stmt.executeUpdate()
                        }
                }
            }
        }
    }

    fun recordDelivered(
        playerId: UUID,
        meatId: String,
        count: Int,
    ) {
        if (count <= 0) return
        synchronized(lock) {
            connection
                .prepareStatement(
                    """
                    INSERT INTO player_meat_records (
                        player_uuid, meat_id, smoked_count, delivered_count, best_rank, best_aroma, best_umami
                    ) VALUES (?, ?, 0, ?, NULL, NULL, NULL)
                    ON CONFLICT(player_uuid, meat_id) DO UPDATE SET
                        delivered_count = delivered_count + excluded.delivered_count
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, playerId.toString())
                    stmt.setString(2, meatId)
                    stmt.setLong(3, count.toLong())
                    stmt.executeUpdate()
                }
        }
    }

    fun getPlayerRecords(playerId: UUID): Map<String, MeatRecord> =
        synchronized(lock) {
            val result = LinkedHashMap<String, MeatRecord>()
            connection
                .prepareStatement(
                    """
                    SELECT player_uuid, meat_id, smoked_count, delivered_count, best_rank, best_aroma, best_umami
                    FROM player_meat_records
                    WHERE player_uuid = ?
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, playerId.toString())
                    stmt.executeQuery().use { rs ->
                        while (rs.next()) {
                            val record = readRecord(rs)
                            result[record.meatId] = record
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

    private fun queryRecord(
        playerKey: String,
        meatId: String,
    ): MeatRecord? =
        connection
            .prepareStatement(
                """
                SELECT player_uuid, meat_id, smoked_count, delivered_count, best_rank, best_aroma, best_umami
                FROM player_meat_records
                WHERE player_uuid = ? AND meat_id = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, playerKey)
                stmt.setString(2, meatId)
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) null else readRecord(rs)
                }
            }

    private fun readRecord(rs: java.sql.ResultSet): MeatRecord {
        val rawRank = rs.getString("best_rank")
        val aromaObj = rs.getObject("best_aroma") as? Number
        val umamiObj = rs.getObject("best_umami") as? Number
        return MeatRecord(
            playerId = UUID.fromString(rs.getString("player_uuid")),
            meatId = rs.getString("meat_id"),
            smokedCount = rs.getLong("smoked_count"),
            deliveredCount = rs.getLong("delivered_count"),
            bestRank = SmokeRank.fromName(rawRank),
            bestAroma = aromaObj?.toDouble(),
            bestUmami = umamiObj?.toDouble(),
        )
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
}
