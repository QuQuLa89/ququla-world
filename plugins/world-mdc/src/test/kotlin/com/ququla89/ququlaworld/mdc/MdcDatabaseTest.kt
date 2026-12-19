package com.ququla89.ququlaworld.mdc

import com.ququla89.ququlaworld.mdc.config.MdcMode
import com.ququla89.ququlaworld.mdc.storage.MdcDatabase
import com.ququla89.ququlaworld.mdc.storage.MdcPlayerSettings
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MdcDatabaseTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `settings default to all enabled and persist across reopen`() {
        val playerId = UUID.randomUUID()
        val dbFile = tempDir.resolve("settings.db").toFile()

        MdcDatabase(dbFile).use { db ->
            val initial = db.getSettings(playerId)
            assertTrue(initial.mineEnabled)
            assertTrue(initial.digEnabled)
            assertTrue(initial.cutEnabled)
            assertTrue(initial.melonEnabled)
            assertTrue(initial.cropEnabled)

            val updated = initial.withMode(MdcMode.CUT, false).withMode(MdcMode.CROP, false)
            db.saveSettings(playerId, updated, 1_000L)
        }

        MdcDatabase(dbFile).use { db ->
            val reloaded = db.getSettings(playerId)
            assertTrue(reloaded.mineEnabled)
            assertTrue(reloaded.digEnabled)
            assertFalse(reloaded.cutEnabled)
            assertTrue(reloaded.melonEnabled)
            assertFalse(reloaded.cropEnabled)

            db.saveSettings(playerId, MdcPlayerSettings.all(false), 1_010L)
            assertFalse(db.getSettings(playerId).anyEnabled())
        }
    }

    @Test
    fun `addStats atomically accumulates per mode and persists`() {
        val playerId = UUID.randomUUID()
        val dbFile = tempDir.resolve("stats.db").toFile()

        MdcDatabase(dbFile).use { db ->
            val (before1, after1) = db.addStats(playerId, MdcMode.MINE, 12L, 1_000L)
            assertEquals(0L, before1.veinMinedBlocks)
            assertEquals(12L, after1.veinMinedBlocks)

            val (before2, after2) = db.addStats(playerId, MdcMode.CROP, 25L, 1_005L)
            assertEquals(12L, before2.veinMinedBlocks)
            assertEquals(25L, after2.cropsHarvested)
            assertEquals(12L, after2.totalVeinBlocks())

            val (beforeZero, afterZero) = db.addStats(playerId, MdcMode.MINE, 0L, 1_010L)
            assertEquals(beforeZero, afterZero)
        }

        MdcDatabase(dbFile).use { db ->
            val stats = db.getStats(playerId)
            assertEquals(12L, stats.veinMinedBlocks)
            assertEquals(25L, stats.cropsHarvested)
        }
    }
}
