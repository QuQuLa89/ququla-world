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
import org.bukkit.block.BlockState
import org.bukkit.block.Chest
import org.bukkit.block.data.BlockData
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.InventoryView
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.BlockStateMeta
import org.bukkit.inventory.meta.BundleMeta
import org.bukkit.inventory.meta.Damageable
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
        }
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
    ): ItemMeta {
        val pdc = fakePdc(pdcEmpty)
        return Proxy.newProxyInstance(
            ItemMeta::class.java.classLoader,
            arrayOf(ItemMeta::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "hasDisplayName" -> hasDisplayName
                "hasLore" -> hasLore
                "hasEnchants" -> hasEnchants
                "hashCode" -> 0
                "equals" -> false
                "toString" -> "FakeItemMeta"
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

    private fun fakeChest(pos: ChestPos): Chest {
        val block = fakeBlock(pos, Material.CHEST)
        return Proxy.newProxyInstance(
            Chest::class.java.classLoader,
            arrayOf(Chest::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getBlock" -> block
                "hashCode" -> pos.hashCode()
                "equals" -> false
                "toString" -> "FakeChest($pos)"
                else -> null
            }
        } as Chest
    }

    private fun fakeBlock(pos: ChestPos, material: Material): Block {
        val world =
            Proxy.newProxyInstance(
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
        ) { _, method, _ ->
            when (method.name) {
                "getWorld" -> world
                "getX" -> pos.x
                "getY" -> pos.y
                "getZ" -> pos.z
                "getType" -> material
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
