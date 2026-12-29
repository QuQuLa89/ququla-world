package com.ququla89.ququlaworld.seed

import com.ququla89.ququlaworld.seed.item.CraftedSeedItem
import com.ququla89.ququlaworld.seed.listener.SeedProtectionListener
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.Server
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.entity.Player
import org.bukkit.event.block.Action
import org.bukkit.event.inventory.InventoryMoveItemEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.lang.reflect.Proxy
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SeedProtectionListenerTest {
    @Test
    fun `onInventoryMoveItem cancels moving crafted seed into composter via hopper`() {
        val craftedSeed = FakeItemStack()
        val vanillaSeed = FakeItemStack()
        val listener =
            SeedProtectionListener(
                craftedSeedItem = CraftedSeedItem(createFakePlugin()),
                isCraftedSeed = { it === craftedSeed },
                inventoryTypeNameOf = { it.toString() },
            )

        val hopper = createFakeInventory("HOPPER")
        val composter = createFakeInventory("COMPOSTER")
        val chest = createFakeInventory("CHEST")

        val craftedToComposter = InventoryMoveItemEvent(hopper, craftedSeed, composter, true)
        listener.onInventoryMoveItem(craftedToComposter)
        assertTrue(craftedToComposter.isCancelled)

        val vanillaToComposter = InventoryMoveItemEvent(hopper, vanillaSeed, composter, true)
        listener.onInventoryMoveItem(vanillaToComposter)
        assertFalse(vanillaToComposter.isCancelled)

        val craftedToChest = InventoryMoveItemEvent(hopper, craftedSeed, chest, true)
        listener.onInventoryMoveItem(craftedToChest)
        assertFalse(craftedToChest.isCancelled)
    }

    @Test
    fun `onInteractBlock cancels right-clicking composter with crafted seed`() {
        val craftedSeed = FakeItemStack()
        val vanillaSeed = FakeItemStack()
        val listener =
            SeedProtectionListener(
                craftedSeedItem = CraftedSeedItem(createFakePlugin()),
                isCraftedSeed = { it === craftedSeed },
            )
        val world = createFakeWorld("world")
        val composter = createFakeBlock(world, Material.COMPOSTER)
        val playerHandle = FakePlayerHandle(UUID.randomUUID())

        val craftedEvent =
            PlayerInteractEvent(
                playerHandle.player,
                Action.RIGHT_CLICK_BLOCK,
                craftedSeed,
                composter,
                BlockFace.UP,
                EquipmentSlot.HAND,
            )
        listener.onInteractBlock(craftedEvent)
        assertTrue(craftedEvent.isCancelled)
        assertTrue(playerHandle.messages.isNotEmpty())

        val vanillaEvent =
            PlayerInteractEvent(
                playerHandle.player,
                Action.RIGHT_CLICK_BLOCK,
                vanillaSeed,
                composter,
                BlockFace.UP,
                EquipmentSlot.HAND,
            )
        listener.onInteractBlock(vanillaEvent)
        assertFalse(vanillaEvent.isCancelled)
    }

    private class FakeItemStack : ItemStack() {
        override fun clone(): ItemStack = this

        override fun hasItemMeta(): Boolean = false

        override fun getItemMeta(): org.bukkit.inventory.meta.ItemMeta? = null
    }

    private inner class FakePlayerHandle(private val uuid: UUID) {
        val messages: MutableList<String> = mutableListOf()

        val player: Player =
            Proxy.newProxyInstance(
                Player::class.java.classLoader,
                arrayOf(Player::class.java),
            ) { proxy, method, args ->
                when (method.name) {
                    "getUniqueId" -> uuid
                    "sendMessage" -> recordMessage(args?.firstOrNull())
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "FakePlayer($uuid)"
                    else -> defaultReturnValue(method.returnType)
                }
            } as Player

        private fun recordMessage(arg: Any?): Any? {
            val component = arg as? Component
            if (component != null) {
                messages.add(PlainTextComponentSerializer.plainText().serialize(component))
            }
            return null
        }
    }

    private fun createFakePlugin(): Plugin {
        val server =
            Proxy.newProxyInstance(
                Server::class.java.classLoader,
                arrayOf(Server::class.java),
            ) { proxy, method, args ->
                when (method.name) {
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "FakeServer"
                    else -> defaultReturnValue(method.returnType)
                }
            } as Server
        return Proxy.newProxyInstance(
            Plugin::class.java.classLoader,
            arrayOf(Plugin::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "getName" -> "WorldSeed"
                "namespace" -> "worldseed"
                "getServer" -> server
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakePlugin(WorldSeed)"
                else -> defaultReturnValue(method.returnType)
            }
        } as Plugin
    }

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

    private fun createFakeBlock(world: World, type: Material): Block = Proxy.newProxyInstance(
        Block::class.java.classLoader,
        arrayOf(Block::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getWorld" -> world
            "getType" -> type
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "FakeBlock($type)"
            else -> defaultReturnValue(method.returnType)
        }
    } as Block

    private fun createFakeInventory(typeName: String): Inventory = Proxy.newProxyInstance(
        Inventory::class.java.classLoader,
        arrayOf(Inventory::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> typeName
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
