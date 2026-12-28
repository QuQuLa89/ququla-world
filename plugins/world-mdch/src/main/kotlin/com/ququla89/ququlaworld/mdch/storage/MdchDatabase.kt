package com.ququla89.ququlaworld.mdch.storage

import com.ququla89.ququlaworld.mdch.config.MdchMode
import org.sqlite.JDBC
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.util.Properties
import java.util.UUID

data class MdchPlayerSettings(
    val mineEnabled: Boolean = true,
    val digEnabled: Boolean = true,
    val cutEnabled: Boolean = true,
    val melonEnabled: Boolean = true,
    val cropEnabled: Boolean = true,
) {
    fun isEnabled(mode: MdchMode): Boolean = when (mode) {
        MdchMode.MINE -> mineEnabled
        MdchMode.DIG -> digEnabled
        MdchMode.CUT -> cutEnabled
        MdchMode.MELON -> melonEnabled
        MdchMode.CROP -> cropEnabled
    }

    fun withMode(mode: MdchMode, enabled: Boolean): MdchPlayerSettings = when (mode) {
        MdchMode.MINE -> copy(mineEnabled = enabled)
        MdchMode.DIG -> copy(digEnabled = enabled)
        MdchMode.CUT -> copy(cutEnabled = enabled)
        MdchMode.MELON -> copy(melonEnabled = enabled)
        MdchMode.CROP -> copy(cropEnabled = enabled)
    }

    fun anyEnabled(): Boolean = mineEnabled || digEnabled || cutEnabled || melonEnabled || cropEnabled

    companion object {
        fun all(enabled: Boolean): MdchPlayerSettings = MdchPlayerSettings(
            mineEnabled = enabled,
            digEnabled = enabled,
            cutEnabled = enabled,
            melonEnabled = enabled,
            cropEnabled = enabled,
        )
    }
}

data class MdchPlayerStats(
    val veinMinedBlocks: Long = 0L,
    val veinDugBlocks: Long = 0L,
    val veinCutLogs: Long = 0L,
    val veinMelonBlocks: Long = 0L,
    val cropsHarvested: Long = 0L,
) {
    fun totalVeinBlocks(): Long = veinMinedBlocks + veinDugBlocks + veinCutLogs + veinMelonBlocks
}

class MdchDatabase(dbFile: File) : Closeable {
    private val connection: Connection
    private val lock = Any()

    init {
        dbFile.parentFile?.mkdirs()
        val jdbc = JDBC()
        connection =
            jdbc.connect("jdbc:sqlite:${dbFile.absolutePath}", Properties())
                ?: error("Failed to open SQLite connection for ${dbFile.absolutePath}")
        try {
            connection.autoCommit = true
            connection.createStatement().use { stmt ->
                stmt.execute("PRAGMA journal_mode = WAL")
                stmt.execute("PRAGMA synchronous = NORMAL")
                stmt.execute("PRAGMA busy_timeout = 5000")
                stmt.execute(
                    """
                    CREATE TABLE IF NOT EXISTS player_mdch_settings (
                        player_uuid TEXT PRIMARY KEY,
                        mine_enabled INTEGER NOT NULL DEFAULT 1,
                        dig_enabled INTEGER NOT NULL DEFAULT 1,
                        cut_enabled INTEGER NOT NULL DEFAULT 1,
                        melon_enabled INTEGER NOT NULL DEFAULT 1,
                        crop_enabled INTEGER NOT NULL DEFAULT 1,
                        updated_at INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                stmt.execute(
                    """
                    CREATE TABLE IF NOT EXISTS player_mdch_stats (
                        player_uuid TEXT PRIMARY KEY,
                        vein_mined_blocks INTEGER NOT NULL DEFAULT 0,
                        vein_dug_blocks INTEGER NOT NULL DEFAULT 0,
                        vein_cut_logs INTEGER NOT NULL DEFAULT 0,
                        vein_melon_blocks INTEGER NOT NULL DEFAULT 0,
                        crops_harvested INTEGER NOT NULL DEFAULT 0,
                        updated_at INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        } catch (ex: Exception) {
            try {
                connection.close()
            } catch (_: Exception) {
            }
            throw ex
        }
    }

    fun getSettings(playerId: UUID): MdchPlayerSettings = synchronized(lock) {
        connection
            .prepareStatement(
                """
                    SELECT mine_enabled, dig_enabled, cut_enabled, melon_enabled, crop_enabled
                    FROM player_mdch_settings
                    WHERE player_uuid = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, playerId.toString())
                stmt.executeQuery().use { rs ->
                    if (rs.next()) {
                        MdchPlayerSettings(
                            mineEnabled = rs.getInt(1) != 0,
                            digEnabled = rs.getInt(2) != 0,
                            cutEnabled = rs.getInt(3) != 0,
                            melonEnabled = rs.getInt(4) != 0,
                            cropEnabled = rs.getInt(5) != 0,
                        )
                    } else {
                        MdchPlayerSettings()
                    }
                }
            }
    }

    fun saveSettings(playerId: UUID, settings: MdchPlayerSettings, nowEpochSec: Long) {
        synchronized(lock) {
            connection
                .prepareStatement(
                    """
                    INSERT INTO player_mdch_settings (
                        player_uuid, mine_enabled, dig_enabled, cut_enabled, melon_enabled, crop_enabled, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(player_uuid) DO UPDATE SET
                        mine_enabled = excluded.mine_enabled,
                        dig_enabled = excluded.dig_enabled,
                        cut_enabled = excluded.cut_enabled,
                        melon_enabled = excluded.melon_enabled,
                        crop_enabled = excluded.crop_enabled,
                        updated_at = excluded.updated_at
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, playerId.toString())
                    stmt.setInt(2, if (settings.mineEnabled) 1 else 0)
                    stmt.setInt(3, if (settings.digEnabled) 1 else 0)
                    stmt.setInt(4, if (settings.cutEnabled) 1 else 0)
                    stmt.setInt(5, if (settings.melonEnabled) 1 else 0)
                    stmt.setInt(6, if (settings.cropEnabled) 1 else 0)
                    stmt.setLong(7, nowEpochSec)
                    stmt.executeUpdate()
                }
        }
    }

    fun getStats(playerId: UUID): MdchPlayerStats = synchronized(lock) {
        queryStatsLocked(playerId)
    }

    fun addStats(
        playerId: UUID,
        mode: MdchMode,
        delta: Long,
        nowEpochSec: Long,
    ): Pair<MdchPlayerStats, MdchPlayerStats> = synchronized(lock) {
        val prevAutoCommit = connection.autoCommit
        connection.autoCommit = false
        try {
            val before = queryStatsLocked(playerId)
            if (delta <= 0L) {
                connection.commit()
                return@synchronized before to before
            }
            val after =
                when (mode) {
                    MdchMode.MINE -> before.copy(veinMinedBlocks = before.veinMinedBlocks + delta)
                    MdchMode.DIG -> before.copy(veinDugBlocks = before.veinDugBlocks + delta)
                    MdchMode.CUT -> before.copy(veinCutLogs = before.veinCutLogs + delta)
                    MdchMode.MELON -> before.copy(veinMelonBlocks = before.veinMelonBlocks + delta)
                    MdchMode.CROP -> before.copy(cropsHarvested = before.cropsHarvested + delta)
                }
            connection
                .prepareStatement(
                    """
                        INSERT INTO player_mdch_stats (
                            player_uuid, vein_mined_blocks, vein_dug_blocks, vein_cut_logs,
                            vein_melon_blocks, crops_harvested, updated_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT(player_uuid) DO UPDATE SET
                            vein_mined_blocks = excluded.vein_mined_blocks,
                            vein_dug_blocks = excluded.vein_dug_blocks,
                            vein_cut_logs = excluded.vein_cut_logs,
                            vein_melon_blocks = excluded.vein_melon_blocks,
                            crops_harvested = excluded.crops_harvested,
                            updated_at = excluded.updated_at
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, playerId.toString())
                    stmt.setLong(2, after.veinMinedBlocks)
                    stmt.setLong(3, after.veinDugBlocks)
                    stmt.setLong(4, after.veinCutLogs)
                    stmt.setLong(5, after.veinMelonBlocks)
                    stmt.setLong(6, after.cropsHarvested)
                    stmt.setLong(7, nowEpochSec)
                    stmt.executeUpdate()
                }
            connection.commit()
            before to after
        } catch (ex: Exception) {
            try {
                connection.rollback()
            } catch (_: Exception) {
            }
            throw ex
        } finally {
            connection.autoCommit = prevAutoCommit
        }
    }

    private fun queryStatsLocked(playerId: UUID): MdchPlayerStats = connection
        .prepareStatement(
            """
                SELECT vein_mined_blocks, vein_dug_blocks, vein_cut_logs, vein_melon_blocks, crops_harvested
                FROM player_mdch_stats
                WHERE player_uuid = ?
            """.trimIndent(),
        ).use { stmt ->
            stmt.setString(1, playerId.toString())
            stmt.executeQuery().use { rs ->
                if (rs.next()) {
                    MdchPlayerStats(
                        veinMinedBlocks = rs.getLong(1),
                        veinDugBlocks = rs.getLong(2),
                        veinCutLogs = rs.getLong(3),
                        veinMelonBlocks = rs.getLong(4),
                        cropsHarvested = rs.getLong(5),
                    )
                } else {
                    MdchPlayerStats()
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
