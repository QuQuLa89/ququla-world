package com.ququla89.ququlaworld.mdc

import com.ququla89.ququlaworld.mdc.config.MdcMode
import com.ququla89.ququlaworld.mdc.config.WorldMdcConfig
import com.ququla89.ququlaworld.mdc.service.WorldMdcService
import com.ququla89.ququlaworld.mdc.storage.MdcDatabase
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorldMdcServiceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `toggleAll turns off when any mode is on and turns on when all are off`() {
        val playerId = UUID.randomUUID()
        MdcDatabase(tempDir.resolve("svc-toggle.db").toFile()).use { db ->
            val service = WorldMdcService(db, WorldMdcConfig.defaults())

            val afterSingleOff = service.toggleMode(playerId, MdcMode.MINE)
            assertFalse(afterSingleOff.mineEnabled)
            assertTrue(afterSingleOff.anyEnabled())

            val afterToggleAll1 = service.toggleAll(playerId)
            assertFalse(afterToggleAll1.anyEnabled())

            val afterToggleAll2 = service.toggleAll(playerId)
            assertTrue(afterToggleAll2.mineEnabled)
            assertTrue(afterToggleAll2.digEnabled)
            assertTrue(afterToggleAll2.cutEnabled)
            assertTrue(afterToggleAll2.melonEnabled)
            assertTrue(afterToggleAll2.cropEnabled)
        }
    }

    @Test
    fun `recordAction unlocks each achievement once and dig does not count toward miner_100`() {
        val playerId = UUID.randomUUID()
        val unlocked = mutableListOf<String>()
        MdcDatabase(tempDir.resolve("svc-ach.db").toFile()).use { db ->
            val service =
                WorldMdcService(
                    database = db,
                    config = WorldMdcConfig.defaults(),
                    unlockAchievement = { _, id -> unlocked.add(id) },
                )

            assertEquals(4, WorldMdcService.defaultAchievements().size)

            service.recordAction(playerId, MdcMode.DIG, 120)
            assertEquals(listOf(WorldMdcService.ACHIEVEMENT_FIRST_VEIN), unlocked)

            service.recordAction(playerId, MdcMode.MINE, 99)
            assertEquals(listOf(WorldMdcService.ACHIEVEMENT_FIRST_VEIN), unlocked)

            service.recordAction(playerId, MdcMode.MINE, 1)
            assertTrue(WorldMdcService.ACHIEVEMENT_MINER_100 in unlocked)

            service.recordAction(playerId, MdcMode.MINE, 10)
            assertEquals(1, unlocked.count { it == WorldMdcService.ACHIEVEMENT_MINER_100 })

            service.recordAction(playerId, MdcMode.CUT, 100)
            service.recordAction(playerId, MdcMode.CROP, 100)
            assertEquals(
                setOf(
                    WorldMdcService.ACHIEVEMENT_FIRST_VEIN,
                    WorldMdcService.ACHIEVEMENT_MINER_100,
                    WorldMdcService.ACHIEVEMENT_LUMBERJACK_100,
                    WorldMdcService.ACHIEVEMENT_HARVESTER_100,
                ),
                unlocked.toSet(),
            )
            assertEquals(4, unlocked.size)
        }
    }
}
