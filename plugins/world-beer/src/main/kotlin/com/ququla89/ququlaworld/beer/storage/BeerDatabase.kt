package com.ququla89.ququlaworld.beer.storage

import com.ququla89.ququlaworld.beer.service.BeerRank
import org.bukkit.Material
import org.sqlite.JDBC
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.sql.Types
import java.util.Properties
import java.util.UUID

data class StillPos(val world: String, val x: Int, val y: Int, val z: Int)

enum class StillBatchStatus {
    PREPARING,
    BREWING,
    ;

    companion object {
        fun fromName(raw: String?): StillBatchStatus = entries.firstOrNull { it.name == raw } ?: PREPARING
    }
}

data class StillBatch(
    val pos: StillPos,
    val ownerId: UUID,
    val status: StillBatchStatus,
    val bottleCount: Int,
    val ingredients: Map<Material, Int>,
    val startedAtEpochSec: Long?,
    val readyAtEpochSec: Long?,
)

data class BeerRecord(
    val playerId: UUID,
    val recipeId: String,
    val brewedCount: Long,
    val deliveredCount: Long,
    val bestRank: BeerRank?,
    val bestScore: Double?,
)

data class PlayerBeerSummary(val discoveredRecipes: Int, val totalBrewed: Long, val totalDelivered: Long)

class BeerDatabase(dbFile: File) : Closeable {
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
                CREATE TABLE IF NOT EXISTS active_brewing_stills (
                    world TEXT NOT NULL,
                    x INTEGER NOT NULL,
                    y INTEGER NOT NULL,
                    z INTEGER NOT NULL,
                    owner_uuid TEXT NOT NULL,
                    status TEXT NOT NULL,
                    bottle_count INTEGER NOT NULL,
                    ingredients_data TEXT NOT NULL,
                    started_at INTEGER,
                    ready_at INTEGER,
                    PRIMARY KEY (world, x, y, z)
                )
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS player_beer_records (
                    player_uuid TEXT NOT NULL,
                    recipe_id TEXT NOT NULL,
                    brewed_count INTEGER NOT NULL DEFAULT 0,
                    delivered_count INTEGER NOT NULL DEFAULT 0,
                    best_rank TEXT,
                    best_score REAL,
                    PRIMARY KEY (player_uuid, recipe_id)
                )
                """.trimIndent(),
            )
        }
    }

    fun loadAllStills(): Map<StillPos, StillBatch> = synchronized(lock) {
        val result = LinkedHashMap<StillPos, StillBatch>()
        connection
            .prepareStatement(
                """
                SELECT world, x, y, z, owner_uuid, status, bottle_count, ingredients_data, started_at, ready_at
                FROM active_brewing_stills
                """.trimIndent(),
            ).use { stmt ->
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        val pos =
                            StillPos(
                                world = rs.getString("world"),
                                x = rs.getInt("x"),
                                y = rs.getInt("y"),
                                z = rs.getInt("z"),
                            )
                        val ownerId = UUID.fromString(rs.getString("owner_uuid"))
                        val status = StillBatchStatus.fromName(rs.getString("status"))
                        val bottleCount = rs.getInt("bottle_count")
                        val ingredients = deserializeIngredients(rs.getString("ingredients_data"))
                        val rawStart = rs.getLong("started_at")
                        val startedAt = if (rs.wasNull()) null else rawStart
                        val rawReady = rs.getLong("ready_at")
                        val readyAt = if (rs.wasNull()) null else rawReady
                        result[pos] =
                            StillBatch(
                                pos = pos,
                                ownerId = ownerId,
                                status = status,
                                bottleCount = bottleCount,
                                ingredients = ingredients,
                                startedAtEpochSec = startedAt,
                                readyAtEpochSec = readyAt,
                            )
                    }
                }
            }
        result
    }

    fun upsertStill(batch: StillBatch) = synchronized(lock) {
        connection
            .prepareStatement(
                """
                INSERT INTO active_brewing_stills
                    (world, x, y, z, owner_uuid, status, bottle_count, ingredients_data, started_at, ready_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(world, x, y, z) DO UPDATE SET
                    owner_uuid = excluded.owner_uuid,
                    status = excluded.status,
                    bottle_count = excluded.bottle_count,
                    ingredients_data = excluded.ingredients_data,
                    started_at = excluded.started_at,
                    ready_at = excluded.ready_at
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, batch.pos.world)
                stmt.setInt(2, batch.pos.x)
                stmt.setInt(3, batch.pos.y)
                stmt.setInt(4, batch.pos.z)
                stmt.setString(5, batch.ownerId.toString())
                stmt.setString(6, batch.status.name)
                stmt.setInt(7, batch.bottleCount)
                stmt.setString(8, serializeIngredients(batch.ingredients))
                if (batch.startedAtEpochSec != null) {
                    stmt.setLong(9, batch.startedAtEpochSec)
                } else {
                    stmt.setNull(9, Types.INTEGER)
                }
                if (batch.readyAtEpochSec != null) {
                    stmt.setLong(10, batch.readyAtEpochSec)
                } else {
                    stmt.setNull(10, Types.INTEGER)
                }
                stmt.executeUpdate()
            }
    }

    fun deleteStill(pos: StillPos) = synchronized(lock) {
        connection
            .prepareStatement("DELETE FROM active_brewing_stills WHERE world = ? AND x = ? AND y = ? AND z = ?")
            .use { stmt ->
                stmt.setString(1, pos.world)
                stmt.setInt(2, pos.x)
                stmt.setInt(3, pos.y)
                stmt.setInt(4, pos.z)
                stmt.executeUpdate()
            }
    }

    fun recordBrewed(playerId: UUID, recipeId: String, amount: Int, rank: BeerRank, score: Double) =
        synchronized(lock) {
            if (amount <= 0) return@synchronized
            val uuid = playerId.toString()
            val prevAutoCommit = connection.autoCommit
            connection.autoCommit = false
            try {
                var existingBrewed = 0L
                var existingDelivered = 0L
                var existingRank: BeerRank? = null
                var existingScore: Double? = null
                connection
                    .prepareStatement(
                        """
                        SELECT brewed_count, delivered_count, best_rank, best_score
                        FROM player_beer_records
                        WHERE player_uuid = ? AND recipe_id = ?
                        """.trimIndent(),
                    ).use { stmt ->
                        stmt.setString(1, uuid)
                        stmt.setString(2, recipeId)
                        stmt.executeQuery().use { rs ->
                            if (rs.next()) {
                                existingBrewed = rs.getLong("brewed_count")
                                existingDelivered = rs.getLong("delivered_count")
                                existingRank = BeerRank.fromName(rs.getString("best_rank"))
                                val rawScore = rs.getDouble("best_score")
                                existingScore = if (rs.wasNull()) null else rawScore
                            }
                        }
                    }

                val newRank =
                    if (existingRank == null || rank.order > existingRank.order) {
                        rank
                    } else {
                        existingRank
                    }
                val newScore =
                    if (existingScore == null || score > existingScore) {
                        score
                    } else {
                        existingScore
                    }

                connection
                    .prepareStatement(
                        """
                        INSERT INTO player_beer_records
                            (player_uuid, recipe_id, brewed_count, delivered_count, best_rank, best_score)
                        VALUES (?, ?, ?, ?, ?, ?)
                        ON CONFLICT(player_uuid, recipe_id) DO UPDATE SET
                            brewed_count = excluded.brewed_count,
                            best_rank = excluded.best_rank,
                            best_score = excluded.best_score
                        """.trimIndent(),
                    ).use { stmt ->
                        stmt.setString(1, uuid)
                        stmt.setString(2, recipeId)
                        stmt.setLong(3, existingBrewed + amount.toLong())
                        stmt.setLong(4, existingDelivered)
                        stmt.setString(5, newRank.name)
                        stmt.setDouble(6, newScore)
                        stmt.executeUpdate()
                    }
                connection.commit()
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

    fun recordDelivered(playerId: UUID, recipeId: String, amount: Int) = synchronized(lock) {
        if (amount <= 0) return@synchronized
        val uuid = playerId.toString()
        connection
            .prepareStatement(
                """
                INSERT INTO player_beer_records (player_uuid, recipe_id, brewed_count, delivered_count)
                VALUES (?, ?, 0, ?)
                ON CONFLICT(player_uuid, recipe_id) DO UPDATE SET
                    delivered_count = delivered_count + excluded.delivered_count
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, uuid)
                stmt.setString(2, recipeId)
                stmt.setLong(3, amount.toLong())
                stmt.executeUpdate()
            }
    }

    fun getPlayerRecords(playerId: UUID): Map<String, BeerRecord> = synchronized(lock) {
        val result = LinkedHashMap<String, BeerRecord>()
        connection
            .prepareStatement(
                """
                SELECT recipe_id, brewed_count, delivered_count, best_rank, best_score
                FROM player_beer_records
                WHERE player_uuid = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, playerId.toString())
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        val recipeId = rs.getString("recipe_id")
                        val rawScore = rs.getDouble("best_score")
                        val score = if (rs.wasNull()) null else rawScore
                        result[recipeId] =
                            BeerRecord(
                                playerId = playerId,
                                recipeId = recipeId,
                                brewedCount = rs.getLong("brewed_count"),
                                deliveredCount = rs.getLong("delivered_count"),
                                bestRank = BeerRank.fromName(rs.getString("best_rank")),
                                bestScore = score,
                            )
                    }
                }
            }
        result
    }

    fun getPlayerSummary(playerId: UUID): PlayerBeerSummary = synchronized(lock) {
        connection
            .prepareStatement(
                """
                SELECT
                    COALESCE(SUM(CASE WHEN brewed_count > 0 THEN 1 ELSE 0 END), 0) AS discovered_count,
                    COALESCE(SUM(brewed_count), 0) AS total_brewed,
                    COALESCE(SUM(delivered_count), 0) AS total_delivered
                FROM player_beer_records
                WHERE player_uuid = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, playerId.toString())
                stmt.executeQuery().use { rs ->
                    if (rs.next()) {
                        PlayerBeerSummary(
                            discoveredRecipes = rs.getInt("discovered_count"),
                            totalBrewed = rs.getLong("total_brewed"),
                            totalDelivered = rs.getLong("total_delivered"),
                        )
                    } else {
                        PlayerBeerSummary(0, 0L, 0L)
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

    companion object {
        fun serializeIngredients(ingredients: Map<Material, Int>): String = ingredients.entries
            .filter { it.value > 0 }
            .sortedBy { it.key.name }
            .joinToString(";") { "${it.key.name}:${it.value}" }

        fun deserializeIngredients(raw: String?): Map<Material, Int> {
            if (raw.isNullOrBlank()) return emptyMap()
            val result = LinkedHashMap<Material, Int>()
            for (part in raw.split(";")) {
                val sep = part.indexOf(':')
                if (sep <= 0) continue
                val matName = part.substring(0, sep).trim()
                val count = part.substring(sep + 1).trim().toIntOrNull() ?: continue
                if (count <= 0) continue
                val material =
                    try {
                        Material.valueOf(matName)
                    } catch (_: IllegalArgumentException) {
                        continue
                    }
                result[material] = (result[material] ?: 0) + count
            }
            return result
        }
    }
}
