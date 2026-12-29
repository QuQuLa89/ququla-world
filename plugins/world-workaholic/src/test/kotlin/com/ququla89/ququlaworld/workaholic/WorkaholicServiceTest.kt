package com.ququla89.ququlaworld.workaholic

import com.ququla89.ququlaworld.workaholic.config.WorkaholicConfig
import com.ququla89.ququlaworld.workaholic.config.WorkaholicTier
import com.ququla89.ququlaworld.workaholic.service.WorldWorkaholicDeliveryObserver
import com.ququla89.ququlaworld.workaholic.service.WorldWorkaholicService
import com.ququla89.ququlaworld.workaholic.storage.WorkaholicDatabase
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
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

class WorkaholicServiceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `recordDelivery awards bonus gold and unlocks milestone achievements`() {
        val playerId = UUID.randomUUID()
        val config = WorkaholicConfig.from(YamlConfiguration())
        val unlocked = linkedSetOf<String>()
        var bonusTotal = 0L
        var completionEvents = 0

        WorkaholicDatabase(tempDir.resolve("ww-svc.db").toFile()).use { db ->
            val service =
                WorldWorkaholicService(
                    database = db,
                    config = config,
                    worldCoreVanillaPrices =
                    mapOf(
                        Material.COBBLESTONE to 1L,
                        Material.WHEAT to 2L,
                        Material.DIAMOND to 50L,
                    ),
                    clock = Clock.fixed(Instant.ofEpochSecond(1_000L), ZoneOffset.UTC),
                    addGold = { _, amount, _ -> bonusTotal += amount },
                    unlockAchievement = { _, id -> unlocked.add(id) },
                    onItemCompleted = { completionEvents++ },
                )

            assertTrue(service.isWorldCoreVanillaMaterial(Material.DIAMOND))
            assertEquals(50L, service.getWorldCoreVanillaUnitGold(Material.DIAMOND))
            assertFalse(service.isWorldCoreVanillaMaterial(Material.WHITE_WOOL))
            assertEquals(null, service.getWorldCoreVanillaUnitGold(Material.WHITE_WOOL))

            // Complete 1 MYTHIC item (target 1, bonus 5000) via observer/recordDelivery
            val observer = WorldWorkaholicDeliveryObserver(service)
            observer.onVanillaDelivered(playerId, Material.NETHER_STAR, 1, 20L)
            assertEquals(5_000L, bonusTotal)
            assertEquals(1, completionEvents)
            assertTrue(WorldWorkaholicService.ACHIEVEMENT_FIRST_COMPLETE in unlocked)
            assertTrue(WorldWorkaholicService.ACHIEVEMENT_RARE_COMPLETE in unlocked)

            // Delivering again does not duplicate bonus
            observer.onVanillaDelivered(playerId, Material.NETHER_STAR, 2, 40L)
            assertEquals(5_000L, bonusTotal)
            assertEquals(1, completionEvents)

            // Reach 10,000 total delivered items
            service.recordDelivery(playerId, Material.COBBLESTONE, 10_000)
            assertTrue(WorldWorkaholicService.ACHIEVEMENT_TOTAL_10000 in unlocked)
            assertEquals(5_500L, bonusTotal)

            // Complete 10 distinct items total
            val uncommonSamples =
                config.sortedCatalog
                    .filter { it.tier == WorkaholicTier.UNCOMMON }
                    .take(8)
            for (entry in uncommonSamples) {
                service.recordDelivery(playerId, entry.material, entry.targetCount.toInt())
            }
            assertTrue(WorldWorkaholicService.ACHIEVEMENT_COMPLETE_10 in unlocked)
            assertEquals(10, service.getPlayerSummary(playerId).completedMaterials)
        }
    }

    @Test
    fun `custom data guard detects every protected item category`() {
        assertFalse(
            WorldWorkaholicService.hasCustomData(
                hasPersistentData = false,
                hasDisplayName = false,
                hasLore = false,
                hasEnchants = false,
                isDamaged = false,
                hasContainerContents = false,
            ),
        )
        assertTrue(
            WorldWorkaholicService.hasCustomData(
                hasPersistentData = true,
                hasDisplayName = false,
                hasLore = false,
                hasEnchants = false,
                isDamaged = false,
                hasContainerContents = false,
            ),
        )
        assertTrue(
            WorldWorkaholicService.ineligibilityReason(
                hasPersistentData = false,
                hasDisplayName = false,
                hasLore = false,
                hasEnchants = true,
                isDamaged = false,
                hasContainerContents = false,
            ).contains("エンチャント"),
        )
        assertTrue(
            WorldWorkaholicService.ineligibilityReason(
                hasPersistentData = false,
                hasDisplayName = false,
                hasLore = false,
                hasEnchants = false,
                isDamaged = false,
                hasContainerContents = true,
            ).contains("コンテナ"),
        )
        assertTrue(
            WorldWorkaholicService.hasCustomData(
                hasPersistentData = false,
                hasDisplayName = false,
                hasLore = false,
                hasEnchants = false,
                isDamaged = false,
                hasContainerContents = false,
                hasItemName = true,
            ),
        )
        assertTrue(
            WorldWorkaholicService.ineligibilityReason(
                hasPersistentData = false,
                hasDisplayName = false,
                hasLore = false,
                hasEnchants = false,
                isDamaged = false,
                hasContainerContents = false,
                hasArmorTrim = true,
            ).contains("トリム"),
        )
        assertTrue(
            WorldWorkaholicService.ineligibilityReason(
                hasPersistentData = false,
                hasDisplayName = false,
                hasLore = false,
                hasEnchants = false,
                isDamaged = false,
                hasContainerContents = false,
                hasStoredEnchants = true,
            ).contains("格納エンチャント"),
        )
    }
}
