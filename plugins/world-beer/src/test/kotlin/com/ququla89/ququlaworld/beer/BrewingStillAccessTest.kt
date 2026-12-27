package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.config.WorldBeerConfig
import com.ququla89.ququlaworld.beer.gui.BeerCollectionGui
import com.ququla89.ququlaworld.beer.gui.StillGui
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
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.Player
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Inventory
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.io.TempDir
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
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

    private inner class FakePlayerHandle(
        private val uuid: UUID,
        private val world: World,
        private val permissions: Set<String> = emptySet(),
        private val sneaking: Boolean = false,
    ) {
        var openedInventories: Int = 0
            private set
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
                    "openInventory" -> recordOpenInventory()
                    "sendMessage" -> recordMessage(args?.firstOrNull())
                    "playSound" -> null
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "FakePlayer($uuid)"
                    else -> defaultReturnValue(method.returnType)
                }
            } as Player

        private fun recordOpenInventory(): Any? {
            openedInventories += 1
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

    private fun createFakeServer(): Server = Proxy.newProxyInstance(
        Server::class.java.classLoader,
        arrayOf(Server::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getPlayer" -> null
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

    private fun createFakeInventory(): Inventory = Proxy.newProxyInstance(
        Inventory::class.java.classLoader,
        arrayOf(Inventory::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeInventory"
            else -> defaultReturnValue(method.returnType)
        }
    } as Inventory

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
