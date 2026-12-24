package com.ququla89.ququlaworld.core

import com.ququla89.ququlaworld.core.api.DeliverablesGuiProvider
import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import com.ququla89.ququlaworld.core.api.DeliveryObserver
import com.ququla89.ququlaworld.core.api.ProfileShortcut
import com.ququla89.ququlaworld.core.config.WorldCoreConfig
import com.ququla89.ququlaworld.core.listener.ChatDisplayListener
import com.ququla89.ququlaworld.core.listener.DeliveryChestListener
import com.ququla89.ququlaworld.core.service.PlayerDisplayBadge
import com.ququla89.ququlaworld.core.service.WorldCoreService
import com.ququla89.ququlaworld.core.storage.WorldCoreDatabase
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.block.BlockFace
import org.bukkit.block.data.type.Chest
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.io.TempDir
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.logging.Logger
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldCoreServiceTest {
    @TempDir
    lateinit var tempDir: Path

    private fun testConfig(
        minDelaySeconds: Long = 1_200L,
        maxDelaySeconds: Long = 4_800L,
        reviveFeeRate: Double = 0.10,
    ): WorldCoreConfig = WorldCoreConfig(
        minDelaySeconds = minDelaySeconds,
        maxDelaySeconds = maxDelaySeconds,
        checkIntervalSeconds = 10L,
        reviveFeeRate = reviveFeeRate,
        vanillaItemPoints =
        mapOf(
            Material.COBBLESTONE to 1L,
            Material.WHEAT to 2L,
            Material.DIAMOND to 50L,
        ),
    )

    @Test
    fun `calculateReviveFee rounds down and never goes negative`() {
        assertEquals(0L, WorldCoreService.calculateReviveFee(0L, 0.10))
        assertEquals(0L, WorldCoreService.calculateReviveFee(9L, 0.10))
        assertEquals(1L, WorldCoreService.calculateReviveFee(19L, 0.10))
        assertEquals(10L, WorldCoreService.calculateReviveFee(105L, 0.10))
        assertEquals(0L, WorldCoreService.calculateReviveFee(-50L, 0.10))
    }

    @Test
    fun `applyReviveFee deducts percentage from database balance`() {
        val playerId = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("svc-revive.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig(reviveFeeRate = 0.10))
            service.addPoints(playerId, 105L, "test")

            val result = service.applyReviveFee(playerId)
            assertEquals(10L, result.feeDeducted)
            assertEquals(95L, result.newBalance)
            assertEquals(95L, service.getPoints(playerId))
        }
    }

    @Test
    fun `pickDelaySeconds stays within configured inclusive range`() {
        WorldCoreDatabase(tempDir.resolve("svc-delay.db").toFile()).use { db ->
            val service =
                WorldCoreService(
                    database = db,
                    config = testConfig(minDelaySeconds = 100L, maxDelaySeconds = 200L),
                    random = Random(42),
                )
            repeat(100) {
                val delay = service.pickDelaySeconds()
                assertTrue(delay in 100L..200L, "delay $delay out of range")
            }
        }
    }

    @Test
    fun `planCompassConsumption splits across slots and handles edge cases`() {
        // Fewer chests than compasses
        val plan1 = WorldCoreService.planCompassConsumption(5, listOf(2, 10, 3))
        assertEquals(5, plan1.convertCount)
        assertEquals(mapOf(0 to 2, 1 to 3), plan1.deductionsBySlot)

        // More chests than compasses
        val plan2 = WorldCoreService.planCompassConsumption(64, listOf(0, 3, 2))
        assertEquals(5, plan2.convertCount)
        assertEquals(mapOf(1 to 3, 2 to 2), plan2.deductionsBySlot)

        // Zero compasses
        val plan3 = WorldCoreService.planCompassConsumption(10, listOf(0, 0))
        assertEquals(0, plan3.convertCount)
        assertTrue(plan3.deductionsBySlot.isEmpty())
    }

    @Test
    fun `custom appraiser takes priority and non-positive result blocks vanilla fallback`() {
        WorldCoreDatabase(tempDir.resolve("svc-appraise.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())

            // Vanilla fallback works by default
            val vanilla = service.appraiseWith(Material.COBBLESTONE, 10) { null }
            assertNotNull(vanilla)
            assertEquals(10L, vanilla.points)

            // Custom appraiser returning positive overrides vanilla
            val overrideAppraiser =
                object : DeliveryAppraiser {
                    override val id: String = "override"

                    override fun appraise(playerId: UUID, item: ItemStack): DeliveryAppraisal? = null
                }
            service.registerAppraiser(overrideAppraiser)
            val custom =
                service.appraiseWith(Material.COBBLESTONE, 10) { appraiser ->
                    if (appraiser.id == "override") {
                        DeliveryAppraisal(points = 99L, itemCount = 10, categoryKey = "CUSTOM")
                    } else {
                        null
                    }
                }
            assertNotNull(custom)
            assertEquals(99L, custom.points)
            assertEquals("CUSTOM", custom.categoryKey)

            // Custom appraiser returning 0 points suppresses vanilla fallback
            val blocked =
                service.appraiseWith(Material.COBBLESTONE, 10) { appraiser ->
                    if (appraiser.id == "override") {
                        DeliveryAppraisal(points = 0L, itemCount = 0, categoryKey = "BLOCKED")
                    } else {
                        null
                    }
                }
            assertNull(blocked)

            // Unregister restores vanilla fallback
            service.unregisterAppraiser("override")
            val restored =
                service.appraiseWith(Material.COBBLESTONE, 10) {
                    DeliveryAppraisal(points = 99L, itemCount = 10, categoryKey = "CUSTOM")
                }
            assertNotNull(restored)
            assertEquals(10L, restored.points)
            assertEquals("COBBLESTONE", restored.categoryKey)
        }
    }

    @Test
    fun `appraiseWithSource returns matched appraiser for custom items and null for vanilla or blocked`() {
        WorldCoreDatabase(tempDir.resolve("svc-appraise-src.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())

            val vanilla = service.appraiseWithSource(Material.COBBLESTONE, 4) { null }
            assertNotNull(vanilla)
            assertEquals(4L, vanilla.appraisal.points)
            assertNull(vanilla.appraiser)

            val customAppraiser =
                object : DeliveryAppraiser {
                    override val id: String = "custom:source"

                    override fun appraise(playerId: UUID, item: ItemStack): DeliveryAppraisal? = null
                }
            service.registerAppraiser(customAppraiser)

            val matched =
                service.appraiseWithSource(Material.COBBLESTONE, 1) { appraiser ->
                    if (appraiser === customAppraiser) {
                        DeliveryAppraisal(points = 150L, itemCount = 1, categoryKey = "CUSTOM_MOB")
                    } else {
                        null
                    }
                }
            assertNotNull(matched)
            assertTrue(matched.appraiser === customAppraiser)
            assertEquals(150L, matched.appraisal.points)

            val blocked =
                service.appraiseWithSource(Material.COBBLESTONE, 1) { appraiser ->
                    if (appraiser === customAppraiser) {
                        DeliveryAppraisal(points = 0L, itemCount = 0, categoryKey = "INVALID")
                    } else {
                        null
                    }
                }
            assertNull(blocked)
        }
    }

    @Test
    fun `collectDeliveryBatch deduplicates matching keys and skips duplicate slots`() {
        val appraiser =
            object : DeliveryAppraiser {
                override val id: String = "worldcarrier:mobs"

                override fun appraise(playerId: UUID, item: ItemStack): DeliveryAppraisal? = null
            }

        val items =
            linkedMapOf(
                0 to "uid-1",
                1 to "uid-1",
                2 to "uid-2",
                3 to "vanilla",
            )
        val batch =
            DeliveryChestListener.collectDeliveryBatch(
                itemsBySlot = items,
                appraise = { value ->
                    when (value) {
                        "vanilla" ->
                            com.ququla89.ququlaworld.core.service.MatchedAppraisal(
                                DeliveryAppraisal(2L, 1, "WHEAT"),
                                null,
                            )

                        else ->
                            com.ququla89.ququlaworld.core.service.MatchedAppraisal(
                                DeliveryAppraisal(150L, 1, "VILLAGER"),
                                appraiser,
                            )
                    }
                },
                dedupeKeyOf = { _, value -> if (value == "vanilla") null else value },
                snapshotOf = { it },
            )

        assertEquals(listOf(0, 2, 3), batch.slotsToClear)
        assertEquals(302L, batch.appraisals.sumOf { it.points })
        assertEquals(listOf("uid-1", "uid-2"), batch.callbacks.map { it.itemSnapshot })
        assertEquals(listOf("vanilla"), batch.vanillaDeliveries.map { it.itemSnapshot })
    }

    @Test
    fun `submitDelivery unlocks default achievements and triggers callback`() {
        val playerId = UUID.randomUUID()
        val fixedClock = Clock.fixed(Instant.ofEpochSecond(1_000_000L), ZoneOffset.UTC)
        val unlockedLog = mutableListOf<String>()

        WorldCoreDatabase(tempDir.resolve("svc-ach.db").toFile()).use { db ->
            val service =
                WorldCoreService(
                    database = db,
                    config = testConfig(minDelaySeconds = 60L, maxDelaySeconds = 60L),
                    clock = fixedClock,
                    onAchievementUnlocked = { _, def -> unlockedLog.add(def.id) },
                )

            // First batch: 64 cobblestone -> unlocks first_delivery and cobblestone_64
            val first =
                service.submitDelivery(
                    playerId,
                    listOfNotNull(service.appraiseVanilla(Material.COBBLESTONE, 64)),
                )
            assertNotNull(first)
            assertEquals(1_000_060L, first.deliverAtEpochSec)
            assertEquals(
                listOf(
                    WorldCoreService.ACHIEVEMENT_FIRST_DELIVERY,
                    WorldCoreService.ACHIEVEMENT_COBBLESTONE_64,
                ),
                unlockedLog,
            )

            // Second batch: 36 wheat -> total becomes 100 -> unlocks delivery_100
            val second =
                service.submitDelivery(
                    playerId,
                    listOfNotNull(service.appraiseVanilla(Material.WHEAT, 36)),
                )
            assertNotNull(second)
            assertEquals(
                listOf(
                    WorldCoreService.ACHIEVEMENT_FIRST_DELIVERY,
                    WorldCoreService.ACHIEVEMENT_COBBLESTONE_64,
                    WorldCoreService.ACHIEVEMENT_DELIVERY_100,
                ),
                unlockedLog,
            )

            val profile = service.getProfile(playerId)
            assertEquals(100L, profile.totalDeliveredItems)
            assertEquals(2, profile.pendingDeliveriesCount)
            assertEquals(136L, profile.pendingPointsTotal)
            assertEquals(0L, profile.points)
        }
    }

    @Test
    fun `formatRemainingDuration formats days hours minutes seconds`() {
        assertEquals("まもなく", WorldCoreService.formatRemainingDuration(0L))
        assertEquals("45秒", WorldCoreService.formatRemainingDuration(45L))
        assertEquals("2分5秒", WorldCoreService.formatRemainingDuration(125L))
        assertEquals("3時間4分", WorldCoreService.formatRemainingDuration(3L * 3_600L + 4L * 60L + 9L))
        assertEquals("2日1時間30分", WorldCoreService.formatRemainingDuration(2L * 86_400L + 3_600L + 1_800L))
    }

    @Test
    fun `connectedPartnerFace computes unique partner direction for double chests`() {
        assertNull(DeliveryChestListener.connectedPartnerFace(BlockFace.NORTH, Chest.Type.SINGLE))

        assertEquals(BlockFace.EAST, DeliveryChestListener.connectedPartnerFace(BlockFace.NORTH, Chest.Type.LEFT))
        assertEquals(BlockFace.WEST, DeliveryChestListener.connectedPartnerFace(BlockFace.NORTH, Chest.Type.RIGHT))

        assertEquals(BlockFace.SOUTH, DeliveryChestListener.connectedPartnerFace(BlockFace.EAST, Chest.Type.LEFT))
        assertEquals(BlockFace.NORTH, DeliveryChestListener.connectedPartnerFace(BlockFace.EAST, Chest.Type.RIGHT))

        assertEquals(BlockFace.WEST, DeliveryChestListener.connectedPartnerFace(BlockFace.SOUTH, Chest.Type.LEFT))
        assertEquals(BlockFace.EAST, DeliveryChestListener.connectedPartnerFace(BlockFace.SOUTH, Chest.Type.RIGHT))

        assertEquals(BlockFace.NORTH, DeliveryChestListener.connectedPartnerFace(BlockFace.WEST, Chest.Type.LEFT))
        assertEquals(BlockFace.SOUTH, DeliveryChestListener.connectedPartnerFace(BlockFace.WEST, Chest.Type.RIGHT))
    }

    @Test
    fun `config parser swaps inverted delays clamps fee rate and skips invalid items`() {
        val yaml = YamlConfiguration()
        yaml.set("delivery.min-delay-seconds", 300L)
        yaml.set("delivery.max-delay-seconds", 60L)
        yaml.set("delivery.check-interval-seconds", 0L)
        yaml.set("revive.fee-rate", 1.5)
        yaml.set("delivery.items.COBBLESTONE", 2L)
        yaml.set("delivery.items.INVALID_ITEM_NAME", 10L)
        yaml.set("delivery.items.DIAMOND", -5L)

        val parsed =
            WorldCoreConfig.from(yaml, Logger.getLogger("WorldCoreTest")) { material ->
                !WorldCoreService.isAirMaterial(material)
            }
        assertEquals(60L, parsed.minDelaySeconds)
        assertEquals(300L, parsed.maxDelaySeconds)
        assertEquals(1L, parsed.checkIntervalSeconds)
        assertEquals(1.0, parsed.reviveFeeRate)
        assertEquals(mapOf(Material.COBBLESTONE to 2L), parsed.vanillaItemPoints)
    }

    @Test
    fun `getAchievementDefinitions preserves registration order`() {
        WorldCoreDatabase(tempDir.resolve("svc-ach-order.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())
            assertEquals(
                listOf(
                    WorldCoreService.ACHIEVEMENT_FIRST_DELIVERY,
                    WorldCoreService.ACHIEVEMENT_COBBLESTONE_64,
                    WorldCoreService.ACHIEVEMENT_DELIVERY_100,
                ),
                service.getAchievementDefinitions().keys.toList(),
            )
        }
    }

    @Test
    fun `config parser uses in-game 1 to 4 days equivalent as default delays`() {
        val parsed = WorldCoreConfig.from(YamlConfiguration(), Logger.getLogger("WorldCoreTest"))
        assertEquals(1_200L, parsed.minDelaySeconds)
        assertEquals(4_800L, parsed.maxDelaySeconds)
    }

    @Test
    fun `profile shortcuts preserve order support unregister and delegate openProfileGui`() {
        WorldCoreDatabase(tempDir.resolve("svc-shortcut.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())

            val s1 = ProfileShortcut("p:first", Material.FISHING_ROD, Component.text("First"), { emptyList() }, {})
            val s2 = ProfileShortcut("p:second", Material.BOOK, Component.text("Second"), { emptyList() }, {})
            val s1Updated =
                ProfileShortcut("p:first", Material.COD, Component.text("First Updated"), { emptyList() }, {})

            service.registerProfileShortcut(s1)
            service.registerProfileShortcut(s2)
            assertEquals(listOf("p:first", "p:second"), service.getProfileShortcuts().map { it.id })

            service.registerProfileShortcut(s1Updated)
            assertEquals(listOf("p:first", "p:second"), service.getProfileShortcuts().map { it.id })
            assertEquals(Material.COD, service.getProfileShortcuts().first().icon)

            service.unregisterProfileShortcut("p:first")
            assertEquals(listOf("p:second"), service.getProfileShortcuts().map { it.id })

            var openedPlayer: Player? = null
            service.setProfileGuiOpener { openedPlayer = it }
            val dummyPlayer =
                Proxy.newProxyInstance(
                    Player::class.java.classLoader,
                    arrayOf(Player::class.java),
                ) { _, _, _ -> null } as Player
            service.openProfileGui(dummyPlayer)
            assertTrue(openedPlayer === dummyPlayer)
        }
    }

    @Test
    fun `delivery observer receives vanilla deliveries isolates failures and supports unregister`() {
        val playerId = UUID.randomUUID()
        val observed = mutableListOf<String>()

        WorldCoreDatabase(tempDir.resolve("svc-observer.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())
            assertEquals(
                setOf(Material.COBBLESTONE, Material.WHEAT, Material.DIAMOND),
                service.getVanillaDeliveryMaterials(),
            )

            val failing =
                object : DeliveryObserver {
                    override val id: String = "test:failing"

                    override fun onVanillaDelivered(playerId: UUID, material: Material, itemCount: Int, points: Long) {
                        error("boom")
                    }
                }
            val recording =
                object : DeliveryObserver {
                    override val id: String = "test:recording"

                    override fun onVanillaDelivered(playerId: UUID, material: Material, itemCount: Int, points: Long) {
                        observed.add("${material.name}:$itemCount:$points")
                    }
                }

            service.registerDeliveryObserver(failing)
            service.registerDeliveryObserver(recording)
            service.notifyVanillaDelivered(playerId, Material.WHEAT, 12, 24L, Logger.getAnonymousLogger())
            assertEquals(listOf("WHEAT:12:24"), observed)

            service.unregisterDeliveryObserver("test:recording")
            service.notifyVanillaDelivered(playerId, Material.DIAMOND, 1, 50L, Logger.getAnonymousLogger())
            assertEquals(listOf("WHEAT:12:24"), observed)
        }
    }

    @Test
    fun `deliverables gui provider prices and rules expose values and guard unregister by id`() {
        WorldCoreDatabase(tempDir.resolve("svc-deliverables-provider.db").toFile()).use { db ->
            val service =
                WorldCoreService(
                    db,
                    testConfig(minDelaySeconds = 1_200L, maxDelaySeconds = 4_800L, reviveFeeRate = 0.15),
                )

            assertEquals(
                mapOf(Material.COBBLESTONE to 1L, Material.WHEAT to 2L, Material.DIAMOND to 50L),
                service.getVanillaDeliveryPrices(),
            )
            val rules = service.getDeliveryRuleSummary()
            assertEquals(1_200L, rules.minDelaySeconds)
            assertEquals(4_800L, rules.maxDelaySeconds)
            assertEquals(0.15, rules.reviveFeeRate)
            assertNull(service.getDeliverablesGuiProvider())

            val provider =
                DeliverablesGuiProvider(
                    id = "workaholic:deliverables",
                    buttonTitleProvider = { Component.text("王国納品図鑑") },
                    buttonLoreProvider = { emptyList() },
                    onOpen = {},
                )
            service.registerDeliverablesGuiProvider(provider)
            assertEquals("workaholic:deliverables", service.getDeliverablesGuiProvider()?.id)

            // Unregistering a different id must not clear the active provider
            service.unregisterDeliverablesGuiProvider("other:provider")
            assertEquals("workaholic:deliverables", service.getDeliverablesGuiProvider()?.id)

            // Unregistering the matching id clears it
            service.unregisterDeliverablesGuiProvider("workaholic:deliverables")
            assertNull(service.getDeliverablesGuiProvider())
        }
    }

    @Test
    fun `nobility rank discount lowers revive fee and active event boosts delivery points by 10 percent`() {
        val playerId = UUID.randomUUID()
        val fixedClock = Clock.fixed(Instant.ofEpochSecond(50_000L), ZoneOffset.UTC)
        WorldCoreDatabase(tempDir.resolve("svc-nobility-event.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig(reviveFeeRate = 0.10), clock = fixedClock)
            service.addPoints(playerId, 100_000L, "seed")

            // 平民(0) -> 郷士(1) -> 騎士(2) 割引 -0.5% => 9.5%
            assertTrue(
                service.upgradeNobilityRank(
                    playerId,
                    "QuQuLa89",
                ) is com.ququla89.ququlaworld.core.service.RankUpgradeResult.Success,
            )
            assertTrue(
                service.upgradeNobilityRank(
                    playerId,
                    "QuQuLa89",
                ) is com.ququla89.ququlaworld.core.service.RankUpgradeResult.Success,
            )
            val beforeBalance = service.getPoints(playerId)
            val feeRes = service.applyReviveFee(playerId)
            assertEquals(0.005, feeRes.discountRate)
            assertEquals("騎士", feeRes.rankName)
            assertEquals(kotlin.math.floor(beforeBalance * 0.095).toLong(), feeRes.feeDeducted)

            // 寄付目標 50,000 G 達成でイベント発動 -> 納品報酬 +10%
            val donateRes = service.donateToKingdom(playerId, "QuQuLa89", 50_000L)
            assertTrue(donateRes is com.ququla89.ququlaworld.core.service.DonationResult.Success)
            assertTrue(service.getKingdomFundStatus().isEventActive)

            val submission =
                service.submitDelivery(
                    playerId,
                    listOfNotNull(service.appraiseVanilla(Material.DIAMOND, 2)), // 100 G base
                )
            assertNotNull(submission)
            assertEquals(10L, submission.bonusPoints)
            assertEquals(110L, submission.totalPoints)
        }
    }

    @Test
    fun `formatPlayerDisplayName formats commoner rank and medal combinations cleanly`() {
        val plain = PlainTextComponentSerializer.plainText()
        val ranks = WorldCoreConfig.defaultNobilityRanks()
        val medals = WorldCoreConfig.defaultMedals()

        assertEquals(
            "QuQuLa89",
            plain.serialize(
                ChatDisplayListener.formatPlayerDisplayName("QuQuLa89", PlayerDisplayBadge(ranks[0], null)),
            ),
        )
        assertEquals(
            "[伯爵] QuQuLa89",
            plain.serialize(
                ChatDisplayListener.formatPlayerDisplayName("QuQuLa89", PlayerDisplayBadge(ranks[5], null)),
            ),
        )
        assertEquals(
            "★ QuQuLa89",
            plain.serialize(
                ChatDisplayListener.formatPlayerDisplayName("QuQuLa89", PlayerDisplayBadge(ranks[0], medals[2])),
            ),
        )
        assertEquals(
            "[伯爵] ★ QuQuLa89",
            plain.serialize(
                ChatDisplayListener.formatPlayerDisplayName("QuQuLa89", PlayerDisplayBadge(ranks[5], medals[2])),
            ),
        )
    }
}
