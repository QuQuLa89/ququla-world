package com.ququla89.ququlaworld.mdch

import com.ququla89.ququlaworld.mdch.config.MdchMode
import com.ququla89.ququlaworld.mdch.config.WorldMdchConfig
import com.ququla89.ququlaworld.mdch.service.WorldMdchService
import com.ququla89.ququlaworld.mdch.storage.MdchDatabase
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorldMdchServiceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `toggleAll turns off when any mode is on and turns on when all are off`() {
        val playerId = UUID.randomUUID()
        MdchDatabase(tempDir.resolve("svc-toggle.db").toFile()).use { db ->
            val service = WorldMdchService(db, WorldMdchConfig.defaults())

            val afterSingleOff = service.toggleMode(playerId, MdchMode.MINE)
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
        MdchDatabase(tempDir.resolve("svc-ach.db").toFile()).use { db ->
            val service =
                WorldMdchService(
                    database = db,
                    config = WorldMdchConfig.defaults(),
                    unlockAchievement = { _, id -> unlocked.add(id) },
                )

            assertEquals(4, WorldMdchService.defaultAchievements().size)

            service.recordAction(playerId, MdchMode.DIG, 120)
            assertEquals(listOf(WorldMdchService.ACHIEVEMENT_FIRST_VEIN), unlocked)

            service.recordAction(playerId, MdchMode.MINE, 99)
            assertEquals(listOf(WorldMdchService.ACHIEVEMENT_FIRST_VEIN), unlocked)

            service.recordAction(playerId, MdchMode.MINE, 1)
            assertTrue(WorldMdchService.ACHIEVEMENT_MINER_100 in unlocked)

            service.recordAction(playerId, MdchMode.MINE, 10)
            assertEquals(1, unlocked.count { it == WorldMdchService.ACHIEVEMENT_MINER_100 })

            service.recordAction(playerId, MdchMode.CUT, 100)
            service.recordAction(playerId, MdchMode.CROP, 100)
            assertEquals(
                setOf(
                    WorldMdchService.ACHIEVEMENT_FIRST_VEIN,
                    WorldMdchService.ACHIEVEMENT_MINER_100,
                    WorldMdchService.ACHIEVEMENT_LUMBERJACK_100,
                    WorldMdchService.ACHIEVEMENT_HARVESTER_100,
                ),
                unlocked.toSet(),
            )
            assertEquals(4, unlocked.size)
        }
    }
}
