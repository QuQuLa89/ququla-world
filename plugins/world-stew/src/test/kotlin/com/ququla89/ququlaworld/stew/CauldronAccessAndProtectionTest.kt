package com.ququla89.ququlaworld.stew

import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.config.WorldStewConfig
import com.ququla89.ququlaworld.stew.gui.CauldronGui
import com.ququla89.ququlaworld.stew.gui.CauldronGuiHolder
import com.ququla89.ququlaworld.stew.gui.StewCollectionGui
import com.ququla89.ququlaworld.stew.item.CraftedStewItem
import com.ququla89.ququlaworld.stew.listener.CauldronListener
import com.ququla89.ququlaworld.stew.service.WorldStewService
import com.ququla89.ququlaworld.stew.storage.CauldronPos
import com.ququla89.ququlaworld.stew.storage.StewDatabase
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Server
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.BlockState
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.Player
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.CauldronLevelChangeEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.InventoryView
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.io.TempDir
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CauldronAccessAndProtectionTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `onPlayerInteract allows owner and admin but denies third party on active cauldron`() {
        val ownerId = UUID.randomUUID()
        val adminId = UUID.randomUUID()
        val intruderId = UUID.randomUUID()
        val pos = CauldronPos("world", 12, 65, 24)

        StewDatabase(tempDir.resolve("stew-access-interact.db").toFile()).use { db ->
            val service = WorldStewService(db, WorldStewConfig.from(YamlConfiguration()))
            service.addBowls(pos, ownerId, StewFireType.CAMPFIRE, 1)

            val server = createFakeServer()
            val plugin = createFakePlugin("WorldStew", server)
            val craftedStewItem = CraftedStewItem(plugin)
            val collectionGui = StewCollectionGui(plugin, service, createFakeWorldCoreApi())
            val fakeInventory = createFakeInventory()
            val cauldronGui =
                CauldronGui(
                    plugin = plugin,
                    service = service,
                    craftedStewItem = craftedStewItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { _, _ -> fakeInventory },
                    denySoundPlayer = {},
                )
            val listener = CauldronListener(service, cauldronGui, craftedStewItem, server)
            val world = createFakeWorld(pos.world)
            val block = createFakeBlock(world, pos.x, pos.y, pos.z, Material.WATER_CAULDRON)

            val owner = FakePlayerHandle(ownerId, world)
            val ownerEvent =
                PlayerInteractEvent(
                    owner.player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    block,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onPlayerInteract(ownerEvent)
            assertTrue(ownerEvent.isCancelled)
            assertEquals(1, owner.openedInventories)
            assertTrue(owner.messages.isEmpty())
            cauldronGui.clearAllViewersForPos(pos)

            val admin = FakePlayerHandle(adminId, world, permissions = setOf(CauldronListener.ADMIN_PERMISSION))
            val adminEvent =
                PlayerInteractEvent(
                    admin.player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    block,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onPlayerInteract(adminEvent)
            assertTrue(adminEvent.isCancelled)
            assertEquals(1, admin.openedInventories)
            assertTrue(admin.messages.isEmpty())
            cauldronGui.clearAllViewersForPos(pos)

            val intruder = FakePlayerHandle(intruderId, world)
            val intruderEvent =
                PlayerInteractEvent(
                    intruder.player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    block,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onPlayerInteract(intruderEvent)
            assertTrue(intruderEvent.isCancelled)
            assertEquals(0, intruder.openedInventories)
            assertTrue(intruder.messages.any { it.contains("他のプレイヤーが使用中の大釜") })

            val sneakingIntruder = FakePlayerHandle(intruderId, world, sneaking = true)
            val sneakEvent =
                PlayerInteractEvent(
                    sneakingIntruder.player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    block,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onPlayerInteract(sneakEvent)
            assertTrue(sneakEvent.isCancelled)
            assertEquals(0, sneakingIntruder.openedInventories)
            assertTrue(sneakingIntruder.messages.any { it.contains("他のプレイヤーが使用中の大釜") })
        }
    }

    @Test
    fun `CauldronGui open allows owner and admin but denies third party`() {
        val ownerId = UUID.randomUUID()
        val adminId = UUID.randomUUID()
        val intruderId = UUID.randomUUID()
        val pos = CauldronPos("world", 32, 65, 44)

        StewDatabase(tempDir.resolve("stew-access-gui.db").toFile()).use { db ->
            val service = WorldStewService(db, WorldStewConfig.from(YamlConfiguration()))
            service.addBowls(pos, ownerId, StewFireType.CAMPFIRE, 1)

            val server = createFakeServer()
            val plugin = createFakePlugin("WorldStew", server)
            val craftedStewItem = CraftedStewItem(plugin)
            val collectionGui = StewCollectionGui(plugin, service, createFakeWorldCoreApi())
            val fakeInventory = createFakeInventory()
            val cauldronGui =
                CauldronGui(
                    plugin = plugin,
                    service = service,
                    craftedStewItem = craftedStewItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { _, _ -> fakeInventory },
                    denySoundPlayer = {},
                )
            val world = createFakeWorld(pos.world)
            val block = createFakeBlock(world, pos.x, pos.y, pos.z, Material.WATER_CAULDRON)

            val owner = FakePlayerHandle(ownerId, world)
            cauldronGui.open(owner.player, block)
            assertEquals(1, owner.openedInventories)
            assertTrue(owner.messages.isEmpty())
            cauldronGui.clearAllViewersForPos(pos)

            val admin = FakePlayerHandle(adminId, world, permissions = setOf(CauldronListener.ADMIN_PERMISSION))
            cauldronGui.open(admin.player, block)
            assertEquals(1, admin.openedInventories)
            assertTrue(admin.messages.isEmpty())
            cauldronGui.clearAllViewersForPos(pos)

            val intruder = FakePlayerHandle(intruderId, world)
            cauldronGui.open(intruder.player, block)
            assertEquals(0, intruder.openedInventories)
            assertTrue(intruder.messages.any { it.contains("他のプレイヤーが使用中の大釜") })
        }
    }

    @Test
    fun `active cauldron cancels off-hand interact and external CauldronLevelChangeEvent`() {
        val ownerId = UUID.randomUUID()
        val intruderId = UUID.randomUUID()
        val activePos = CauldronPos("world", 50, 70, 60)
        val unusedPos = CauldronPos("world", 52, 70, 60)

        StewDatabase(tempDir.resolve("stew-protection.db").toFile()).use { db ->
            val service = WorldStewService(db, WorldStewConfig.from(YamlConfiguration()))
            service.addBowls(activePos, ownerId, StewFireType.CAMPFIRE, 1)

            val server = createFakeServer()
            val plugin = createFakePlugin("WorldStew", server)
            val craftedStewItem = CraftedStewItem(plugin)
            val collectionGui = StewCollectionGui(plugin, service, createFakeWorldCoreApi())
            val fakeInventory = createFakeInventory()
            val cauldronGui =
                CauldronGui(
                    plugin = plugin,
                    service = service,
                    craftedStewItem = craftedStewItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { _, _ -> fakeInventory },
                    denySoundPlayer = {},
                )
            val listener = CauldronListener(service, cauldronGui, craftedStewItem, server)
            val world = createFakeWorld(activePos.world)
            val activeBlock = createFakeBlock(world, activePos.x, activePos.y, activePos.z, Material.WATER_CAULDRON)
            val unusedBlock = createFakeBlock(world, unusedPos.x, unusedPos.y, unusedPos.z, Material.CAULDRON)
            val intruder = FakePlayerHandle(intruderId, world)
            val owner = FakePlayerHandle(ownerId, world)

            val offHandIntruderEvent =
                PlayerInteractEvent(
                    intruder.player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    activeBlock,
                    BlockFace.UP,
                    EquipmentSlot.OFF_HAND,
                )
            listener.onPlayerInteract(offHandIntruderEvent)
            assertTrue(offHandIntruderEvent.isCancelled)
            assertEquals(0, intruder.openedInventories)

            val offHandOwnerEvent =
                PlayerInteractEvent(
                    owner.player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    activeBlock,
                    BlockFace.UP,
                    EquipmentSlot.OFF_HAND,
                )
            listener.onPlayerInteract(offHandOwnerEvent)
            assertTrue(offHandOwnerEvent.isCancelled)
            assertEquals(0, owner.openedInventories)

            val offHandUnusedEvent =
                PlayerInteractEvent(
                    intruder.player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    unusedBlock,
                    BlockFace.UP,
                    EquipmentSlot.OFF_HAND,
                )
            listener.onPlayerInteract(offHandUnusedEvent)
            assertFalse(offHandUnusedEvent.isCancelled)

            val newState = createFakeBlockState()
            val reasons =
                listOf(
                    CauldronLevelChangeEvent.ChangeReason.BUCKET_EMPTY,
                    CauldronLevelChangeEvent.ChangeReason.BUCKET_FILL,
                    CauldronLevelChangeEvent.ChangeReason.BOTTLE_FILL,
                    CauldronLevelChangeEvent.ChangeReason.EVAPORATE,
                    CauldronLevelChangeEvent.ChangeReason.NATURAL_FILL,
                )
            for (reason in reasons) {
                val activeChangeEvent = CauldronLevelChangeEvent(activeBlock, intruder.player, reason, newState)
                listener.onCauldronLevelChange(activeChangeEvent)
                assertTrue(activeChangeEvent.isCancelled, "Expected active cauldron change ($reason) to be cancelled")
            }

            val unusedChangeEvent =
                CauldronLevelChangeEvent(
                    unusedBlock,
                    intruder.player,
                    CauldronLevelChangeEvent.ChangeReason.BUCKET_EMPTY,
                    newState,
                )
            listener.onCauldronLevelChange(unusedChangeEvent)
            assertFalse(unusedChangeEvent.isCancelled)
        }
    }

    @Test
    fun `CauldronGui open keeps viewer lock during synchronous InventoryCloseEvent on reopen`() {
        val ownerId = UUID.randomUUID()
        val adminId = UUID.randomUUID()
        val pos = CauldronPos("world", 70, 65, 80)

        StewDatabase(tempDir.resolve("stew-switching-view.db").toFile()).use { db ->
            val service = WorldStewService(db, WorldStewConfig.from(YamlConfiguration()))
            service.addBowls(pos, ownerId, StewFireType.CAMPFIRE, 1)

            val playersById = mutableMapOf<UUID, Player>()
            val server = createFakeServer(playersById)
            val plugin = createFakePlugin("WorldStew", server)
            val craftedStewItem = CraftedStewItem(plugin)
            val collectionGui = StewCollectionGui(plugin, service, createFakeWorldCoreApi())
            val cauldronGui =
                CauldronGui(
                    plugin = plugin,
                    service = service,
                    craftedStewItem = craftedStewItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { block, armed ->
                        val blockPos = CauldronPos(block.world.name, block.x, block.y, block.z)
                        createFakeInventory(CauldronGuiHolder(blockPos, armed))
                    },
                    denySoundPlayer = {},
                )
            val world = createFakeWorld(pos.world)
            val block = createFakeBlock(world, pos.x, pos.y, pos.z, Material.WATER_CAULDRON)

            lateinit var owner: FakePlayerHandle
            owner =
                FakePlayerHandle(
                    uuid = ownerId,
                    world = world,
                    onOpenInventory = { previousTop ->
                        if (previousTop.holder is CauldronGuiHolder) {
                            val closeView = createFakeInventoryView(owner.player, previousTop)
                            cauldronGui.onInventoryClose(InventoryCloseEvent(closeView))
                        }
                    },
                )
            val admin = FakePlayerHandle(adminId, world, permissions = setOf(CauldronListener.ADMIN_PERMISSION))
            playersById[ownerId] = owner.player
            playersById[adminId] = admin.player

            // Initial open + reopen triggering synchronous InventoryCloseEvent
            cauldronGui.open(owner.player, block)
            cauldronGui.open(owner.player, block, discardArmed = true)
            assertEquals(2, owner.openedInventories)

            // Viewer lock must still be active, blocking another player
            cauldronGui.open(admin.player, block)
            assertEquals(0, admin.openedInventories)
            assertTrue(admin.messages.any { it.contains("他のプレイヤーがこの大釜を操作中です") })

            // Normal close outside switchingView releases the lock
            val finalCloseView = createFakeInventoryView(owner.player, createFakeInventory(CauldronGuiHolder(pos)))
            cauldronGui.onInventoryClose(InventoryCloseEvent(finalCloseView))

            cauldronGui.open(admin.player, block)
            assertEquals(1, admin.openedInventories)
        }
    }

    @Test
    fun `CauldronGui open cleans up switchingView guard when openInventory throws`() {
        val ownerId = UUID.randomUUID()
        val adminId = UUID.randomUUID()
        val pos = CauldronPos("world", 75, 65, 85)

        StewDatabase(tempDir.resolve("stew-switching-throw.db").toFile()).use { db ->
            val service = WorldStewService(db, WorldStewConfig.from(YamlConfiguration()))
            service.addBowls(pos, ownerId, StewFireType.CAMPFIRE, 1)

            val playersById = mutableMapOf<UUID, Player>()
            val server = createFakeServer(playersById)
            val plugin = createFakePlugin("WorldStew", server)
            val craftedStewItem = CraftedStewItem(plugin)
            val collectionGui = StewCollectionGui(plugin, service, createFakeWorldCoreApi())
            val cauldronGui =
                CauldronGui(
                    plugin = plugin,
                    service = service,
                    craftedStewItem = craftedStewItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { block, armed ->
                        val blockPos = CauldronPos(block.world.name, block.x, block.y, block.z)
                        createFakeInventory(CauldronGuiHolder(blockPos, armed))
                    },
                    denySoundPlayer = {},
                )
            val world = createFakeWorld(pos.world)
            val block = createFakeBlock(world, pos.x, pos.y, pos.z, Material.WATER_CAULDRON)

            val owner =
                FakePlayerHandle(
                    uuid = ownerId,
                    world = world,
                    onOpenInventory = { error("simulated open failure") },
                )
            val admin = FakePlayerHandle(adminId, world, permissions = setOf(CauldronListener.ADMIN_PERMISSION))
            playersById[ownerId] = owner.player
            playersById[adminId] = admin.player

            assertFailsWith<IllegalStateException> {
                cauldronGui.open(owner.player, block)
            }

            // switchingView must be cleaned up by finally so subsequent close releases lock
            val closeView = createFakeInventoryView(owner.player, createFakeInventory(CauldronGuiHolder(pos)))
            cauldronGui.onInventoryClose(InventoryCloseEvent(closeView))

            cauldronGui.open(admin.player, block)
            assertEquals(1, admin.openedInventories)
        }
    }

    @Test
    fun `resolveUnusedCauldronAction allows vanilla potion lava and powder snow interactions`() {
        assertEquals(
            CauldronListener.UnusedCauldronAction.ALLOW_VANILLA,
            CauldronListener.resolveUnusedCauldronAction(
                isSneaking = false,
                heldMaterial = Material.POTION,
                cauldronType = Material.CAULDRON,
                waterLevel = 0,
            ),
        )
        assertEquals(
            CauldronListener.UnusedCauldronAction.ALLOW_VANILLA,
            CauldronListener.resolveUnusedCauldronAction(
                isSneaking = false,
                heldMaterial = Material.LAVA_BUCKET,
                cauldronType = Material.CAULDRON,
                waterLevel = 0,
            ),
        )
        assertEquals(
            CauldronListener.UnusedCauldronAction.ALLOW_VANILLA,
            CauldronListener.resolveUnusedCauldronAction(
                isSneaking = false,
                heldMaterial = Material.POWDER_SNOW_BUCKET,
                cauldronType = Material.CAULDRON,
                waterLevel = 0,
            ),
        )
    }

    @Test
    fun `empty cauldron break still closes active viewer inventory`() {
        val viewerId = UUID.randomUUID()
        val pos = CauldronPos("world", 88, 65, 99)

        StewDatabase(tempDir.resolve("stew-empty-break.db").toFile()).use { db ->
            val service = WorldStewService(db, WorldStewConfig.from(YamlConfiguration()))
            val playersById = mutableMapOf<UUID, Player>()
            val server = createFakeServer(playersById)
            val plugin = createFakePlugin("WorldStew", server)
            val craftedStewItem = CraftedStewItem(plugin)
            val collectionGui = StewCollectionGui(plugin, service, createFakeWorldCoreApi())
            val cauldronGui =
                CauldronGui(
                    plugin = plugin,
                    service = service,
                    craftedStewItem = craftedStewItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { block, armed ->
                        val blockPos = CauldronPos(block.world.name, block.x, block.y, block.z)
                        createFakeInventory(CauldronGuiHolder(blockPos, armed))
                    },
                    denySoundPlayer = {},
                )
            val listener = CauldronListener(service, cauldronGui, craftedStewItem, server)
            val world = createFakeWorld(pos.world)
            val block = createFakeBlock(world, pos.x, pos.y, pos.z, Material.CAULDRON)
            val viewer = FakePlayerHandle(viewerId, world)
            playersById[viewerId] = viewer.player

            cauldronGui.open(viewer.player, block)
            assertEquals(0, viewer.closedInventories)

            listener.onBlockBreak(BlockBreakEvent(block, viewer.player))
            assertEquals(1, viewer.closedInventories)
        }
    }

    private inner class FakePlayerHandle(
        private val uuid: UUID,
        private val world: World,
        private val permissions: Set<String> = emptySet(),
        private val sneaking: Boolean = false,
        private val onOpenInventory: (Inventory) -> Unit = {},
    ) {
        var openedInventories: Int = 0
            private set
        var closedInventories: Int = 0
            private set
        private var currentTopInventory: Inventory = createFakeInventory()
        val messages: MutableList<String> = mutableListOf()

        val player: Player =
            Proxy.newProxyInstance(
                Player::class.java.classLoader,
                arrayOf(Player::class.java),
            ) { proxy, method, args ->
                when (method.name) {
                    "getUniqueId" -> uuid

                    "hasPermission" -> (args?.firstOrNull() as? String)?.let { it in permissions } == true

                    "isSneaking" -> sneaking

                    "isOnline" -> true

                    "getLocation" -> Location(world, 0.0, 64.0, 0.0)

                    "openInventory" -> recordOpenInventory(args?.firstOrNull() as? Inventory)

                    "getOpenInventory" -> createFakeInventoryView(proxy as Player, currentTopInventory)

                    "closeInventory" -> {
                        closedInventories += 1
                        currentTopInventory = createFakeInventory()
                        null
                    }

                    "sendMessage" -> recordMessage(args?.firstOrNull())

                    "playSound" -> null

                    "equals" -> proxy === args?.firstOrNull()

                    "hashCode" -> System.identityHashCode(proxy)

                    "toString" -> "FakePlayer($uuid)"

                    else -> defaultReturnValue(method.returnType)
                }
            } as Player

        private fun recordOpenInventory(inventory: Inventory?): Any? {
            val previousTop = currentTopInventory
            onOpenInventory(previousTop)
            openedInventories += 1
            if (inventory != null) {
                currentTopInventory = inventory
            }
            return null
        }

        private fun recordMessage(arg: Any?): Any? {
            val component = arg as? Component
            if (component != null) {
                messages.add(PlainTextComponentSerializer.plainText().serialize(component))
            }
            return null
        }
    }

    private fun createFakeServer(playersById: Map<UUID, Player> = emptyMap()): Server = Proxy.newProxyInstance(
        Server::class.java.classLoader,
        arrayOf(Server::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getPlayer" -> (args?.firstOrNull() as? UUID)?.let { playersById[it] }
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeServer"
            else -> defaultReturnValue(method.returnType)
        }
    } as Server

    private fun createFakePlugin(name: String, server: Server): Plugin = Proxy.newProxyInstance(
        Plugin::class.java.classLoader,
        arrayOf(Plugin::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getName" -> name
            "namespace" -> name.lowercase()
            "getServer" -> server
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakePlugin($name)"
            else -> defaultReturnValue(method.returnType)
        }
    } as Plugin

    private fun createFakeWorldCoreApi(): WorldCoreApi = Proxy.newProxyInstance(
        WorldCoreApi::class.java.classLoader,
        arrayOf(WorldCoreApi::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeWorldCoreApi"
            else -> defaultReturnValue(method.returnType)
        }
    } as WorldCoreApi

    private fun createFakeWorld(name: String): World = Proxy.newProxyInstance(
        World::class.java.classLoader,
        arrayOf(World::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getName" -> name
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeWorld($name)"
            else -> defaultReturnValue(method.returnType)
        }
    } as World

    private fun createFakeBlock(world: World, x: Int, y: Int, z: Int, type: Material): Block = Proxy.newProxyInstance(
        Block::class.java.classLoader,
        arrayOf(Block::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getWorld" -> world
            "getX" -> x
            "getY" -> y
            "getZ" -> z
            "getType" -> type
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeBlock($type@$x,$y,$z)"
            else -> defaultReturnValue(method.returnType)
        }
    } as Block

    private fun createFakeBlockState(): BlockState = Proxy.newProxyInstance(
        BlockState::class.java.classLoader,
        arrayOf(BlockState::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeBlockState"
            else -> defaultReturnValue(method.returnType)
        }
    } as BlockState

    private fun createFakeInventory(holder: InventoryHolder? = null): Inventory = Proxy.newProxyInstance(
        Inventory::class.java.classLoader,
        arrayOf(Inventory::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getHolder" -> holder
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeInventory"
            else -> defaultReturnValue(method.returnType)
        }
    } as Inventory

    private fun createFakeInventoryView(player: Player, topInventory: Inventory): InventoryView =
        Proxy.newProxyInstance(
            InventoryView::class.java.classLoader,
            arrayOf(InventoryView::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "getTopInventory" -> topInventory
                "getPlayer" -> player
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakeInventoryView"
                else -> defaultReturnValue(method.returnType)
            }
        } as InventoryView

    private fun defaultReturnValue(returnType: Class<*>): Any? = when (returnType) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Double::class.javaPrimitiveType -> 0.0
        Float::class.javaPrimitiveType -> 0f
        Short::class.javaPrimitiveType -> 0.toShort()
        Byte::class.javaPrimitiveType -> 0.toByte()
        Char::class.javaPrimitiveType -> '\u0000'
        else -> null
    }
}
