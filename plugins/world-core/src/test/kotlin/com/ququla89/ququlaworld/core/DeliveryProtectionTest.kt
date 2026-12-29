package com.ququla89.ququlaworld.core

import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import com.ququla89.ququlaworld.core.chest.DeliveryChestItem
import com.ququla89.ququlaworld.core.config.WorldCoreConfig
import com.ququla89.ququlaworld.core.listener.DeliveryChestListener
import com.ququla89.ququlaworld.core.service.WorldCoreService
import com.ququla89.ququlaworld.core.storage.ChestPos
import com.ququla89.ququlaworld.core.storage.WorldCoreDatabase
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.BlockState
import org.bukkit.block.BrushableBlock
import org.bukkit.block.Chest
import org.bukkit.block.DoubleChest
import org.bukkit.block.EntityBlockStorage
import org.bukkit.block.data.BlockData
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.event.EventPriority
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.InventoryView
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ArmorMeta
import org.bukkit.inventory.meta.BlockStateMeta
import org.bukkit.inventory.meta.BundleMeta
import org.bukkit.inventory.meta.Damageable
import org.bukkit.inventory.meta.EnchantmentStorageMeta
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.persistence.PersistentDataContainer
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.io.TempDir
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.bukkit.block.data.type.Chest as ChestBlockData

class DeliveryProtectionTest {
    @TempDir
    lateinit var tempDir: Path

    private fun testConfig(): WorldCoreConfig = WorldCoreConfig(
        minDelaySeconds = 60L,
        maxDelaySeconds = 60L,
        checkIntervalSeconds = 10L,
        reviveFeeRate = 0.10,
        vanillaItemPoints =
        mapOf(
            Material.COBBLESTONE to 1L,
            Material.WHEAT to 2L,
            Material.DIAMOND to 50L,
            Material.SHULKER_BOX to 10L,
            Material.BUNDLE to 10L,
        ),
    )

    @Test
    fun `appraiseItemWithSource rejects non-vanilla metadata on vanilla fallback and accepts plain vanilla items`() {
        val playerId = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("core-vanilla-meta.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())

            // Pure vanilla without ItemMeta
            val plainNoMeta = FakeItemStack(Material.DIAMOND, 2, meta = null)
            val plainResult = service.appraiseItemWithSource(playerId, plainNoMeta)
            assertNotNull(plainResult)
            assertNull(plainResult.appraiser)
            assertEquals(100L, plainResult.appraisal.points)

            // Pure vanilla with clean ItemMeta
            val cleanMeta = fakeItemMeta()
            val plainWithCleanMeta = FakeItemStack(Material.WHEAT, 5, meta = cleanMeta)
            val cleanResult = service.appraiseItemWithSource(playerId, plainWithCleanMeta)
            assertNotNull(cleanResult)
            assertEquals(10L, cleanResult.appraisal.points)

            // Renamed item -> rejected
            val renamed = FakeItemStack(Material.DIAMOND, 1, meta = fakeItemMeta(hasDisplayName = true))
            assertNull(service.appraiseItemWithSource(playerId, renamed))

            // Lore item -> rejected
            val withLore = FakeItemStack(Material.DIAMOND, 1, meta = fakeItemMeta(hasLore = true))
            assertNull(service.appraiseItemWithSource(playerId, withLore))

            // Enchanted item -> rejected
            val enchanted = FakeItemStack(Material.DIAMOND, 1, meta = fakeItemMeta(hasEnchants = true))
            assertNull(service.appraiseItemWithSource(playerId, enchanted))

            // PDC item -> rejected
            val withPdc = FakeItemStack(Material.DIAMOND, 1, meta = fakeItemMeta(pdcEmpty = false))
            assertNull(service.appraiseItemWithSource(playerId, withPdc))

            // Damaged item -> rejected
            val damaged = FakeItemStack(Material.DIAMOND, 1, meta = fakeDamageableMeta(hasDamage = true))
            assertNull(service.appraiseItemWithSource(playerId, damaged))

            // Undamaged Damageable -> accepted
            val undamaged = FakeItemStack(Material.DIAMOND, 1, meta = fakeDamageableMeta(hasDamage = false))
            assertNotNull(service.appraiseItemWithSource(playerId, undamaged))

            // Non-empty container BlockStateMeta -> rejected
            val filledShulker =
                FakeItemStack(
                    Material.SHULKER_BOX,
                    1,
                    meta = fakeBlockStateMeta(contents = arrayOf(FakeItemStack(Material.COBBLESTONE, 1))),
                )
            assertNull(service.appraiseItemWithSource(playerId, filledShulker))

            // Empty container BlockStateMeta -> accepted
            val emptyShulker =
                FakeItemStack(
                    Material.SHULKER_BOX,
                    1,
                    meta = fakeBlockStateMeta(contents = arrayOf(null)),
                )
            assertNotNull(service.appraiseItemWithSource(playerId, emptyShulker))

            // Non-empty BundleMeta -> rejected
            val filledBundle = FakeItemStack(Material.BUNDLE, 1, meta = fakeBundleMeta(hasItems = true))
            assertNull(service.appraiseItemWithSource(playerId, filledBundle))

            // Empty BundleMeta -> accepted
            val emptyBundle = FakeItemStack(Material.BUNDLE, 1, meta = fakeBundleMeta(hasItems = false))
            assertNotNull(service.appraiseItemWithSource(playerId, emptyBundle))

            // EntityBlockStorage (bee nest with bees) -> rejected
            val filledBeeNest =
                FakeItemStack(Material.SHULKER_BOX, 1, meta = fakeEntityBlockStorageMeta(entityCount = 2))
            assertNull(service.appraiseItemWithSource(playerId, filledBeeNest))
            val emptyBeeNest =
                FakeItemStack(Material.SHULKER_BOX, 1, meta = fakeEntityBlockStorageMeta(entityCount = 0))
            assertNotNull(service.appraiseItemWithSource(playerId, emptyBeeNest))

            // BrushableBlock with item -> rejected
            val filledBrushable = FakeItemStack(Material.SHULKER_BOX, 1, meta = fakeBrushableMeta(hasItem = true))
            assertNull(service.appraiseItemWithSource(playerId, filledBrushable))

            // ArmorMeta with trim -> rejected
            val trimmedArmor = FakeItemStack(Material.DIAMOND, 1, meta = fakeArmorMeta(hasTrim = true))
            assertNull(service.appraiseItemWithSource(playerId, trimmedArmor))

            // item_name component -> rejected
            val withItemName = FakeItemStack(Material.DIAMOND, 1, meta = fakeItemMeta(hasItemName = true))
            assertNull(service.appraiseItemWithSource(playerId, withItemName))

            // EnchantmentStorageMeta with stored enchants -> rejected
            val storedEnchant = FakeItemStack(Material.DIAMOND, 1, meta = fakeEnchantmentStorageMeta(hasStored = true))
            assertNull(service.appraiseItemWithSource(playerId, storedEnchant))
        }
    }

    @Test
    fun `onBlockPlace cancels normal chest linking to SINGLE delivery chest during delayed update`() {
        val ownerId = UUID.randomUUID()
        val intruderId = UUID.randomUUID()
        val deliveryPos = ChestPos("world", 100, 64, 100)
        val adjacentPos = ChestPos("world", 101, 64, 100)

        WorldCoreDatabase(tempDir.resolve("core-single-link.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())
            service.registerChest(deliveryPos, ownerId)

            val listener = DeliveryChestListener(service, DeliveryChestItem(fakePlugin()))
            val deliveryData = fakeChestBlockData(BlockFace.NORTH, ChestBlockData.Type.SINGLE)
            val placedData = fakeChestBlockData(BlockFace.NORTH, ChestBlockData.Type.RIGHT)
            val deliveryBlock = fakeBlock(deliveryPos, Material.CHEST, blockData = deliveryData)
            val world = fakeWorldWithBlocks(deliveryPos.world, mapOf(deliveryPos to deliveryBlock))
            val placedBlock = fakeBlock(adjacentPos, Material.CHEST, world = world, blockData = placedData)
            val placer = fakePlayer(intruderId, isAdmin = false, messages = mutableListOf())

            val placeEvent =
                BlockPlaceEvent(
                    placedBlock,
                    fakeBlockState(),
                    placedBlock,
                    FakeItemStack(Material.CHEST, 1, meta = null),
                    placer,
                    true,
                    EquipmentSlot.HAND,
                )
            listener.onBlockPlace(placeEvent)
            assertTrue(placeEvent.isCancelled)
        }
    }

    @Test
    fun `onPlayerInteract denies non-owner clicking normal half of a double chest linked to delivery chest`() {
        val ownerId = UUID.randomUUID()
        val intruderId = UUID.randomUUID()
        val deliveryPos = ChestPos("world", 110, 64, 100)
        val normalPos = ChestPos("world", 111, 64, 100)

        WorldCoreDatabase(tempDir.resolve("core-double-interact.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())
            service.registerChest(deliveryPos, ownerId)

            val listener = DeliveryChestListener(service, DeliveryChestItem(fakePlugin()))
            val deliveryChestHolder = fakeChest(deliveryPos)
            val normalChestHolder = fakeChest(normalPos)
            val doubleChest = fakeDoubleChest(deliveryChestHolder, normalChestHolder)
            val doubleInv = fakeInventory(arrayOfNulls(54), doubleChest)
            val normalChestState = fakeChest(normalPos, inventory = doubleInv)
            val normalBlock = fakeBlock(normalPos, Material.CHEST, state = normalChestState)
            val intruder = fakePlayer(intruderId, isAdmin = false, messages = mutableListOf())

            val interactEvent =
                PlayerInteractEvent(
                    intruder,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    normalBlock,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onPlayerInteract(interactEvent)
            assertTrue(interactEvent.isCancelled)
        }
    }

    @Test
    fun `block break cleanup runs at HIGHEST priority so cancelled events do not unregister or duplicate`() {
        val protectMethod = DeliveryChestListener::class.java.getMethod(
            "onBlockBreakProtect",
            BlockBreakEvent::class.java,
        )
        val cleanupMethod = DeliveryChestListener::class.java.getMethod(
            "onBlockBreakCleanup",
            BlockBreakEvent::class.java,
        )
        val protectHandler = protectMethod.getAnnotation(org.bukkit.event.EventHandler::class.java)
        val cleanupHandler = cleanupMethod.getAnnotation(org.bukkit.event.EventHandler::class.java)
        assertNotNull(protectHandler)
        assertNotNull(cleanupHandler)
        assertEquals(EventPriority.HIGH, protectHandler.priority)
        assertTrue(protectHandler.ignoreCancelled)
        assertEquals(EventPriority.HIGHEST, cleanupHandler.priority)
        assertTrue(cleanupHandler.ignoreCancelled)
    }

    @Test
    fun `appraiseItemWithSource keeps custom appraisers working for items with PDC displayName and lore`() {
        val playerId = UUID.randomUUID()
        WorldCoreDatabase(tempDir.resolve("core-custom-meta.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())
            val customAppraiser =
                object : DeliveryAppraiser {
                    override val id: String = "test:custom_fish"

                    override fun appraise(playerId: UUID, item: ItemStack): DeliveryAppraisal? {
                        val meta = item.itemMeta ?: return null
                        if (meta.persistentDataContainer.isEmpty) return null
                        return DeliveryAppraisal(points = 250L, itemCount = item.amount, categoryKey = "CUSTOM_FISH")
                    }
                }
            service.registerAppraiser(customAppraiser)

            val customItem =
                FakeItemStack(
                    Material.DIAMOND,
                    1,
                    meta = fakeItemMeta(pdcEmpty = false, hasDisplayName = true, hasLore = true, hasEnchants = true),
                )
            val matched = service.appraiseItemWithSource(playerId, customItem)
            assertNotNull(matched)
            assertTrue(matched.appraiser === customAppraiser)
            assertEquals(250L, matched.appraisal.points)
        }
    }

    @Test
    fun `onInventoryClose skips auto delivery when admin or non-owner closes another players delivery chest`() {
        val ownerId = UUID.randomUUID()
        val adminId = UUID.randomUUID()
        val chestPos = ChestPos("world", 10, 64, 20)

        WorldCoreDatabase(tempDir.resolve("core-admin-close.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())
            service.registerChest(chestPos, ownerId)

            val listener = DeliveryChestListener(service, DeliveryChestItem(fakePlugin()))
            val slots = arrayOfNulls<ItemStack>(27)
            slots[0] = FakeItemStack(Material.DIAMOND, 2, meta = null)

            val chestHolder = fakeChest(chestPos)
            val inventory = fakeInventory(slots, chestHolder)

            val adminMessages = mutableListOf<String>()
            val adminPlayer = fakePlayer(adminId, isAdmin = true, messages = adminMessages)
            listener.onInventoryClose(InventoryCloseEvent(fakeInventoryView(inventory, adminPlayer)))

            // Admin closing another player's chest must not trigger delivery or clear slots
            assertNotNull(slots[0])
            assertEquals(0, service.getProfile(adminId).pendingDeliveriesCount)
            assertEquals(0, service.getProfile(ownerId).pendingDeliveriesCount)
            assertTrue(adminMessages.isEmpty())

            // Owner closing their own chest must trigger delivery normally
            val ownerMessages = mutableListOf<String>()
            val ownerPlayer = fakePlayer(ownerId, isAdmin = false, messages = ownerMessages)
            listener.onInventoryClose(InventoryCloseEvent(fakeInventoryView(inventory, ownerPlayer)))

            assertNull(slots[0])
            assertEquals(1, service.getProfile(ownerId).pendingDeliveriesCount)
            assertEquals(100L, service.getProfile(ownerId).pendingPointsTotal)
            assertEquals(1, ownerMessages.size)
            assertTrue(ownerMessages.first().contains("100 G"))
        }
    }

    @Test
    fun `onEntityChangeBlock cancels entity destruction of registered delivery chest and allows normal chest`() {
        val ownerId = UUID.randomUUID()
        val deliveryPos = ChestPos("world", 30, 64, 40)
        val normalPos = ChestPos("world", 31, 64, 40)

        WorldCoreDatabase(tempDir.resolve("core-entity-change-block.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())
            service.registerChest(deliveryPos, ownerId)
            val listener = DeliveryChestListener(service, DeliveryChestItem(fakePlugin()))

            val entity = fakeEntity()
            val airData = fakeBlockData(Material.AIR)

            val deliveryEvent = EntityChangeBlockEvent(entity, fakeBlock(deliveryPos, Material.CHEST), airData)
            listener.onEntityChangeBlock(deliveryEvent)
            assertTrue(deliveryEvent.isCancelled)
            assertTrue(service.isDeliveryChest(deliveryPos))

            val normalEvent = EntityChangeBlockEvent(entity, fakeBlock(normalPos, Material.CHEST), airData)
            listener.onEntityChangeBlock(normalEvent)
            assertFalse(normalEvent.isCancelled)
        }
    }

    @Test
    fun `onBlockPlace cleans up stale delivery chest registration when placing normal chest at same position`() {
        val oldOwnerId = UUID.randomUUID()
        val placerId = UUID.randomUUID()
        val pos = ChestPos("world", 50, 64, 60)

        WorldCoreDatabase(tempDir.resolve("core-stale-place.db").toFile()).use { db ->
            val service = WorldCoreService(db, testConfig())
            service.registerChest(pos, oldOwnerId)
            assertTrue(service.isDeliveryChest(pos))

            val listener = DeliveryChestListener(service, DeliveryChestItem(fakePlugin()))
            val placedBlock = fakeBlock(pos, Material.CHEST)
            val replacedState = fakeBlockState()
            val normalChestItem = FakeItemStack(Material.CHEST, 1, meta = null)
            val placer = fakePlayer(placerId, isAdmin = false, messages = mutableListOf())

            val placeEvent =
                BlockPlaceEvent(
                    placedBlock,
                    replacedState,
                    placedBlock,
                    normalChestItem,
                    placer,
                    true,
                    EquipmentSlot.HAND,
                )
            listener.onBlockPlace(placeEvent)

            assertFalse(placeEvent.isCancelled)
            assertFalse(service.isDeliveryChest(pos))
            assertNull(service.getChestOwner(pos))
        }
    }

    private class FakeItemStack(
        private val material: Material,
        private val stackAmount: Int,
        private val meta: ItemMeta? = null,
    ) : ItemStack() {
        override fun getType(): Material = material

        override fun getAmount(): Int = stackAmount

        override fun hasItemMeta(): Boolean = meta != null

        override fun getItemMeta(): ItemMeta? = meta

        override fun clone(): ItemStack = FakeItemStack(material, stackAmount, meta)
    }

    private fun fakePdc(isEmpty: Boolean): PersistentDataContainer = Proxy.newProxyInstance(
        PersistentDataContainer::class.java.classLoader,
        arrayOf(PersistentDataContainer::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "isEmpty" -> isEmpty
            "hashCode" -> 0
            "equals" -> false
            "toString" -> "FakePdc(isEmpty=$isEmpty)"
            else -> null
        }
    } as PersistentDataContainer

    private fun fakeItemMeta(
        pdcEmpty: Boolean = true,
        hasDisplayName: Boolean = false,
        hasLore: Boolean = false,
        hasEnchants: Boolean = false,
        hasItemName: Boolean = false,
    ): ItemMeta {
        val pdc = fakePdc(pdcEmpty)
        return Proxy.newProxyInstance(
            ItemMeta::class.java.classLoader,
            arrayOf(ItemMeta::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "hasDisplayName" -> hasDisplayName
                "hasItemName" -> hasItemName
                "hasLore" -> hasLore
                "hasEnchants" -> hasEnchants
                "hashCode" -> 0
                "equals" -> false
                "toString" -> "FakeItemMeta"
                else -> false
            }
        } as ItemMeta
    }

    private fun fakeEntityBlockStorageMeta(entityCount: Int): ItemMeta {
        val pdc = fakePdc(true)
        val state =
            Proxy.newProxyInstance(
                EntityBlockStorage::class.java.classLoader,
                arrayOf(EntityBlockStorage::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getEntityCount" -> entityCount
                    "hashCode" -> 0
                    "equals" -> false
                    "toString" -> "FakeEntityBlockStorage($entityCount)"
                    else -> null
                }
            } as BlockState
        return Proxy.newProxyInstance(
            BlockStateMeta::class.java.classLoader,
            arrayOf(BlockStateMeta::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "hasBlockState" -> true
                "getBlockState" -> state
                "hasDisplayName", "hasItemName", "hasLore", "hasEnchants" -> false
                "hashCode" -> 0
                "equals" -> false
                "toString" -> "FakeEntityBlockStorageMeta"
                else -> false
            }
        } as ItemMeta
    }

    private fun fakeBrushableMeta(hasItem: Boolean): ItemMeta {
        val pdc = fakePdc(true)
        val item = if (hasItem) FakeItemStack(Material.DIAMOND, 1) else null
        val state =
            Proxy.newProxyInstance(
                BrushableBlock::class.java.classLoader,
                arrayOf(BrushableBlock::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getItem" -> item
                    "hashCode" -> 0
                    "equals" -> false
                    "toString" -> "FakeBrushableBlock($hasItem)"
                    else -> null
                }
            } as BlockState
        return Proxy.newProxyInstance(
            BlockStateMeta::class.java.classLoader,
            arrayOf(BlockStateMeta::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "hasBlockState" -> true
                "getBlockState" -> state
                "hasDisplayName", "hasItemName", "hasLore", "hasEnchants" -> false
                "hashCode" -> 0
                "equals" -> false
                "toString" -> "FakeBrushableMeta"
                else -> false
            }
        } as ItemMeta
    }

    private fun fakeArmorMeta(hasTrim: Boolean): ItemMeta {
        val pdc = fakePdc(true)
        return Proxy.newProxyInstance(
            ArmorMeta::class.java.classLoader,
            arrayOf(ArmorMeta::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "hasTrim" -> hasTrim
                "hasDisplayName", "hasItemName", "hasLore", "hasEnchants" -> false
                "hashCode" -> 0
                "equals" -> false
                "toString" -> "FakeArmorMeta($hasTrim)"
                else -> false
            }
        } as ItemMeta
    }

    private fun fakeEnchantmentStorageMeta(hasStored: Boolean): ItemMeta {
        val pdc = fakePdc(true)
        return Proxy.newProxyInstance(
            EnchantmentStorageMeta::class.java.classLoader,
            arrayOf(EnchantmentStorageMeta::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "hasStoredEnchants" -> hasStored
                "hasDisplayName", "hasItemName", "hasLore", "hasEnchants" -> false
                "hashCode" -> 0
                "equals" -> false
                "toString" -> "FakeEnchantmentStorageMeta($hasStored)"
                else -> false
            }
        } as ItemMeta
    }

    private fun fakeDamageableMeta(hasDamage: Boolean): ItemMeta {
        val pdc = fakePdc(true)
        return Proxy.newProxyInstance(
            ItemMeta::class.java.classLoader,
            arrayOf(ItemMeta::class.java, Damageable::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "hasDamage" -> hasDamage
                "getDamage" -> if (hasDamage) 5 else 0
                "hasDisplayName", "hasLore", "hasEnchants" -> false
                "hashCode" -> 0
                "equals" -> false
                "toString" -> "FakeDamageableMeta(hasDamage=$hasDamage)"
                else -> false
            }
        } as ItemMeta
    }

    private fun fakeBlockStateMeta(contents: Array<ItemStack?>): ItemMeta {
        val pdc = fakePdc(true)
        val innerInventory =
            Proxy.newProxyInstance(
                Inventory::class.java.classLoader,
                arrayOf(Inventory::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getContents" -> contents
                    "hashCode" -> 0
                    "equals" -> false
                    "toString" -> "FakeContainerInventory"
                    else -> null
                }
            } as Inventory
        val blockState =
            Proxy.newProxyInstance(
                BlockState::class.java.classLoader,
                arrayOf(BlockState::class.java, InventoryHolder::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getInventory" -> innerInventory
                    "hashCode" -> 0
                    "equals" -> false
                    "toString" -> "FakeContainerBlockState"
                    else -> null
                }
            } as BlockState
        return Proxy.newProxyInstance(
            BlockStateMeta::class.java.classLoader,
            arrayOf(BlockStateMeta::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "hasBlockState" -> true
                "getBlockState" -> blockState
                "hasDisplayName", "hasLore", "hasEnchants" -> false
                "hashCode" -> 0
                "equals" -> false
                "toString" -> "FakeBlockStateMeta"
                else -> false
            }
        } as ItemMeta
    }

    private fun fakeBundleMeta(hasItems: Boolean): ItemMeta {
        val pdc = fakePdc(true)
        return Proxy.newProxyInstance(
            BundleMeta::class.java.classLoader,
            arrayOf(BundleMeta::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "hasItems" -> hasItems
                "hasDisplayName", "hasLore", "hasEnchants" -> false
                "hashCode" -> 0
                "equals" -> false
                "toString" -> "FakeBundleMeta(hasItems=$hasItems)"
                else -> false
            }
        } as ItemMeta
    }

    private fun fakePlugin(): Plugin = Proxy.newProxyInstance(
        Plugin::class.java.classLoader,
        arrayOf(Plugin::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getName" -> "WorldCore"
            "namespace" -> "worldcore"
            "hashCode" -> 0
            "equals" -> false
            "toString" -> "FakePlugin"
            else -> null
        }
    } as Plugin

    private fun fakeChest(pos: ChestPos, inventory: Inventory? = null): Chest {
        val block = fakeBlock(pos, Material.CHEST)
        return Proxy.newProxyInstance(
            Chest::class.java.classLoader,
            arrayOf(Chest::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getBlock" -> block
                "getInventory" -> inventory
                "hashCode" -> pos.hashCode()
                "equals" -> false
                "toString" -> "FakeChest($pos)"
                else -> null
            }
        } as Chest
    }

    private fun fakeDoubleChest(left: Chest, right: Chest): DoubleChest {
        val constructor =
            DoubleChest::class.java.getDeclaredConstructor(org.bukkit.inventory.DoubleChestInventory::class.java)
        return constructor.newInstance(fakeDoubleChestInventory(left, right))
    }

    private fun fakeDoubleChestInventory(left: Chest, right: Chest): Inventory = Proxy.newProxyInstance(
        org.bukkit.inventory.DoubleChestInventory::class.java.classLoader,
        arrayOf(org.bukkit.inventory.DoubleChestInventory::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getLeftSide" -> fakeInventory(arrayOfNulls(27), left)
            "getRightSide" -> fakeInventory(arrayOfNulls(27), right)
            else -> null
        }
    } as Inventory

    private fun fakeChestBlockData(facing: BlockFace, type: ChestBlockData.Type): ChestBlockData =
        Proxy.newProxyInstance(
            ChestBlockData::class.java.classLoader,
            arrayOf(ChestBlockData::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getFacing" -> facing
                "getType" -> type
                "getMaterial" -> Material.CHEST
                else -> null
            }
        } as ChestBlockData

    private fun fakeWorldWithBlocks(name: String, blocks: Map<ChestPos, Block>): World = Proxy.newProxyInstance(
        World::class.java.classLoader,
        arrayOf(World::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getName" -> name

            "getBlockAt" -> {
                val x = args!![0] as Int
                val y = args[1] as Int
                val z = args[2] as Int
                blocks[ChestPos(name, x, y, z)]
            }

            "hashCode" -> name.hashCode()

            "equals" -> false

            "toString" -> "FakeWorld($name)"

            else -> null
        }
    } as World

    private fun fakeBlock(
        pos: ChestPos,
        material: Material,
        world: World? = null,
        blockData: BlockData? = null,
        state: BlockState? = null,
    ): Block {
        val resolvedWorld =
            world ?: Proxy.newProxyInstance(
                World::class.java.classLoader,
                arrayOf(World::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getName" -> pos.world
                    "hashCode" -> pos.world.hashCode()
                    "equals" -> false
                    "toString" -> "FakeWorld(${pos.world})"
                    else -> null
                }
            } as World
        return Proxy.newProxyInstance(
            Block::class.java.classLoader,
            arrayOf(Block::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getWorld" -> resolvedWorld

                "getX" -> pos.x

                "getY" -> pos.y

                "getZ" -> pos.z

                "getType" -> material

                "getBlockData" -> blockData

                "getState" -> state

                "getRelative" -> {
                    val face = args?.firstOrNull() as? BlockFace
                    if (face != null) {
                        val relPos = ChestPos(pos.world, pos.x + face.modX, pos.y + face.modY, pos.z + face.modZ)
                        resolvedWorld.getBlockAt(relPos.x, relPos.y, relPos.z)
                    } else {
                        null
                    }
                }

                "hashCode" -> pos.hashCode()

                "equals" -> false

                "toString" -> "FakeBlock($pos, $material)"

                else -> null
            }
        } as Block
    }

    private fun fakeEntity(): Entity = Proxy.newProxyInstance(
        Entity::class.java.classLoader,
        arrayOf(Entity::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "hashCode" -> 0
            "equals" -> false
            "toString" -> "FakeEntity"
            else -> null
        }
    } as Entity

    private fun fakeBlockData(material: Material): BlockData = Proxy.newProxyInstance(
        BlockData::class.java.classLoader,
        arrayOf(BlockData::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getMaterial" -> material
            "hashCode" -> material.hashCode()
            "equals" -> false
            "toString" -> "FakeBlockData($material)"
            else -> null
        }
    } as BlockData

    private fun fakeBlockState(): BlockState = Proxy.newProxyInstance(
        BlockState::class.java.classLoader,
        arrayOf(BlockState::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "hashCode" -> 0
            "equals" -> false
            "toString" -> "FakeBlockState"
            else -> null
        }
    } as BlockState

    private fun fakeInventory(slots: Array<ItemStack?>, holder: InventoryHolder): Inventory = Proxy.newProxyInstance(
        Inventory::class.java.classLoader,
        arrayOf(Inventory::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getHolder" -> holder

            "getSize" -> slots.size

            "getItem" -> slots[args!![0] as Int]

            "setItem" -> {
                slots[args!![0] as Int] = args[1] as ItemStack?
                null
            }

            "getContents" -> slots

            "hashCode" -> System.identityHashCode(slots)

            "equals" -> false

            "toString" -> "FakeInventory"

            else -> null
        }
    } as Inventory

    private fun fakeInventoryView(topInventory: Inventory, player: Player): InventoryView = Proxy.newProxyInstance(
        InventoryView::class.java.classLoader,
        arrayOf(InventoryView::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getTopInventory" -> topInventory
            "getPlayer" -> player
            "hashCode" -> 0
            "equals" -> false
            "toString" -> "FakeInventoryView"
            else -> null
        }
    } as InventoryView

    private fun fakePlayer(playerId: UUID, isAdmin: Boolean, messages: MutableList<String>): Player {
        val plain = PlainTextComponentSerializer.plainText()
        return Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getUniqueId" -> playerId

                "hasPermission" -> isAdmin

                "sendMessage" -> {
                    val first = args?.firstOrNull()
                    if (first is Component) {
                        messages.add(plain.serialize(first))
                    }
                    null
                }

                "hashCode" -> playerId.hashCode()

                "equals" -> false

                "toString" -> "FakePlayer($playerId)"

                else -> null
            }
        } as Player
    }
}
