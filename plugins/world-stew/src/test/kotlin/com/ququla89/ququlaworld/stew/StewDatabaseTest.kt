package com.ququla89.ququlaworld.stew

import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.service.StewRank
import com.ququla89.ququlaworld.stew.storage.CauldronBatch
import com.ququla89.ququlaworld.stew.storage.CauldronBatchStatus
import com.ququla89.ququlaworld.stew.storage.CauldronPos
import com.ququla89.ququlaworld.stew.storage.StewDatabase
import org.bukkit.Material
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StewDatabaseTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `cauldron CRUD and ingredient serialization roundtrip cleanly`() {
        val ownerId = UUID.randomUUID()
        val pos = CauldronPos("world", 10, 64, -20)
        val ingredients = mapOf(Material.RABBIT to 2, Material.CARROT to 3)

        val serialized = StewDatabase.serializeIngredients(ingredients)
        assertEquals(ingredients, StewDatabase.deserializeIngredients(serialized))

        StewDatabase(tempDir.resolve("stew-crud.db").toFile()).use { db ->
            val batch =
                CauldronBatch(
                    pos = pos,
                    ownerId = ownerId,
                    status = CauldronBatchStatus.PREPARING,
                    bowlCount = 4,
                    hasWaterBucket = true,
                    fireType = StewFireType.SOUL_CAMPFIRE,
                    ingredients = ingredients,
                    startedAtEpochSec = null,
                    readyAtEpochSec = null,
                )
            db.saveCauldron(batch)
            val loaded = db.getCauldron(pos)
            assertNotNull(loaded)
            assertEquals(4, loaded.bowlCount)
            assertTrue(loaded.hasWaterBucket)
            assertEquals(StewFireType.SOUL_CAMPFIRE, loaded.fireType)
            assertEquals(ingredients, loaded.ingredients)

            assertTrue(db.deleteCauldron(pos))
            assertNull(db.getCauldron(pos))
        }
    }

    @Test
    fun `player stew records accumulate counts and keep highest rank`() {
        val playerId = UUID.randomUUID()
        StewDatabase(tempDir.resolve("stew-records.db").toFile()).use { db ->
            db.recordCooked(playerId, "royal_bouillabaisse", 2, StewRank.FINE, 100L)
            db.recordCooked(playerId, "royal_bouillabaisse", 1, StewRank.EXQUISITE, 200L)
            db.recordDelivered(playerId, "royal_bouillabaisse", 3, StewRank.COMMON, 300L)
            db.recordCooked(playerId, "mystery_pot", 1, StewRank.COMMON, 400L)

            val rec = db.getPlayerRecord(playerId, "royal_bouillabaisse")
            assertNotNull(rec)
            assertEquals(3, rec.cookedCount)
            assertEquals(3, rec.deliveredCount)
            assertEquals(StewRank.EXQUISITE, rec.highestRank)

            val summary = db.getPlayerSummary(playerId, "mystery_pot")
            assertEquals(2, summary.discoveredRecipes)
            assertEquals(1, summary.discoveredSpecialtyRecipes)
            assertEquals(4, summary.totalCooked)
            assertEquals(3, summary.totalDelivered)
            assertTrue(summary.hasExquisiteCook)
        }
    }

    @Test
    fun `recordDelivered does not overwrite highest rank`() {
        val playerId = UUID.randomUUID()
        StewDatabase(tempDir.resolve("stew-deliver-rank.db").toFile()).use { db ->
            db.recordCooked(playerId, "forest_mushroom_potage", 1, StewRank.FINE, 100L)
            db.recordDelivered(playerId, "forest_mushroom_potage", 2, StewRank.EXQUISITE, 200L)

            val rec = db.getPlayerRecord(playerId, "forest_mushroom_potage")
            assertNotNull(rec)
            assertEquals(1, rec.cookedCount)
            assertEquals(2, rec.deliveredCount)
            assertEquals(StewRank.FINE, rec.highestRank)
        }
    }
}
