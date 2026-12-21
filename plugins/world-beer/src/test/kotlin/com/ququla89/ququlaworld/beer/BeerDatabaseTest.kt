package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.service.BeerRank
import com.ququla89.ququlaworld.beer.storage.BeerDatabase
import com.ququla89.ququlaworld.beer.storage.StillBatch
import com.ququla89.ququlaworld.beer.storage.StillBatchStatus
import com.ququla89.ququlaworld.beer.storage.StillPos
import org.bukkit.Material
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BeerDatabaseTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `still persistence round-trips ingredients and status cleanly`() {
        val pos = StillPos("world", 10, 64, -20)
        val owner = UUID.randomUUID()
        val ingredients = linkedMapOf(Material.WHEAT to 5, Material.OAK_LEAVES to 3)
        val batch =
            StillBatch(
                pos = pos,
                ownerId = owner,
                status = StillBatchStatus.BREWING,
                bottleCount = 4,
                ingredients = ingredients,
                startedAtEpochSec = 100L,
                readyAtEpochSec = 220L,
            )

        BeerDatabase(tempDir.resolve("beer-stills.db").toFile()).use { db ->
            db.upsertStill(batch)
            val loaded = db.loadAllStills()[pos]
            assertNotNull(loaded)
            assertEquals(batch, loaded)

            db.deleteStill(pos)
            assertTrue(db.loadAllStills().isEmpty())
        }
    }

    @Test
    fun `player records track brewed delivered counts and best rank score`() {
        val playerId = UUID.randomUUID()
        BeerDatabase(tempDir.resolve("beer-records.db").toFile()).use { db ->
            db.recordBrewed(playerId, "dry_lager", 2, BeerRank.FINE, 60.0)
            db.recordBrewed(playerId, "dry_lager", 3, BeerRank.EXQUISITE, 95.0)
            db.recordBrewed(playerId, "dry_lager", 1, BeerRank.COMMON, 30.0)
            db.recordDelivered(playerId, "dry_lager", 4)

            val record = assertNotNull(db.getPlayerRecords(playerId)["dry_lager"])
            assertEquals(6L, record.brewedCount)
            assertEquals(4L, record.deliveredCount)
            assertEquals(BeerRank.EXQUISITE, record.bestRank)
            assertEquals(95.0, record.bestScore)

            val summary = db.getPlayerSummary(playerId)
            assertEquals(1, summary.discoveredRecipes)
            assertEquals(6L, summary.totalBrewed)
            assertEquals(4L, summary.totalDelivered)
        }
    }
}
