package com.ququla89.ququlaworld.meat

import com.ququla89.ququlaworld.meat.service.CampfireKind
import com.ququla89.ququlaworld.meat.service.SmokeRank
import com.ququla89.ququlaworld.meat.service.SmokingOutcome
import com.ququla89.ququlaworld.meat.storage.BarrelPos
import com.ququla89.ququlaworld.meat.storage.MeatDatabase
import com.ququla89.ququlaworld.meat.storage.SmokingJob
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeatDatabaseTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `active smoking jobs persist load update and delete`() {
        val ownerId = UUID.randomUUID()
        val pos = BarrelPos("world", 10, 64, -20)
        MeatDatabase(tempDir.resolve("meat-jobs.db").toFile()).use { db ->
            val job = SmokingJob(pos, ownerId, CampfireKind.SOUL, "SOUL|M:BEEF=2|W:OAK_LOG=5", 100L, 220L)
            db.upsertJob(job)

            val loaded = db.loadAllJobs()
            assertEquals(1, loaded.size)
            assertEquals(job, loaded[pos])

            val updated = job.copy(readyAtEpochSec = 300L, fingerprint = "SOUL|M:BEEF=3|W:OAK_LOG=5")
            db.upsertJob(updated)
            assertEquals(updated, db.loadAllJobs()[pos])

            assertTrue(db.deleteJob(pos))
            assertFalse(db.deleteJob(pos))
            assertTrue(db.loadAllJobs().isEmpty())
        }
    }

    @Test
    fun `recordDelivered before smoking keeps smokedCount zero and best stats null`() {
        val playerId = UUID.randomUUID()
        MeatDatabase(tempDir.resolve("meat-records.db").toFile()).use { db ->
            db.recordDelivered(playerId, "beef", 3)
            val afterDeliver = assertNotNull(db.getPlayerRecords(playerId)["beef"])
            assertEquals(0L, afterDeliver.smokedCount)
            assertEquals(3L, afterDeliver.deliveredCount)
            assertNull(afterDeliver.bestRank)
            assertNull(afterDeliver.bestAroma)
            assertNull(afterDeliver.bestUmami)

            val fine = SmokingOutcome(60.0, 64.0, 62.0, SmokeRank.FINE, CampfireKind.NORMAL, false, "オーク")
            db.recordSmoked(playerId, "beef", 2, fine)
            val afterSmoke = assertNotNull(db.getPlayerRecords(playerId)["beef"])
            assertEquals(2L, afterSmoke.smokedCount)
            assertEquals(3L, afterSmoke.deliveredCount)
            assertEquals(SmokeRank.FINE, afterSmoke.bestRank)
            assertEquals(60.0, afterSmoke.bestAroma)
            assertEquals(64.0, afterSmoke.bestUmami)

            val exquisite =
                SmokingOutcome(90.0, 92.0, 91.0, SmokeRank.EXQUISITE, CampfireKind.SOUL, false, "サクラ・真紅の幹・歪んだ幹")
            db.recordSmoked(playerId, "beef", 1, exquisite)
            val afterBest = assertNotNull(db.getPlayerRecords(playerId)["beef"])
            assertEquals(3L, afterBest.smokedCount)
            assertEquals(SmokeRank.EXQUISITE, afterBest.bestRank)
            assertEquals(90.0, afterBest.bestAroma)
            assertEquals(92.0, afterBest.bestUmami)
        }
    }
}
