package com.ququla89.ququlaworld.meat

import com.ququla89.ququlaworld.meat.config.MeatDefinition
import com.ququla89.ququlaworld.meat.config.WorldMeatConfig
import com.ququla89.ququlaworld.meat.listener.DueJobResolution
import com.ququla89.ququlaworld.meat.listener.SmokerBarrelListener
import com.ququla89.ququlaworld.meat.service.CampfireKind
import com.ququla89.ququlaworld.meat.service.SmokingCalculator
import com.ququla89.ququlaworld.meat.service.WorldMeatService
import com.ququla89.ququlaworld.meat.storage.BarrelPos
import com.ququla89.ququlaworld.meat.storage.MeatDatabase
import org.bukkit.Material
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SmokerBarrelListenerTest {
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

    private fun mutableClock(nowProvider: () -> Long): Clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = Instant.ofEpochSecond(nowProvider())
    }

    @Test
    fun `resolveDueJob completes when fingerprint and campfire match`() {
        val ownerId = UUID.randomUUID()
        val pos = BarrelPos("world", 10, 64, 20)
        var nowSec = 1_000L
        val meats = mapOf(Material.BEEF to 2)
        val woods = mapOf(Material.OAK_LOG to 4)
        val fp = SmokingCalculator.buildFingerprint(meats, woods, CampfireKind.NORMAL)

        MeatDatabase(tempDir.resolve("complete.db").toFile()).use { db ->
            val service = WorldMeatService(db, testConfig(), mutableClock { nowSec })
            val started = service.startOrKeepJob(pos, ownerId, CampfireKind.NORMAL, fp)
            nowSec = 1_125L

            var completed = false
            val resolution =
                SmokerBarrelListener.resolveDueJob(
                    service = service,
                    job = started.job,
                    actorId = ownerId,
                    campfire = CampfireKind.NORMAL,
                    meatCounts = meats,
                    woodCounts = woods,
                    onComplete = { completed = true },
                )

            assertEquals(DueJobResolution.COMPLETED, resolution)
            assertTrue(completed)
        }
    }

    @Test
    fun `resolveDueJob rejects completion and resets job when barrel contents changed after readyAt`() {
        val ownerId = UUID.randomUUID()
        val pos = BarrelPos("world", 10, 64, 20)
        var nowSec = 1_000L
        val initialMeats = mapOf(Material.BEEF to 1)
        val initialWoods = mapOf(Material.OAK_LOG to 1)
        val initialFp = SmokingCalculator.buildFingerprint(initialMeats, initialWoods, CampfireKind.NORMAL)

        val swappedMeats = mapOf(Material.BEEF to 64 * 16)
        val swappedWoods = mapOf(Material.CHERRY_LOG to 64, Material.CRIMSON_STEM to 64)
        val swappedFp = SmokingCalculator.buildFingerprint(swappedMeats, swappedWoods, CampfireKind.NORMAL)

        MeatDatabase(tempDir.resolve("contents-changed.db").toFile()).use { db ->
            val service = WorldMeatService(db, testConfig(), mutableClock { nowSec })
            val started = service.startOrKeepJob(pos, ownerId, CampfireKind.NORMAL, initialFp)
            nowSec = 1_200L

            var completed = false
            val resolution =
                SmokerBarrelListener.resolveDueJob(
                    service = service,
                    job = started.job,
                    actorId = ownerId,
                    campfire = CampfireKind.NORMAL,
                    meatCounts = swappedMeats,
                    woodCounts = swappedWoods,
                    onComplete = { completed = true },
                )

            assertEquals(DueJobResolution.RESET, resolution)
            assertFalse(completed)
            val resetJob = assertNotNull(service.getJob(pos))
            assertEquals(swappedFp, resetJob.fingerprint)
            assertEquals(1_320L, resetJob.readyAtEpochSec)
        }
    }

    @Test
    fun `resolveDueJob rejects completion and resets job when campfire kind changed after readyAt`() {
        val ownerId = UUID.randomUUID()
        val pos = BarrelPos("world", 10, 64, 20)
        var nowSec = 1_000L
        val meats = mapOf(Material.BEEF to 4)
        val woods = mapOf(Material.OAK_LOG to 8)
        val initialFp = SmokingCalculator.buildFingerprint(meats, woods, CampfireKind.NORMAL)
        val soulFp = SmokingCalculator.buildFingerprint(meats, woods, CampfireKind.SOUL)

        MeatDatabase(tempDir.resolve("campfire-changed.db").toFile()).use { db ->
            val service = WorldMeatService(db, testConfig(), mutableClock { nowSec })
            val started = service.startOrKeepJob(pos, ownerId, CampfireKind.NORMAL, initialFp)
            nowSec = 1_150L

            var completed = false
            val resolution =
                SmokerBarrelListener.resolveDueJob(
                    service = service,
                    job = started.job,
                    actorId = ownerId,
                    campfire = CampfireKind.SOUL,
                    meatCounts = meats,
                    woodCounts = woods,
                    onComplete = { completed = true },
                )

            assertEquals(DueJobResolution.RESET, resolution)
            assertFalse(completed)
            val resetJob = assertNotNull(service.getJob(pos))
            assertEquals(CampfireKind.SOUL, resetJob.campfireKind)
            assertEquals(soulFp, resetJob.fingerprint)
            assertEquals(1_270L, resetJob.readyAtEpochSec)
        }
    }

    @Test
    fun `resolveDueJob cancels job when campfire is unlit or reset is disallowed`() {
        val ownerId = UUID.randomUUID()
        val pos = BarrelPos("world", 10, 64, 20)
        var nowSec = 1_000L
        val meats = mapOf(Material.BEEF to 1)
        val woods = mapOf(Material.OAK_LOG to 1)
        val fp = SmokingCalculator.buildFingerprint(meats, woods, CampfireKind.NORMAL)

        MeatDatabase(tempDir.resolve("cancel.db").toFile()).use { db ->
            val service = WorldMeatService(db, testConfig(), mutableClock { nowSec })
            val started = service.startOrKeepJob(pos, ownerId, CampfireKind.NORMAL, fp)
            nowSec = 1_150L

            var completed = false
            val unlitResolution =
                SmokerBarrelListener.resolveDueJob(
                    service = service,
                    job = started.job,
                    actorId = ownerId,
                    campfire = null,
                    meatCounts = meats,
                    woodCounts = woods,
                    onComplete = { completed = true },
                )

            assertEquals(DueJobResolution.CANCELLED, unlitResolution)
            assertFalse(completed)
            assertNull(service.getJob(pos))

            val restarted = service.startOrKeepJob(pos, ownerId, CampfireKind.NORMAL, fp)
            nowSec = 1_300L
            val breakResolution =
                SmokerBarrelListener.resolveDueJob(
                    service = service,
                    job = restarted.job,
                    actorId = ownerId,
                    campfire = CampfireKind.NORMAL,
                    meatCounts = mapOf(Material.BEEF to 64),
                    woodCounts = woods,
                    allowReset = false,
                    onComplete = { completed = true },
                )

            assertEquals(DueJobResolution.CANCELLED, breakResolution)
            assertFalse(completed)
            assertNull(service.getJob(pos))
        }
    }
}
