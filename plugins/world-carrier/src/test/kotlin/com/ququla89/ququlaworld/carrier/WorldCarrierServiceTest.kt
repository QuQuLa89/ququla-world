package com.ququla89.ququlaworld.carrier

import com.ququla89.ququlaworld.carrier.config.MobCatalogEntry
import com.ququla89.ququlaworld.carrier.config.WorldCarrierConfig
import com.ququla89.ququlaworld.carrier.service.WorldCarrierService
import com.ququla89.ququlaworld.carrier.storage.CarrierDatabase
import org.bukkit.Material
import org.bukkit.entity.EntityType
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

class WorldCarrierServiceTest {
    @TempDir
    lateinit var tempDir: Path

    private fun testConfig(): WorldCarrierConfig =
        WorldCarrierConfig(
            allowTypes = emptySet(),
            denyTypes = WorldCarrierConfig.DEFAULT_DENY_TYPES,
            defaultPoints = 15L,
            mobCatalog =
                linkedMapOf(
                    EntityType.VILLAGER to MobCatalogEntry(EntityType.VILLAGER, "村人", 150L, Material.EMERALD),
                    EntityType.COW to MobCatalogEntry(EntityType.COW, "ウシ", 20L, Material.BEEF),
                ),
        )

    @Test
    fun `appraiseCarriedMob awards authoritative type points and blocks invalid or stacked heads`() {
        val playerId = UUID.randomUUID()
        val fixedClock = Clock.fixed(Instant.ofEpochSecond(500L), ZoneOffset.UTC)
        CarrierDatabase(tempDir.resolve("svc-appraise.db").toFile()).use { db ->
            val service = WorldCarrierService(db, testConfig(), fixedClock)
            val villager = service.registerCapturedMob(playerId, EntityType.VILLAGER, "{id:\"minecraft:villager\"}")

            // Spoofed item entity type must still be appraised by DB's authoritative type
            val valid = service.appraiseCarriedMob(villager.carrierUid, EntityType.COW, itemAmount = 1)
            assertEquals(150L, valid.points)
            assertEquals(1, valid.itemCount)
            assertEquals("worldcarrier:villager", valid.categoryKey)
            assertEquals(
                setOf(
                    WorldCarrierService.ACHIEVEMENT_FIRST_MOB_DELIVERY,
                    WorldCarrierService.ACHIEVEMENT_VILLAGER_DELIVERY,
                ),
                valid.achievementsToUnlock,
            )

            val stacked = service.appraiseCarriedMob(villager.carrierUid, EntityType.VILLAGER, itemAmount = 2)
            assertEquals(0L, stacked.points)
            assertEquals(0, stacked.itemCount)

            val unknown = service.appraiseCarriedMob("missing-uid", EntityType.VILLAGER, itemAmount = 1)
            assertEquals(0L, unknown.points)
            assertEquals(0, unknown.itemCount)

            assertTrue(service.claimForRelease(villager.carrierUid) != null)
            val alreadyReleased = service.appraiseCarriedMob(villager.carrierUid, EntityType.VILLAGER, itemAmount = 1)
            assertEquals(0L, alreadyReleased.points)
            assertEquals(0, alreadyReleased.itemCount)
        }
    }

    @Test
    fun `recordDeliveryCompleted unlocks collector achievements and includes non-catalog mobs in collection`() {
        val playerId = UUID.randomUUID()
        val unlocked = mutableListOf<String>()
        CarrierDatabase(tempDir.resolve("svc-collect.db").toFile()).use { db ->
            val service =
                WorldCarrierService(
                    database = db,
                    config = testConfig(),
                    unlockAchievement = { _, id ->
                        unlocked.add(id)
                    },
                )

            val types =
                listOf(
                    EntityType.VILLAGER,
                    EntityType.COW,
                    EntityType.PIG,
                    EntityType.SHEEP,
                    EntityType.CHICKEN,
                    EntityType.HORSE,
                    EntityType.WOLF,
                    EntityType.CAT,
                    EntityType.FOX,
                    EntityType.BEE,
                )

            for ((index, entityType) in types.withIndex()) {
                val rec = service.registerCapturedMob(playerId, entityType, "{id:\"test\"}")
                assertTrue(service.recordDeliveryCompleted(playerId, rec.carrierUid, 15L))
                if (index == 0) {
                    assertFalse(service.recordDeliveryCompleted(playerId, rec.carrierUid, 15L))
                }
            }

            assertTrue(WorldCarrierService.ACHIEVEMENT_COLLECTOR_5 in unlocked)
            assertTrue(WorldCarrierService.ACHIEVEMENT_COLLECTOR_10 in unlocked)

            val entries = service.getCollectionEntries(playerId)
            assertEquals(10, entries.size)
            assertEquals(2, entries.count { it.isCatalogMob })
            assertEquals(8, entries.count { !it.isCatalogMob })
            assertEquals(10L, service.getPlayerSummary(playerId).totalDeliveredMobs)
        }
    }
}
