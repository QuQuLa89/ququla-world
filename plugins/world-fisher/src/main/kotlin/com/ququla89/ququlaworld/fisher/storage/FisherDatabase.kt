package com.ququla89.ququlaworld.fisher.storage

import com.ququla89.ququlaworld.fisher.service.AnomalyTier
import com.ququla89.ququlaworld.fisher.service.CaughtFish
import org.sqlite.JDBC
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.util.Properties
import java.util.UUID

data class FishRecord(
    val playerId: UUID,
    val fishId: String,
    val catchCount: Long,
    val oddCount: Long,
    val maxSizeCm: Double,
    val minSizeCm: Double,
    val maxWeightKg: Double,
    val minWeightKg: Double,
    val maxAnomalyScore: Double,
    val bestAnomalySizeCm: Double,
    val bestAnomalyWeightKg: Double,
    val bestAnomalyTier: AnomalyTier,
)

data class FishRecordUpdate(
    val record: FishRecord,
    val isFirstDiscovery: Boolean,
    val isNewMaxSize: Boolean,
    val isNewMinSize: Boolean,
    val isNewBestAnomaly: Boolean,
)

data class PlayerFishSummary(
    val discoveredSpecies: Int,
    val totalCatches: Long,
    val totalOddCatches: Long,
)

class FisherDatabase(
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
                CREATE TABLE IF NOT EXISTS player_fish_records (
                    player_uuid TEXT NOT NULL,
                    fish_id TEXT NOT NULL,
                    catch_count INTEGER NOT NULL DEFAULT 0,
                    odd_count INTEGER NOT NULL DEFAULT 0,
                    max_size_cm REAL NOT NULL,
                    min_size_cm REAL NOT NULL,
                    max_weight_kg REAL NOT NULL,
                    min_weight_kg REAL NOT NULL,
                    max_anomaly_score REAL NOT NULL,
                    best_anomaly_size_cm REAL NOT NULL,
                    best_anomaly_weight_kg REAL NOT NULL,
                    best_anomaly_tier TEXT NOT NULL,
                    PRIMARY KEY (player_uuid, fish_id)
                )
                """.trimIndent(),
            )
        }
    }

    fun recordCatch(
        playerId: UUID,
        fish: CaughtFish,
    ): FishRecordUpdate =
        synchronized(lock) {
            val isOdd = fish.anomalyTier != AnomalyTier.NORMAL
            val playerKey = playerId.toString()
            val fishId = fish.species.id
            val previousAutoCommit = connection.autoCommit
            connection.autoCommit = false
            try {
                val existing = querySingleRecord(playerKey, fishId)
                val update =
                    if (existing == null) {
                        val created =
                            FishRecord(
                                playerId = playerId,
                                fishId = fishId,
                                catchCount = 1L,
                                oddCount = if (isOdd) 1L else 0L,
                                maxSizeCm = fish.sizeCm,
                                minSizeCm = fish.sizeCm,
                                maxWeightKg = fish.weightKg,
                                minWeightKg = fish.weightKg,
                                maxAnomalyScore = fish.anomalyScore,
                                bestAnomalySizeCm = fish.sizeCm,
                                bestAnomalyWeightKg = fish.weightKg,
                                bestAnomalyTier = fish.anomalyTier,
                            )
                        insertRecord(created)
                        FishRecordUpdate(
                            record = created,
                            isFirstDiscovery = true,
                            isNewMaxSize = false,
                            isNewMinSize = false,
                            isNewBestAnomaly = false,
                        )
                    } else {
                        val isNewMaxSize = fish.sizeCm > existing.maxSizeCm
                        val isNewMinSize = fish.sizeCm < existing.minSizeCm
                        val isNewBestAnomaly = fish.anomalyScore > existing.maxAnomalyScore
                        val updated =
                            existing.copy(
                                catchCount = existing.catchCount + 1L,
                                oddCount = existing.oddCount + if (isOdd) 1L else 0L,
                                maxSizeCm = if (isNewMaxSize) fish.sizeCm else existing.maxSizeCm,
                                minSizeCm = if (isNewMinSize) fish.sizeCm else existing.minSizeCm,
                                maxWeightKg = maxOf(existing.maxWeightKg, fish.weightKg),
                                minWeightKg = minOf(existing.minWeightKg, fish.weightKg),
                                maxAnomalyScore = if (isNewBestAnomaly) fish.anomalyScore else existing.maxAnomalyScore,
                                bestAnomalySizeCm = if (isNewBestAnomaly) fish.sizeCm else existing.bestAnomalySizeCm,
                                bestAnomalyWeightKg = if (isNewBestAnomaly) fish.weightKg else existing.bestAnomalyWeightKg,
                                bestAnomalyTier = if (isNewBestAnomaly) fish.anomalyTier else existing.bestAnomalyTier,
                            )
                        updateRecord(updated)
                        FishRecordUpdate(
                            record = updated,
                            isFirstDiscovery = false,
                            isNewMaxSize = isNewMaxSize,
                            isNewMinSize = isNewMinSize,
                            isNewBestAnomaly = isNewBestAnomaly,
                        )
                    }
                connection.commit()
                update
            } catch (e: Exception) {
                runCatching { connection.rollback() }
                throw e
            } finally {
                runCatching { connection.autoCommit = previousAutoCommit }
            }
        }

    fun getPlayerRecords(playerId: UUID): Map<String, FishRecord> =
        synchronized(lock) {
            val result = LinkedHashMap<String, FishRecord>()
            connection
                .prepareStatement(
                    """
                    SELECT player_uuid, fish_id, catch_count, odd_count,
                           max_size_cm, min_size_cm, max_weight_kg, min_weight_kg,
                           max_anomaly_score, best_anomaly_size_cm, best_anomaly_weight_kg, best_anomaly_tier
                    FROM player_fish_records
                    WHERE player_uuid = ?
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, playerId.toString())
                    stmt.executeQuery().use { rs ->
                        while (rs.next()) {
                            val record =
                                FishRecord(
                                    playerId = UUID.fromString(rs.getString("player_uuid")),
                                    fishId = rs.getString("fish_id"),
                                    catchCount = rs.getLong("catch_count"),
                                    oddCount = rs.getLong("odd_count"),
                                    maxSizeCm = rs.getDouble("max_size_cm"),
                                    minSizeCm = rs.getDouble("min_size_cm"),
                                    maxWeightKg = rs.getDouble("max_weight_kg"),
                                    minWeightKg = rs.getDouble("min_weight_kg"),
                                    maxAnomalyScore = rs.getDouble("max_anomaly_score"),
                                    bestAnomalySizeCm = rs.getDouble("best_anomaly_size_cm"),
                                    bestAnomalyWeightKg = rs.getDouble("best_anomaly_weight_kg"),
                                    bestAnomalyTier = parseTier(rs.getString("best_anomaly_tier")),
                                )
                            result[record.fishId] = record
                        }
                    }
                }
            result
        }

    fun getPlayerSummary(playerId: UUID): PlayerFishSummary =
        synchronized(lock) {
            connection
                .prepareStatement(
                    """
                    SELECT COUNT(*) AS species_count,
                           COALESCE(SUM(catch_count), 0) AS total_catches,
                           COALESCE(SUM(odd_count), 0) AS total_odd
                    FROM player_fish_records
                    WHERE player_uuid = ?
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, playerId.toString())
                    stmt.executeQuery().use { rs ->
                        if (rs.next()) {
                            PlayerFishSummary(
                                discoveredSpecies = rs.getInt("species_count"),
                                totalCatches = rs.getLong("total_catches"),
                                totalOddCatches = rs.getLong("total_odd"),
                            )
                        } else {
                            PlayerFishSummary(0, 0L, 0L)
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

    private fun querySingleRecord(
        playerKey: String,
        fishId: String,
    ): FishRecord? =
        connection
            .prepareStatement(
                """
                SELECT player_uuid, fish_id, catch_count, odd_count,
                       max_size_cm, min_size_cm, max_weight_kg, min_weight_kg,
                       max_anomaly_score, best_anomaly_size_cm, best_anomaly_weight_kg, best_anomaly_tier
                FROM player_fish_records
                WHERE player_uuid = ? AND fish_id = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, playerKey)
                stmt.setString(2, fishId)
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) return null
                    FishRecord(
                        playerId = UUID.fromString(rs.getString("player_uuid")),
                        fishId = rs.getString("fish_id"),
                        catchCount = rs.getLong("catch_count"),
                        oddCount = rs.getLong("odd_count"),
                        maxSizeCm = rs.getDouble("max_size_cm"),
                        minSizeCm = rs.getDouble("min_size_cm"),
                        maxWeightKg = rs.getDouble("max_weight_kg"),
                        minWeightKg = rs.getDouble("min_weight_kg"),
                        maxAnomalyScore = rs.getDouble("max_anomaly_score"),
                        bestAnomalySizeCm = rs.getDouble("best_anomaly_size_cm"),
                        bestAnomalyWeightKg = rs.getDouble("best_anomaly_weight_kg"),
                        bestAnomalyTier = parseTier(rs.getString("best_anomaly_tier")),
                    )
                }
            }

    private fun insertRecord(record: FishRecord) {
        connection
            .prepareStatement(
                """
                INSERT INTO player_fish_records (
                    player_uuid, fish_id, catch_count, odd_count,
                    max_size_cm, min_size_cm, max_weight_kg, min_weight_kg,
                    max_anomaly_score, best_anomaly_size_cm, best_anomaly_weight_kg, best_anomaly_tier
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, record.playerId.toString())
                stmt.setString(2, record.fishId)
                stmt.setLong(3, record.catchCount)
                stmt.setLong(4, record.oddCount)
                stmt.setDouble(5, record.maxSizeCm)
                stmt.setDouble(6, record.minSizeCm)
                stmt.setDouble(7, record.maxWeightKg)
                stmt.setDouble(8, record.minWeightKg)
                stmt.setDouble(9, record.maxAnomalyScore)
                stmt.setDouble(10, record.bestAnomalySizeCm)
                stmt.setDouble(11, record.bestAnomalyWeightKg)
                stmt.setString(12, record.bestAnomalyTier.name)
                stmt.executeUpdate()
            }
    }

    private fun updateRecord(record: FishRecord) {
        connection
            .prepareStatement(
                """
                UPDATE player_fish_records
                SET catch_count = ?, odd_count = ?,
                    max_size_cm = ?, min_size_cm = ?,
                    max_weight_kg = ?, min_weight_kg = ?,
                    max_anomaly_score = ?, best_anomaly_size_cm = ?,
                    best_anomaly_weight_kg = ?, best_anomaly_tier = ?
                WHERE player_uuid = ? AND fish_id = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setLong(1, record.catchCount)
                stmt.setLong(2, record.oddCount)
                stmt.setDouble(3, record.maxSizeCm)
                stmt.setDouble(4, record.minSizeCm)
                stmt.setDouble(5, record.maxWeightKg)
                stmt.setDouble(6, record.minWeightKg)
                stmt.setDouble(7, record.maxAnomalyScore)
                stmt.setDouble(8, record.bestAnomalySizeCm)
                stmt.setDouble(9, record.bestAnomalyWeightKg)
                stmt.setString(10, record.bestAnomalyTier.name)
                stmt.setString(11, record.playerId.toString())
                stmt.setString(12, record.fishId)
                stmt.executeUpdate()
            }
    }

    private fun parseTier(raw: String?): AnomalyTier = AnomalyTier.entries.firstOrNull { it.name == raw } ?: AnomalyTier.NORMAL
}
