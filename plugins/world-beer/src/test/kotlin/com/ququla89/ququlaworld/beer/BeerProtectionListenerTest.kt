package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.item.CraftedBeerItem
import com.ququla89.ququlaworld.beer.listener.BeerProtectionListener
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.Server
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.entity.Player
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockDispenseEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerItemConsumeEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import org.bukkit.util.Vector
import java.lang.reflect.Proxy
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BeerProtectionListenerTest {
    @Test
    fun `onInteractBlock cancels crafted beer right-click on dirt family cauldrons and composter`() {
        val beerStack = FakeItemStack()
        val vanillaStack = FakeItemStack()
        val listener =
            BeerProtectionListener(
                craftedBeerItem = CraftedBeerItem(createFakePlugin()),
                isCraftedBeer = { it === beerStack },
            )
        val world = createFakeWorld("world")
        val protectedMaterials =
            listOf(
                Material.COMPOSTER,
                Material.DIRT,
                Material.COARSE_DIRT,
                Material.ROOTED_DIRT,
                Material.CAULDRON,
                Material.WATER_CAULDRON,
            )

        for (material in protectedMaterials) {
            val playerHandle = FakePlayerHandle(UUID.randomUUID())
            val block = createFakeBlock(world, material)
            val beerEvent =
                PlayerInteractEvent(
                    playerHandle.player,
                    Action.RIGHT_CLICK_BLOCK,
                    beerStack,
                    block,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onInteractBlock(beerEvent)
            assertTrue(beerEvent.isCancelled, "Expected crafted beer right-click on $material to be cancelled")
            assertTrue(playerHandle.messages.isNotEmpty())

            val vanillaEvent =
                PlayerInteractEvent(
                    playerHandle.player,
                    Action.RIGHT_CLICK_BLOCK,
                    vanillaStack,
                    block,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onInteractBlock(vanillaEvent)
            assertFalse(vanillaEvent.isCancelled, "Expected vanilla item right-click on $material not to be cancelled")
        }

        val playerHandle = FakePlayerHandle(UUID.randomUUID())
        val stoneEvent =
            PlayerInteractEvent(
                playerHandle.player,
                Action.RIGHT_CLICK_BLOCK,
                beerStack,
                createFakeBlock(world, Material.STONE),
                BlockFace.UP,
                EquipmentSlot.HAND,
            )
        listener.onInteractBlock(stoneEvent)
        assertFalse(stoneEvent.isCancelled)
    }

    @Test
    fun `onBlockDispense cancels crafted beer dispense but allows vanilla items`() {
        val beerStack = FakeItemStack()
        val vanillaStack = FakeItemStack()
        val listener =
            BeerProtectionListener(
                craftedBeerItem = CraftedBeerItem(createFakePlugin()),
                isCraftedBeer = { it === beerStack },
            )
        val dispenser = createFakeBlock(createFakeWorld("world"), Material.DISPENSER)

        val beerDispense = BlockDispenseEvent(dispenser, beerStack, Vector(0.0, 0.0, 0.0))
        listener.onBlockDispense(beerDispense)
        assertTrue(beerDispense.isCancelled)

        val vanillaDispense = BlockDispenseEvent(dispenser, vanillaStack, Vector(0.0, 0.0, 0.0))
        listener.onBlockDispense(vanillaDispense)
        assertFalse(vanillaDispense.isCancelled)
    }

    @Test
    fun `onBrew cancels brewing when crafted beer is in lower bottle slots`() {
        val beerStack = FakeItemStack()
        val vanillaStack = FakeItemStack()
        val listener =
            BeerProtectionListener(
                craftedBeerItem = CraftedBeerItem(createFakePlugin()),
                isCraftedBeer = { it === beerStack },
            )
        val block = createFakeBlock(createFakeWorld("world"), Material.BREWING_STAND)
        val brewerInv =
            Proxy.newProxyInstance(
                org.bukkit.inventory.BrewerInventory::class.java.classLoader,
                arrayOf(org.bukkit.inventory.BrewerInventory::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "getIngredient" -> vanillaStack
                    "getItem" -> if (args?.firstOrNull() == 1) beerStack else vanillaStack
                    else -> defaultReturnValue(method.returnType)
                }
            } as org.bukkit.inventory.BrewerInventory
        val results = mutableListOf<ItemStack>(vanillaStack, vanillaStack, vanillaStack)
        val event = org.bukkit.event.inventory.BrewEvent(block, brewerInv, results, 1)
        listener.onBrew(event)
        assertTrue(event.isCancelled)
    }

    @Test
    fun `onConsume cancels off-hand crafted beer even while sneaking`() {
        val beerStack = FakeItemStack()
        val listener =
            BeerProtectionListener(
                craftedBeerItem = CraftedBeerItem(createFakePlugin()),
                isCraftedBeer = { it === beerStack },
            )
        val playerHandle = FakePlayerHandle(UUID.randomUUID(), sneaking = true)

        val offHandEvent = PlayerItemConsumeEvent(playerHandle.player, beerStack, EquipmentSlot.OFF_HAND)
        listener.onConsume(offHandEvent)
        assertTrue(offHandEvent.isCancelled)
        assertTrue(playerHandle.messages.any { it.contains("オフハンド") })

        val mainHandEvent = PlayerItemConsumeEvent(playerHandle.player, beerStack, EquipmentSlot.HAND)
        listener.onConsume(mainHandEvent)
        assertFalse(mainHandEvent.isCancelled)
    }

    private class FakeItemStack : ItemStack() {
        override fun clone(): ItemStack = this
    }

    private inner class FakePlayerHandle(private val uuid: UUID, private val sneaking: Boolean = false) {
        val messages: MutableList<String> = mutableListOf()

        val player: Player =
            Proxy.newProxyInstance(
                Player::class.java.classLoader,
                arrayOf(Player::class.java),
            ) { proxy, method, args ->
                when (method.name) {
                    "getUniqueId" -> uuid
                    "isSneaking" -> sneaking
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
                "getName" -> "WorldBeer"
                "namespace" -> "worldbeer"
                "getServer" -> server
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakePlugin(WorldBeer)"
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
