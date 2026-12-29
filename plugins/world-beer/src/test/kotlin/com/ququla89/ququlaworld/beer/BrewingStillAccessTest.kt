package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.config.WorldBeerConfig
import com.ququla89.ququlaworld.beer.gui.BeerCollectionGui
import com.ququla89.ququlaworld.beer.gui.StillGui
import com.ququla89.ququlaworld.beer.gui.StillGuiHolder
import com.ququla89.ququlaworld.beer.item.CraftedBeerItem
import com.ququla89.ququlaworld.beer.listener.BrewingStillListener
import com.ququla89.ququlaworld.beer.service.WorldBeerService
import com.ququla89.ququlaworld.beer.storage.BeerDatabase
import com.ququla89.ququlaworld.beer.storage.StillPos
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Server
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.BlockState
import org.bukkit.block.BrewingStand
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.Player
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.BrewerInventory
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.InventoryView
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.io.TempDir
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrewingStillAccessTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `onPlayerInteract allows owner and admin but denies third party on active still`() {
        val ownerId = UUID.randomUUID()
        val adminId = UUID.randomUUID()
        val intruderId = UUID.randomUUID()
        val pos = StillPos("world", 10, 64, 20)

        BeerDatabase(tempDir.resolve("beer-access-interact.db").toFile()).use { db ->
            val service = WorldBeerService(db, WorldBeerConfig.from(YamlConfiguration()))
            service.addWaterBottles(pos, ownerId, 1)

            val server = createFakeServer()
            val plugin = createFakePlugin("WorldBeer", server)
            val craftedBeerItem = CraftedBeerItem(plugin)
            val collectionGui = BeerCollectionGui(plugin, service, createFakeWorldCoreApi())
            val fakeInventory = createFakeInventory()
            val stillGui =
                StillGui(
                    plugin = plugin,
                    service = service,
                    craftedBeerItem = craftedBeerItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { _, _ -> fakeInventory },
                    denySoundPlayer = {},
                )
            val listener = BrewingStillListener(service, stillGui, craftedBeerItem, server)
            val world = createFakeWorld(pos.world)
            val block = createFakeBlock(world, pos.x, pos.y, pos.z, Material.BREWING_STAND)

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
            stillGui.clearAllViewersForPos(pos)

            val admin = FakePlayerHandle(adminId, world, permissions = setOf(BrewingStillListener.ADMIN_PERMISSION))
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
            stillGui.clearAllViewersForPos(pos)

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
            assertTrue(intruder.messages.any { it.contains("他のプレイヤーが使用中の蒸留台") })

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
            assertTrue(sneakingIntruder.messages.any { it.contains("他のプレイヤーが使用中の蒸留台") })
        }
    }

    @Test
    fun `StillGui openByPos allows owner and admin but denies third party`() {
        val ownerId = UUID.randomUUID()
        val adminId = UUID.randomUUID()
        val intruderId = UUID.randomUUID()
        val pos = StillPos("world", 30, 64, 40)

        BeerDatabase(tempDir.resolve("beer-access-gui.db").toFile()).use { db ->
            val service = WorldBeerService(db, WorldBeerConfig.from(YamlConfiguration()))
            service.addWaterBottles(pos, ownerId, 2)

            val server = createFakeServer()
            val plugin = createFakePlugin("WorldBeer", server)
            val craftedBeerItem = CraftedBeerItem(plugin)
            val collectionGui = BeerCollectionGui(plugin, service, createFakeWorldCoreApi())
            val fakeInventory = createFakeInventory()
            val stillGui =
                StillGui(
                    plugin = plugin,
                    service = service,
                    craftedBeerItem = craftedBeerItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { _, _ -> fakeInventory },
                    denySoundPlayer = {},
                )
            val world = createFakeWorld(pos.world)

            val owner = FakePlayerHandle(ownerId, world)
            stillGui.openByPos(owner.player, pos)
            assertEquals(1, owner.openedInventories)
            assertTrue(owner.messages.isEmpty())
            stillGui.clearAllViewersForPos(pos)

            val admin = FakePlayerHandle(adminId, world, permissions = setOf(BrewingStillListener.ADMIN_PERMISSION))
            stillGui.openByPos(admin.player, pos)
            assertEquals(1, admin.openedInventories)
            assertTrue(admin.messages.isEmpty())
            stillGui.clearAllViewersForPos(pos)

            val intruder = FakePlayerHandle(intruderId, world)
            stillGui.openByPos(intruder.player, pos)
            assertEquals(0, intruder.openedInventories)
            assertTrue(intruder.messages.any { it.contains("他のプレイヤーが使用中の蒸留台") })
        }
    }

    @Test
    fun `clearAllViewersForPos and empty block break close online viewer inventory`() {
        val viewerId = UUID.randomUUID()
        val otherViewerId = UUID.randomUUID()
        val pos = StillPos("world", 70, 64, 80)
        val otherPos = StillPos("world", 72, 64, 80)

        BeerDatabase(tempDir.resolve("beer-break-close.db").toFile()).use { db ->
            val service = WorldBeerService(db, WorldBeerConfig.from(YamlConfiguration()))
            val playersById = mutableMapOf<UUID, Player>()
            val world = createFakeWorld(pos.world)
            val server = createFakeServer(playersById = playersById, worldsByName = mapOf(pos.world to world))
            val plugin = createFakePlugin("WorldBeer", server)
            val craftedBeerItem = CraftedBeerItem(plugin)
            val collectionGui = BeerCollectionGui(plugin, service, createFakeWorldCoreApi())
            val stillGui =
                StillGui(
                    plugin = plugin,
                    service = service,
                    craftedBeerItem = craftedBeerItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { targetPos, confirm ->
                        createFakeInventory(StillGuiHolder(targetPos, confirm))
                    },
                    denySoundPlayer = {},
                )
            val listener = BrewingStillListener(service, stillGui, craftedBeerItem, server)

            val viewer = FakePlayerHandle(viewerId, world)
            val otherViewer = FakePlayerHandle(otherViewerId, world)
            playersById[viewerId] = viewer.player
            playersById[otherViewerId] = otherViewer.player

            stillGui.openByPos(viewer.player, pos)
            stillGui.openByPos(otherViewer.player, otherPos)
            assertEquals(0, viewer.closedInventories)
            assertEquals(0, otherViewer.closedInventories)

            val block = createFakeBlock(world, pos.x, pos.y, pos.z, Material.BREWING_STAND)
            listener.onBlockBreak(BlockBreakEvent(block, viewer.player))

            assertEquals(1, viewer.closedInventories)
            assertEquals(0, otherViewer.closedInventories)
        }
    }

    @Test
    fun `StillGui onInventoryClick closes GUI and aborts when still block is destroyed`() {
        val viewerId = UUID.randomUUID()
        val pos = StillPos("world", 90, 64, 100)

        BeerDatabase(tempDir.resolve("beer-click-destroyed.db").toFile()).use { db ->
            val service = WorldBeerService(db, WorldBeerConfig.from(YamlConfiguration()))
            val airBlockByPos = mutableMapOf<Triple<Int, Int, Int>, Block>()
            val world = createFakeWorld(pos.world, blockLookup = { x, y, z -> airBlockByPos[Triple(x, y, z)] })
            val airBlock = createFakeBlock(world, pos.x, pos.y, pos.z, Material.AIR)
            airBlockByPos[Triple(pos.x, pos.y, pos.z)] = airBlock

            val playersById = mutableMapOf<UUID, Player>()
            val server = createFakeServer(playersById = playersById, worldsByName = mapOf(pos.world to world))
            val plugin = createFakePlugin("WorldBeer", server)
            val craftedBeerItem = CraftedBeerItem(plugin)
            val collectionGui = BeerCollectionGui(plugin, service, createFakeWorldCoreApi())
            val stillGui =
                StillGui(
                    plugin = plugin,
                    service = service,
                    craftedBeerItem = craftedBeerItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { targetPos, confirm ->
                        createFakeInventory(StillGuiHolder(targetPos, confirm))
                    },
                    denySoundPlayer = {},
                )

            val viewer = FakePlayerHandle(viewerId, world)
            playersById[viewerId] = viewer.player
            stillGui.openByPos(viewer.player, pos)

            val topInventory = createFakeInventory(StillGuiHolder(pos))
            val bottomInventory = createFakeInventory(null)
            val view = createFakeInventoryView(viewer.player, topInventory, bottomInventory)
            val clickEvent =
                InventoryClickEvent(
                    view,
                    InventoryType.SlotType.CONTAINER,
                    0,
                    ClickType.LEFT,
                    InventoryAction.PICKUP_ALL,
                )

            stillGui.onInventoryClick(clickEvent)

            assertTrue(clickEvent.isCancelled)
            assertEquals(1, viewer.closedInventories)
            assertNull(service.getStill(pos))
        }
    }

    @Test
    fun `empty brewing stand with vanilla contents denies StillGui and sneak opens vanilla inventory`() {
        val playerId = UUID.randomUUID()
        val pos = StillPos("world", 110, 64, 120)

        BeerDatabase(tempDir.resolve("beer-vanilla-stand.db").toFile()).use { db ->
            val service = WorldBeerService(db, WorldBeerConfig.from(YamlConfiguration()))
            val server = createFakeServer()
            val plugin = createFakePlugin("WorldBeer", server)
            val craftedBeerItem = CraftedBeerItem(plugin)
            val collectionGui = BeerCollectionGui(plugin, service, createFakeWorldCoreApi())
            val stillGui =
                StillGui(
                    plugin = plugin,
                    service = service,
                    craftedBeerItem = craftedBeerItem,
                    collectionGui = collectionGui,
                    inventoryProvider = { _, _ -> createFakeInventory() },
                    denySoundPlayer = {},
                )
            val listener = BrewingStillListener(service, stillGui, craftedBeerItem, server)
            val vanillaItem =
                object : ItemStack() {
                    override fun getType(): Material = Material.POTION

                    override fun getAmount(): Int = 1

                    override fun clone(): ItemStack = this
                }
            val brewerInv =
                Proxy.newProxyInstance(
                    BrewerInventory::class.java.classLoader,
                    arrayOf(BrewerInventory::class.java),
                ) { _, method, _ ->
                    when (method.name) {
                        "getContents" -> arrayOf<ItemStack?>(vanillaItem, null, null, null, null)
                        else -> defaultReturnValue(method.returnType)
                    }
                } as BrewerInventory
            val standState =
                Proxy.newProxyInstance(
                    BrewingStand::class.java.classLoader,
                    arrayOf(BrewingStand::class.java),
                ) { _, method, _ ->
                    when (method.name) {
                        "getInventory" -> brewerInv
                        else -> defaultReturnValue(method.returnType)
                    }
                } as BrewingStand
            val world = createFakeWorld(pos.world)
            val block = createFakeBlock(world, pos.x, pos.y, pos.z, Material.BREWING_STAND, state = standState)

            val normalPlayer = FakePlayerHandle(playerId, world, sneaking = false)
            val normalEvent =
                PlayerInteractEvent(
                    normalPlayer.player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    block,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onPlayerInteract(normalEvent)
            assertTrue(normalEvent.isCancelled)
            assertEquals(0, normalPlayer.openedInventories)
            assertTrue(normalPlayer.messages.any { it.contains("通常の醸造台にアイテムが入っています") })

            val sneakingPlayer = FakePlayerHandle(playerId, world, sneaking = true)
            val sneakEvent =
                PlayerInteractEvent(
                    sneakingPlayer.player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    block,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onPlayerInteract(sneakEvent)
            assertTrue(sneakEvent.isCancelled)
            assertEquals(1, sneakingPlayer.openedInventories)
        }
    }

    private inner class FakePlayerHandle(
        private val uuid: UUID,
        private val world: World,
        private val permissions: Set<String> = emptySet(),
        private val sneaking: Boolean = false,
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
                    "getOpenInventory" -> currentOpenView(proxy as Player)
                    "closeInventory" -> recordCloseInventory()
                    "sendMessage" -> recordMessage(args?.firstOrNull())
                    "playSound" -> null
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "FakePlayer($uuid)"
                    else -> defaultReturnValue(method.returnType)
                }
            } as Player

        private fun currentOpenView(player: Player): InventoryView =
            createFakeInventoryView(player, currentTopInventory, createFakeInventory())

        private fun recordOpenInventory(inventory: Inventory?): Any? {
            openedInventories += 1
            if (inventory != null) {
                currentTopInventory = inventory
            }
            return null
        }

        private fun recordCloseInventory(): Any? {
            closedInventories += 1
            currentTopInventory = createFakeInventory()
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

    private fun createFakeServer(
        playersById: Map<UUID, Player> = emptyMap(),
        worldsByName: Map<String, World> = emptyMap(),
    ): Server = Proxy.newProxyInstance(
        Server::class.java.classLoader,
        arrayOf(Server::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getPlayer" -> (args?.firstOrNull() as? UUID)?.let { playersById[it] }
            "getWorld" -> (args?.firstOrNull() as? String)?.let { worldsByName[it] }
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

    private fun createFakeWorld(name: String, blockLookup: (Int, Int, Int) -> Block? = { _, _, _ -> null }): World =
        Proxy.newProxyInstance(
            World::class.java.classLoader,
            arrayOf(World::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "getName" -> name
                "getBlockAt" -> resolveBlockAt(args, blockLookup)
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakeWorld($name)"
                else -> defaultReturnValue(method.returnType)
            }
        } as World

    private fun resolveBlockAt(args: Array<out Any?>?, blockLookup: (Int, Int, Int) -> Block?): Block? {
        if (args == null || args.size != 3) return null
        return blockLookup(args[0] as Int, args[1] as Int, args[2] as Int)
    }

    private fun createFakeBlock(
        world: World,
        x: Int,
        y: Int,
        z: Int,
        type: Material,
        state: BlockState? = null,
    ): Block = Proxy.newProxyInstance(
        Block::class.java.classLoader,
        arrayOf(Block::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getWorld" -> world
            "getX" -> x
            "getY" -> y
            "getZ" -> z
            "getType" -> type
            "getState" -> state
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeBlock($type@$x,$y,$z)"
            else -> defaultReturnValue(method.returnType)
        }
    } as Block

    private fun createFakeInventory(holder: InventoryHolder? = null): Inventory = Proxy.newProxyInstance(
        Inventory::class.java.classLoader,
        arrayOf(Inventory::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getHolder" -> holder
            "getSize" -> 54
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeInventory"
            else -> defaultReturnValue(method.returnType)
        }
    } as Inventory

    private fun createFakeInventoryView(
        player: Player,
        topInventory: Inventory,
        bottomInventory: Inventory,
    ): InventoryView = Proxy.newProxyInstance(
        InventoryView::class.java.classLoader,
        arrayOf(InventoryView::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getTopInventory" -> topInventory
            "getBottomInventory" -> bottomInventory
            "getPlayer" -> player
            "getInventory" -> resolveViewInventory(args?.firstOrNull() as? Int ?: 0, topInventory, bottomInventory)
            "convertSlot" -> args?.firstOrNull() as? Int ?: 0
            "getSlotType" -> InventoryType.SlotType.CONTAINER
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeInventoryView"
            else -> defaultReturnValue(method.returnType)
        }
    } as InventoryView

    private fun resolveViewInventory(rawSlot: Int, topInventory: Inventory, bottomInventory: Inventory): Inventory =
        if (rawSlot < topInventory.size) topInventory else bottomInventory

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
