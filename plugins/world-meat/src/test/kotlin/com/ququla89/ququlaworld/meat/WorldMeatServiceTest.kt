package com.ququla89.ququlaworld.meat

import com.ququla89.ququlaworld.meat.config.MeatDefinition
import com.ququla89.ququlaworld.meat.config.WorldMeatConfig
import com.ququla89.ququlaworld.meat.service.CampfireKind
import com.ququla89.ququlaworld.meat.service.JobSyncStatus
import com.ququla89.ququlaworld.meat.service.SmokeRank
import com.ququla89.ququlaworld.meat.service.SmokingOutcome
import com.ququla89.ququlaworld.meat.service.WorldMeatService
import com.ququla89.ququlaworld.meat.storage.BarrelPos
import com.ququla89.ququlaworld.meat.storage.MeatDatabase
import org.bukkit.Material
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorldMeatServiceTest {
    @TempDir
    lateinit var tempDir: Path

    private fun testConfig(): WorldMeatConfig {
        val meats =
            linkedMapOf(
                "beef" to MeatDefinition("beef", "燻製牛肉", Material.BEEF, Material.COOKED_BEEF, 16L),
                "pork" to MeatDefinition("pork", "燻製豚肉", Material.PORKCHOP, Material.COOKED_PORKCHOP, 16L),
            )
        return WorldMeatConfig(
            durationSeconds = 120L,
            meatsById = meats,
            meatsByRawMaterial = meats.values.associateByTo(LinkedHashMap()) { it.rawMaterial },
            woodsByMaterial = WorldMeatConfig.defaultWoods(),
        )
    }

    @Test
    fun `startOrKeepJob keeps owner and timer when unchanged and resets when changed`() {
        val ownerA = UUID.randomUUID()
        val ownerB = UUID.randomUUID()
        val pos = BarrelPos("world", 0, 70, 0)
        var nowSec = 1_000L
        val clock =
            object : Clock() {
                override fun getZone() = ZoneOffset.UTC

                override fun withZone(zone: java.time.ZoneId?) = this

                override fun instant(): Instant = Instant.ofEpochSecond(nowSec)
            }

        MeatDatabase(tempDir.resolve("svc-jobs.db").toFile()).use { db ->
            val service = WorldMeatService(db, testConfig(), clock)

            val started = service.startOrKeepJob(pos, ownerA, CampfireKind.NORMAL, "fp1")
            assertEquals(JobSyncStatus.STARTED, started.status)
            assertEquals(ownerA, started.job.ownerId)
            assertEquals(1_120L, started.job.readyAtEpochSec)

            nowSec = 1_050L
            val unchanged = service.startOrKeepJob(pos, ownerB, CampfireKind.NORMAL, "fp1")
            assertEquals(JobSyncStatus.UNCHANGED, unchanged.status)
            assertEquals(ownerA, unchanged.job.ownerId)
            assertEquals(1_120L, unchanged.job.readyAtEpochSec)

            val reset = service.startOrKeepJob(pos, ownerB, CampfireKind.NORMAL, "fp2")
            assertEquals(JobSyncStatus.RESET, reset.status)
            assertEquals(ownerB, reset.job.ownerId)
            assertEquals(1_170L, reset.job.readyAtEpochSec)
        }
    }

    @Test
    fun `appraisal blocks removed meats and meat_master ignores delivered-only records`() {
        val playerId = UUID.randomUUID()
        val unlocked = mutableSetOf<String>()
        MeatDatabase(tempDir.resolve("svc-ach.db").toFile()).use { db ->
            val service =
                WorldMeatService(
                    database = db,
                    config = testConfig(),
                    unlockAchievement = { _, id -> unlocked.add(id) },
                )

            val invalid = service.appraiseSmokedMeat("deleted_meat", SmokeRank.EXQUISITE, 3)
            assertEquals(0L, invalid.points)
            assertEquals(0, invalid.itemCount)

            val valid = service.appraiseSmokedMeat("beef", SmokeRank.PRIME, 2)
            assertEquals(80L, valid.points)
            assertEquals(2, valid.itemCount)
            assertEquals(setOf(WorldMeatService.ACHIEVEMENT_FIRST_MEAT_DELIVERY), valid.achievementsToUnlock)

            // Delivering someone else's pork does not count toward meat_master
            service.recordMeatDelivered(playerId, "pork", 1)
            val outcome = SmokingOutcome(90.0, 90.0, 90.0, SmokeRank.EXQUISITE, CampfireKind.SOUL, false, "サクラ・真紅・歪んだ")
            service.recordSmokingCompleted(playerId, mapOf("beef" to 1), outcome)

            assertTrue(WorldMeatService.ACHIEVEMENT_FIRST_SMOKE in unlocked)
            assertTrue(WorldMeatService.ACHIEVEMENT_EXQUISITE_SMOKE in unlocked)
            assertFalse(WorldMeatService.ACHIEVEMENT_MEAT_MASTER in unlocked)
            assertEquals(1, service.getPlayerSummary(playerId).discoveredMeats)

            service.recordSmokingCompleted(playerId, mapOf("pork" to 1), outcome)
            assertTrue(WorldMeatService.ACHIEVEMENT_MEAT_MASTER in unlocked)
            assertEquals(2, service.getPlayerSummary(playerId).discoveredMeats)
        }
    }
}
