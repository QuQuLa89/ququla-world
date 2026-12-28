package com.ququla89.ququlaworld.meat

import com.ququla89.ququlaworld.meat.item.SmokedMeatItem
import com.ququla89.ququlaworld.meat.listener.SmokedMeatProtectionListener
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Server
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.Crafter
import org.bukkit.entity.Player
import org.bukkit.event.block.CrafterCraftEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryMoveItemEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.CraftingRecipe
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryView
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.lang.reflect.Proxy
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SmokedMeatProtectionListenerTest {
    @Test
    fun `onInventoryMoveItem cancels moving smoked meat into crafter via hopper`() {
        val smokedMeat = FakeItemStack()
        val vanillaMeat = FakeItemStack()
        val listener =
            SmokedMeatProtectionListener(
                smokedMeatItem = SmokedMeatItem(createFakePlugin()),
                isSmokedMeat = { it === smokedMeat },
                inventoryTypeNameOf = { it.toString() },
            )

        val hopper = createFakeInventory("HOPPER")
        val crafter = createFakeInventory("CRAFTER")
        val chest = createFakeInventory("CHEST")

        val smokedToCrafter = InventoryMoveItemEvent(hopper, smokedMeat, crafter, true)
        listener.onInventoryMoveItem(smokedToCrafter)
        assertTrue(smokedToCrafter.isCancelled)

        val vanillaToCrafter = InventoryMoveItemEvent(hopper, vanillaMeat, crafter, true)
        listener.onInventoryMoveItem(vanillaToCrafter)
        assertFalse(vanillaToCrafter.isCancelled)

        val smokedToChest = InventoryMoveItemEvent(hopper, smokedMeat, chest, true)
        listener.onInventoryMoveItem(smokedToChest)
        assertFalse(smokedToChest.isCancelled)
    }

    @Test
    fun `onInventoryClick cancels placing or shift-clicking smoked meat into crafter`() {
        val smokedMeat = FakeItemStack()
        val vanillaMeat = FakeItemStack()
        val listener =
            SmokedMeatProtectionListener(
                smokedMeatItem = SmokedMeatItem(createFakePlugin()),
                isSmokedMeat = { it === smokedMeat },
                inventoryTypeNameOf = { it.toString() },
            )

        val crafterInv = createFakeInventory("CRAFTER", size = 9)
        val playerHandle = FakePlayerHandle(UUID.randomUUID())

        val shiftClickSmoked =
            InventoryClickEvent(
                createFakeInventoryView(
                    topInventory = crafterInv,
                    player = playerHandle.player,
                    cursor = null,
                    currentByRawSlot = mapOf(10 to smokedMeat),
                ),
                InventoryType.SlotType.CONTAINER,
                10,
                ClickType.SHIFT_LEFT,
                InventoryAction.MOVE_TO_OTHER_INVENTORY,
            )
        listener.onInventoryClick(shiftClickSmoked)
        assertTrue(shiftClickSmoked.isCancelled)
        assertTrue(playerHandle.messages.isNotEmpty())

        val cursorPlaceSmoked =
            InventoryClickEvent(
                createFakeInventoryView(crafterInv, playerHandle.player, cursor = smokedMeat),
                InventoryType.SlotType.CONTAINER,
                0,
                ClickType.LEFT,
                InventoryAction.PLACE_ALL,
            )
        listener.onInventoryClick(cursorPlaceSmoked)
        assertTrue(cursorPlaceSmoked.isCancelled)

        val shiftClickVanilla =
            InventoryClickEvent(
                createFakeInventoryView(
                    topInventory = crafterInv,
                    player = playerHandle.player,
                    cursor = null,
                    currentByRawSlot = mapOf(10 to vanillaMeat),
                ),
                InventoryType.SlotType.CONTAINER,
                10,
                ClickType.SHIFT_LEFT,
                InventoryAction.MOVE_TO_OTHER_INVENTORY,
            )
        listener.onInventoryClick(shiftClickVanilla)
        assertFalse(shiftClickVanilla.isCancelled)
    }

    @Test
    fun `onInventoryDrag cancels dragging smoked meat into crafter`() {
        val smokedMeat = FakeItemStack()
        val vanillaMeat = FakeItemStack()
        val listener =
            SmokedMeatProtectionListener(
                smokedMeatItem = SmokedMeatItem(createFakePlugin()),
                isSmokedMeat = { it === smokedMeat },
                inventoryTypeNameOf = { it.toString() },
            )

        val crafterInv = createFakeInventory("CRAFTER", size = 9)
        val playerHandle = FakePlayerHandle(UUID.randomUUID())

        val dragSmoked =
            InventoryDragEvent(
                createFakeInventoryView(crafterInv, playerHandle.player),
                null,
                smokedMeat,
                false,
                mapOf(0 to smokedMeat),
            )
        listener.onInventoryDrag(dragSmoked)
        assertTrue(dragSmoked.isCancelled)
        assertTrue(playerHandle.messages.isNotEmpty())

        val dragVanilla =
            InventoryDragEvent(
                createFakeInventoryView(crafterInv, playerHandle.player),
                null,
                vanillaMeat,
                false,
                mapOf(0 to vanillaMeat),
            )
        listener.onInventoryDrag(dragVanilla)
        assertFalse(dragVanilla.isCancelled)
    }

    @Test
    fun `onCrafterCraft cancels when crafter inventory contains smoked meat`() {
        val smokedMeat = FakeItemStack()
        val vanillaMeat = FakeItemStack()
        val resultItem = FakeItemStack()
        val listener =
            SmokedMeatProtectionListener(
                smokedMeatItem = SmokedMeatItem(createFakePlugin()),
                isSmokedMeat = { it === smokedMeat },
                inventoryTypeNameOf = { it.toString() },
            )

        val world = createFakeWorld("world")
        val recipe = createFakeRecipe(resultItem)

        val crafterWithSmoked = createFakeCrafterBlock(world, arrayOf(null, smokedMeat, vanillaMeat))
        val smokedCraftEvent = CrafterCraftEvent(crafterWithSmoked, recipe, resultItem)
        listener.onCrafterCraft(smokedCraftEvent)
        assertTrue(smokedCraftEvent.isCancelled)

        val crafterVanillaOnly = createFakeCrafterBlock(world, arrayOf(null, vanillaMeat, null))
        val vanillaCraftEvent = CrafterCraftEvent(crafterVanillaOnly, recipe, resultItem)
        listener.onCrafterCraft(vanillaCraftEvent)
        assertFalse(vanillaCraftEvent.isCancelled)
    }

    private class FakeItemStack : ItemStack() {
        override fun getType(): Material = Material.COOKED_RABBIT

        override fun getAmount(): Int = 1

        override fun isEmpty(): Boolean = false

        override fun clone(): ItemStack = this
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
                "getName" -> "WorldMeat"
                "namespace" -> "worldmeat"
                "getServer" -> server
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakePlugin(WorldMeat)"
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

    private fun createFakeCrafterBlock(world: World, contents: Array<ItemStack?>): Block {
        val crafterInv = createFakeInventory("CRAFTER", size = contents.size, contents = contents)
        val crafterState =
            Proxy.newProxyInstance(
                Crafter::class.java.classLoader,
                arrayOf(Crafter::class.java),
            ) { proxy, method, args ->
                when (method.name) {
                    "getInventory" -> crafterInv
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "FakeCrafter"
                    else -> defaultReturnValue(method.returnType)
                }
            } as Crafter
        return Proxy.newProxyInstance(
            Block::class.java.classLoader,
            arrayOf(Block::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "getWorld" -> world
                "getType" -> Material.CRAFTER
                "getState" -> crafterState
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakeBlock(CRAFTER)"
                else -> defaultReturnValue(method.returnType)
            }
        } as Block
    }

    private fun createFakeRecipe(result: ItemStack): CraftingRecipe =
        object : CraftingRecipe(NamespacedKey("worldmeat", "test_recipe"), result) {}

    private fun createFakeInventory(
        typeName: String,
        size: Int = 9,
        contents: Array<ItemStack?> = arrayOfNulls(size),
    ): Inventory = Proxy.newProxyInstance(
        Inventory::class.java.classLoader,
        arrayOf(Inventory::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getSize" -> size
            "getContents" -> contents
            "getItem" -> contents.getOrNull(args!![0] as Int)
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> typeName
            else -> defaultReturnValue(method.returnType)
        }
    } as Inventory

    private fun createFakeInventoryView(
        topInventory: Inventory,
        player: Player,
        cursor: ItemStack? = null,
        currentByRawSlot: Map<Int, ItemStack?> = emptyMap(),
    ): InventoryView = Proxy.newProxyInstance(
        InventoryView::class.java.classLoader,
        arrayOf(InventoryView::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "getTopInventory" -> topInventory
            "getPlayer" -> player
            "getCursor" -> cursor
            "getItem" -> currentByRawSlot[args!![0] as Int]
            "convertSlot" -> args!![0] as Int
            "getInventory" -> topInventory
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
