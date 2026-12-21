package com.ququla89.ququlaworld.stew.storage

import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.service.StewRank
import org.bukkit.Material
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

data class CauldronPos(val world: String, val x: Int, val y: Int, val z: Int)

enum class CauldronBatchStatus {
    PREPARING,
    SIMMERING,
    ;

    companion object {
        fun fromName(raw: String?): CauldronBatchStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: PREPARING
    }
}

data class CauldronBatch(
    val pos: CauldronPos,
    val ownerId: UUID,
    val status: CauldronBatchStatus,
    val bowlCount: Int,
    val hasWaterBucket: Boolean,
    val fireType: StewFireType,
    val ingredients: Map<Material, Int>,
    val startedAtEpochSec: Long?,
    val readyAtEpochSec: Long?,
)

data class PlayerStewRecord(
    val playerId: UUID,
    val recipeId: String,
    val cookedCount: Int,
    val deliveredCount: Int,
    val highestRank: StewRank,
    val firstCookedAtEpochSec: Long,
)

data class StewPlayerSummary(
    val discoveredRecipes: Int,
    val discoveredSpecialtyRecipes: Int,
    val totalCooked: Int,
    val totalDelivered: Int,
    val hasExquisiteCook: Boolean,
)

class StewDatabase(dbFile: File) : Closeable {
    private val connection: Connection

    init {
        dbFile.parentFile?.mkdirs()
        connection = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
        connection.createStatement().use { stmt ->
            stmt.execute("PRAGMA journal_mode=WAL;")
            stmt.execute("PRAGMA busy_timeout=5000;")
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS active_cauldrons (
                    world TEXT NOT NULL,
                    x INTEGER NOT NULL,
                    y INTEGER NOT NULL,
                    z INTEGER NOT NULL,
                    owner_id TEXT NOT NULL,
                    status TEXT NOT NULL,
                    bowl_count INTEGER NOT NULL,
                    has_water_bucket INTEGER NOT NULL,
                    fire_type TEXT NOT NULL,
                    ingredients TEXT NOT NULL,
                    started_at INTEGER,
                    ready_at INTEGER,
                    PRIMARY KEY (world, x, y, z)
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS player_stew_records (
                    player_id TEXT NOT NULL,
                    recipe_id TEXT NOT NULL,
                    cooked_count INTEGER NOT NULL DEFAULT 0,
                    delivered_count INTEGER NOT NULL DEFAULT 0,
                    highest_rank TEXT NOT NULL,
                    first_cooked_at INTEGER NOT NULL,
                    PRIMARY KEY (player_id, recipe_id)
                );
                """.trimIndent(),
            )
        }
    }

    @Synchronized
    fun saveCauldron(batch: CauldronBatch) {
        val sql =
            """
            INSERT INTO active_cauldrons (
                world, x, y, z, owner_id, status, bowl_count, has_water_bucket,
                fire_type, ingredients, started_at, ready_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(world, x, y, z) DO UPDATE SET
                owner_id = excluded.owner_id,
                status = excluded.status,
                bowl_count = excluded.bowl_count,
                has_water_bucket = excluded.has_water_bucket,
                fire_type = excluded.fire_type,
                ingredients = excluded.ingredients,
                started_at = excluded.started_at,
                ready_at = excluded.ready_at;
            """.trimIndent()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, batch.pos.world)
            stmt.setInt(2, batch.pos.x)
            stmt.setInt(3, batch.pos.y)
            stmt.setInt(4, batch.pos.z)
            stmt.setString(5, batch.ownerId.toString())
            stmt.setString(6, batch.status.name)
            stmt.setInt(7, batch.bowlCount)
            stmt.setInt(8, if (batch.hasWaterBucket) 1 else 0)
            stmt.setString(9, batch.fireType.name)
            stmt.setString(10, serializeIngredients(batch.ingredients))
            if (batch.startedAtEpochSec != null) {
                stmt.setLong(11, batch.startedAtEpochSec)
            } else {
                stmt.setNull(11, java.sql.Types.INTEGER)
            }
            if (batch.readyAtEpochSec != null) {
                stmt.setLong(12, batch.readyAtEpochSec)
            } else {
                stmt.setNull(12, java.sql.Types.INTEGER)
            }
            stmt.executeUpdate()
        }
    }

    @Synchronized
    fun getCauldron(pos: CauldronPos): CauldronBatch? {
        val sql =
            """
            SELECT world, x, y, z, owner_id, status, bowl_count, has_water_bucket,
                   fire_type, ingredients, started_at, ready_at
            FROM active_cauldrons
            WHERE world = ? AND x = ? AND y = ? AND z = ?;
            """.trimIndent()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, pos.world)
            stmt.setInt(2, pos.x)
            stmt.setInt(3, pos.y)
            stmt.setInt(4, pos.z)
            stmt.executeQuery().use { rs ->
                return if (rs.next()) readCauldronRow(rs) else null
            }
        }
    }

    @Synchronized
    fun loadAllCauldrons(): List<CauldronBatch> {
        val sql =
            """
            SELECT world, x, y, z, owner_id, status, bowl_count, has_water_bucket,
                   fire_type, ingredients, started_at, ready_at
            FROM active_cauldrons;
            """.trimIndent()
        val result = mutableListOf<CauldronBatch>()
        connection.prepareStatement(sql).use { stmt ->
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    result.add(readCauldronRow(rs))
                }
            }
        }
        return result
    }

    @Synchronized
    fun deleteCauldron(pos: CauldronPos): Boolean {
        val sql = "DELETE FROM active_cauldrons WHERE world = ? AND x = ? AND y = ? AND z = ?;"
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, pos.world)
            stmt.setInt(2, pos.x)
            stmt.setInt(3, pos.y)
            stmt.setInt(4, pos.z)
            return stmt.executeUpdate() > 0
        }
    }

    @Synchronized
    fun recordCooked(playerId: UUID, recipeId: String, count: Int, rank: StewRank, nowEpochSec: Long) {
        if (count <= 0) return
        val existing = getPlayerRecord(playerId, recipeId)
        val newRank =
            if (existing == null || rank.tier > existing.highestRank.tier) {
                rank
            } else {
                existing.highestRank
            }
        val sql =
            """
            INSERT INTO player_stew_records (
                player_id, recipe_id, cooked_count, delivered_count, highest_rank, first_cooked_at
            ) VALUES (?, ?, ?, 0, ?, ?)
            ON CONFLICT(player_id, recipe_id) DO UPDATE SET
                cooked_count = cooked_count + excluded.cooked_count,
                highest_rank = excluded.highest_rank;
            """.trimIndent()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, playerId.toString())
            stmt.setString(2, recipeId)
            stmt.setInt(3, count)
            stmt.setString(4, newRank.name)
            stmt.setLong(5, existing?.firstCookedAtEpochSec ?: nowEpochSec)
            stmt.executeUpdate()
        }
    }

    @Synchronized
    fun recordDelivered(playerId: UUID, recipeId: String, count: Int, rank: StewRank, nowEpochSec: Long) {
        if (count <= 0) return
        val existing = getPlayerRecord(playerId, recipeId)
        val newRank =
            if (existing == null || rank.tier > existing.highestRank.tier) {
                rank
            } else {
                existing.highestRank
            }
        val sql =
            """
            INSERT INTO player_stew_records (
                player_id, recipe_id, cooked_count, delivered_count, highest_rank, first_cooked_at
            ) VALUES (?, ?, 0, ?, ?, ?)
            ON CONFLICT(player_id, recipe_id) DO UPDATE SET
                delivered_count = delivered_count + excluded.delivered_count,
                highest_rank = excluded.highest_rank;
            """.trimIndent()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, playerId.toString())
            stmt.setString(2, recipeId)
            stmt.setInt(3, count)
            stmt.setString(4, newRank.name)
            stmt.setLong(5, existing?.firstCookedAtEpochSec ?: nowEpochSec)
            stmt.executeUpdate()
        }
    }

    @Synchronized
    fun getPlayerRecord(playerId: UUID, recipeId: String): PlayerStewRecord? {
        val sql =
            """
            SELECT player_id, recipe_id, cooked_count, delivered_count, highest_rank, first_cooked_at
            FROM player_stew_records
            WHERE player_id = ? AND recipe_id = ?;
            """.trimIndent()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, playerId.toString())
            stmt.setString(2, recipeId)
            stmt.executeQuery().use { rs ->
                return if (rs.next()) readRecordRow(rs) else null
            }
        }
    }

    @Synchronized
    fun getPlayerRecords(playerId: UUID): Map<String, PlayerStewRecord> {
        val sql =
            """
            SELECT player_id, recipe_id, cooked_count, delivered_count, highest_rank, first_cooked_at
            FROM player_stew_records
            WHERE player_id = ?;
            """.trimIndent()
        val map = linkedMapOf<String, PlayerStewRecord>()
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, playerId.toString())
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val rec = readRecordRow(rs)
                    map[rec.recipeId] = rec
                }
            }
        }
        return map
    }

    @Synchronized
    fun getPlayerSummary(playerId: UUID, fallbackRecipeId: String): StewPlayerSummary {
        val records = getPlayerRecords(playerId).values
        return StewPlayerSummary(
            discoveredRecipes = records.count { it.cookedCount > 0 },
            discoveredSpecialtyRecipes = records.count { it.cookedCount > 0 && it.recipeId != fallbackRecipeId },
            totalCooked = records.sumOf { it.cookedCount },
            totalDelivered = records.sumOf { it.deliveredCount },
            hasExquisiteCook = records.any { it.cookedCount > 0 && it.highestRank == StewRank.EXQUISITE },
        )
    }

    private fun readCauldronRow(rs: java.sql.ResultSet): CauldronBatch {
        val startedRaw = rs.getLong("started_at")
        val startedAt = if (rs.wasNull()) null else startedRaw
        val readyRaw = rs.getLong("ready_at")
        val readyAt = if (rs.wasNull()) null else readyRaw
        return CauldronBatch(
            pos =
            CauldronPos(
                world = rs.getString("world"),
                x = rs.getInt("x"),
                y = rs.getInt("y"),
                z = rs.getInt("z"),
            ),
            ownerId = UUID.fromString(rs.getString("owner_id")),
            status = CauldronBatchStatus.fromName(rs.getString("status")),
            bowlCount = rs.getInt("bowl_count").coerceAtLeast(0),
            hasWaterBucket = rs.getInt("has_water_bucket") != 0,
            fireType = StewFireType.fromConfigKey(rs.getString("fire_type")) ?: StewFireType.CAMPFIRE,
            ingredients = deserializeIngredients(rs.getString("ingredients")),
            startedAtEpochSec = startedAt,
            readyAtEpochSec = readyAt,
        )
    }

    private fun readRecordRow(rs: java.sql.ResultSet): PlayerStewRecord = PlayerStewRecord(
        playerId = UUID.fromString(rs.getString("player_id")),
        recipeId = rs.getString("recipe_id"),
        cookedCount = rs.getInt("cooked_count"),
        deliveredCount = rs.getInt("delivered_count"),
        highestRank = StewRank.fromName(rs.getString("highest_rank")) ?: StewRank.COMMON,
        firstCookedAtEpochSec = rs.getLong("first_cooked_at"),
    )

    override fun close() {
        connection.close()
    }

    companion object {
        fun serializeIngredients(ingredients: Map<Material, Int>): String = ingredients.entries
            .filter { it.value > 0 }
            .sortedBy { it.key.name }
            .joinToString(";") { "${it.key.name}:${it.value}" }

        fun deserializeIngredients(raw: String?): Map<Material, Int> {
            if (raw.isNullOrBlank()) return emptyMap()
            val map = linkedMapOf<Material, Int>()
            for (part in raw.split(";")) {
                val pieces = part.split(":")
                if (pieces.size != 2) continue
                val material = Material.matchMaterial(pieces[0].trim()) ?: continue
                val count = pieces[1].trim().toIntOrNull() ?: continue
                if (count > 0) {
                    map[material] = (map[material] ?: 0) + count
                }
            }
            return map
        }
    }
}
