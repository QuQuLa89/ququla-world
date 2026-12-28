package com.ququla89.ququlaworld.mdch

import com.ququla89.ququlaworld.mdch.config.WorldMdchConfig
import com.ququla89.ququlaworld.mdch.listener.CropActionListener
import com.ququla89.ququlaworld.mdch.service.BlockPos
import com.ququla89.ququlaworld.mdch.service.WorldMdchService
import com.ququla89.ququlaworld.mdch.storage.MdchDatabase
import io.papermc.paper.persistence.PersistentDataContainerView
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.BlockState
import org.bukkit.block.data.Ageable
import org.bukkit.block.data.BlockData
import org.bukkit.entity.Player
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import org.junit.jupiter.api.io.TempDir
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CropPlantAndBoneMealTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `bulk plant plants across farmland consuming main hand then storage and skips cancelled events`() {
        val playerId = UUID.randomUUID()
        val blocks = linkedMapOf<BlockPos, FakeBlockState>()
        val world = fakeWorld(blocks)

        val originSoil = BlockPos(0, 63, 0)
        val nearSoil = BlockPos(1, 63, 0)
        val cancelledSoil = BlockPos(2, 63, 0)
        val farSoil = BlockPos(10, 63, 0) // out of radius 5

        for (soil in listOf(originSoil, nearSoil, cancelledSoil, farSoil)) {
            blocks[soil] = FakeBlockState(Material.FARMLAND)
            blocks[BlockPos(soil.x, soil.y + 1, soil.z)] = FakeBlockState(Material.AIR)
        }

        val inv = FakeInventoryState(
            mainHand = FakeItemStack(Material.WHEAT_SEEDS, 1),
            storage = mutableListOf(FakeItemStack(Material.WHEAT_SEEDS, 2)),
        )
        val player = fakePlayer(playerId, inv)
        var soundCount = 0

        MdchDatabase(tempDir.resolve("plant.db").toFile()).use { db ->
            val service = WorldMdchService(db, WorldMdchConfig.defaults())
            val listener =
                CropActionListener(
                    service = service,
                    playPlantSound = { _, _, _ -> soundCount++ },
                    callBlockPlaceEvent = { placeEvent ->
                        if (placeEvent.block.x == cancelledSoil.x) {
                            placeEvent.isCancelled = true
                        }
                    },
                )

            val event = interactEvent(player, fakeBlock(world, originSoil, blocks.getValue(originSoil)))
            listener.onInteract(event)

            assertTrue(event.isCancelled)
            assertEquals(1, soundCount)
            assertEquals(Material.WHEAT, blocks.getValue(BlockPos(0, 64, 0)).type)
            assertEquals(Material.WHEAT, blocks.getValue(BlockPos(1, 64, 0)).type)
            assertEquals(Material.AIR, blocks.getValue(BlockPos(2, 64, 0)).type)
            assertEquals(Material.AIR, blocks.getValue(BlockPos(10, 64, 0)).type)
            assertEquals(0, inv.mainHand?.amount ?: 0)
            assertEquals(1, inv.storage[0]?.amount ?: 0)
        }
    }

    @Test
    fun `bulk plant stops when seeds run out and ignores PDC items`() {
        val playerId = UUID.randomUUID()
        val blocks = linkedMapOf<BlockPos, FakeBlockState>()
        val world = fakeWorld(blocks)

        val originSoil = BlockPos(0, 63, 0)
        val nearSoil = BlockPos(1, 63, 0)
        val farSoil = BlockPos(2, 63, 0)
        for (soil in listOf(originSoil, nearSoil, farSoil)) {
            blocks[soil] = FakeBlockState(Material.FARMLAND)
            blocks[BlockPos(soil.x, soil.y + 1, soil.z)] = FakeBlockState(Material.AIR)
        }

        val inv = FakeInventoryState(
            mainHand = FakeItemStack(Material.CARROT, 1),
            storage = mutableListOf(FakeItemStack(Material.CARROT, 5, hasPdc = true)),
        )
        val player = fakePlayer(playerId, inv)

        MdchDatabase(tempDir.resolve("plant-pdc.db").toFile()).use { db ->
            val service = WorldMdchService(db, WorldMdchConfig.defaults())
            val listener =
                CropActionListener(
                    service = service,
                    playPlantSound = { _, _, _ -> },
                    callBlockPlaceEvent = {},
                )

            val event = interactEvent(player, fakeBlock(world, originSoil, blocks.getValue(originSoil)))
            listener.onInteract(event)

            assertTrue(event.isCancelled)
            assertEquals(Material.CARROTS, blocks.getValue(BlockPos(0, 64, 0)).type)
            assertEquals(Material.AIR, blocks.getValue(BlockPos(1, 64, 0)).type)
            assertEquals(Material.AIR, blocks.getValue(BlockPos(2, 64, 0)).type)
            // PDC stack must remain untouched
            assertEquals(5, inv.storage[0]?.amount)
        }
    }

    @Test
    fun `nether wart plants only on soul sand and not on farmland`() {
        val playerId = UUID.randomUUID()
        val blocks = linkedMapOf<BlockPos, FakeBlockState>()
        val world = fakeWorld(blocks)

        val farmland = BlockPos(0, 63, 0)
        val soulSand = BlockPos(3, 63, 0)
        blocks[farmland] = FakeBlockState(Material.FARMLAND)
        blocks[BlockPos(0, 64, 0)] = FakeBlockState(Material.AIR)
        blocks[soulSand] = FakeBlockState(Material.SOUL_SAND)
        blocks[BlockPos(3, 64, 0)] = FakeBlockState(Material.AIR)

        val inv = FakeInventoryState(mainHand = FakeItemStack(Material.NETHER_WART, 2))
        val player = fakePlayer(playerId, inv)

        MdchDatabase(tempDir.resolve("wart-plant.db").toFile()).use { db ->
            val service = WorldMdchService(db, WorldMdchConfig.defaults())
            val listener =
                CropActionListener(
                    service = service,
                    playPlantSound = { _, _, _ -> },
                    callBlockPlaceEvent = {},
                )

            val onFarmland = interactEvent(player, fakeBlock(world, farmland, blocks.getValue(farmland)))
            listener.onInteract(onFarmland)
            assertFalse(onFarmland.isCancelled)
            assertEquals(Material.AIR, blocks.getValue(BlockPos(0, 64, 0)).type)
            assertEquals(Material.AIR, blocks.getValue(BlockPos(3, 64, 0)).type)

            val onSoulSand = interactEvent(player, fakeBlock(world, soulSand, blocks.getValue(soulSand)))
            listener.onInteract(onSoulSand)
            assertTrue(onSoulSand.isCancelled)
            assertEquals(Material.NETHER_WART, blocks.getValue(BlockPos(3, 64, 0)).type)
            assertEquals(Material.AIR, blocks.getValue(BlockPos(0, 64, 0)).type)
        }
    }

    @Test
    fun `bulk bone meal grows immature crops to max age consuming main hand then storage`() {
        val playerId = UUID.randomUUID()
        val blocks = linkedMapOf<BlockPos, FakeBlockState>()
        val world = fakeWorld(blocks)

        val crop1 = BlockPos(0, 64, 0)
        val crop2 = BlockPos(1, 64, 0)
        val wart = BlockPos(2, 64, 0)
        blocks[crop1] = FakeBlockState(Material.WHEAT, age = 5, maxAge = 7)
        blocks[crop2] = FakeBlockState(Material.CARROTS, age = 6, maxAge = 7)
        blocks[wart] = FakeBlockState(Material.NETHER_WART, age = 1, maxAge = 3)

        val inv = FakeInventoryState(
            mainHand = FakeItemStack(Material.BONE_MEAL, 2),
            storage = mutableListOf(FakeItemStack(Material.BONE_MEAL, 5)),
        )
        val player = fakePlayer(playerId, inv)
        var soundCount = 0

        MdchDatabase(tempDir.resolve("bonemeal.db").toFile()).use { db ->
            val service = WorldMdchService(db, WorldMdchConfig.defaults())
            val listener =
                CropActionListener(
                    service = service,
                    playBoneMealSound = { _, _ -> soundCount++ },
                    applyBoneMeal = { block ->
                        val pos = BlockPos(block.x, block.y, block.z)
                        val state = blocks.getValue(pos)
                        if (state.age < state.maxAge) {
                            state.age++
                            true
                        } else {
                            false
                        }
                    },
                )

            val event = interactEvent(player, fakeBlock(world, crop1, blocks.getValue(crop1)))
            listener.onInteract(event)

            assertTrue(event.isCancelled)
            assertEquals(1, soundCount)
            assertEquals(7, blocks.getValue(crop1).age)
            assertEquals(7, blocks.getValue(crop2).age)
            assertEquals(1, blocks.getValue(wart).age)
            // Total bone meal consumed: (7-5) + (7-6) = 3 (2 from main hand, 1 from storage)
            assertEquals(0, inv.mainHand?.amount ?: 0)
            assertEquals(4, inv.storage[0]?.amount ?: 0)
        }
    }

    @Test
    fun `bulk bone meal stops when out of bone meal, skips failed applies, and ignores nether wart`() {
        val playerId = UUID.randomUUID()
        val blocks = linkedMapOf<BlockPos, FakeBlockState>()
        val world = fakeWorld(blocks)

        val crop1 = BlockPos(0, 64, 0)
        val failCrop = BlockPos(1, 64, 0)
        val crop2 = BlockPos(2, 64, 0)
        val wart = BlockPos(3, 64, 0)
        blocks[crop1] = FakeBlockState(Material.WHEAT, age = 5, maxAge = 7)
        blocks[failCrop] = FakeBlockState(Material.WHEAT, age = 0, maxAge = 7)
        blocks[crop2] = FakeBlockState(Material.WHEAT, age = 6, maxAge = 7)
        blocks[wart] = FakeBlockState(Material.NETHER_WART, age = 1, maxAge = 3)

        val inv = FakeInventoryState(mainHand = FakeItemStack(Material.BONE_MEAL, 2))
        val player = fakePlayer(playerId, inv)

        MdchDatabase(tempDir.resolve("bonemeal-edge.db").toFile()).use { db ->
            val service = WorldMdchService(db, WorldMdchConfig.defaults())
            val listener =
                CropActionListener(
                    service = service,
                    playBoneMealSound = { _, _ -> },
                    applyBoneMeal = { block ->
                        val pos = BlockPos(block.x, block.y, block.z)
                        if (pos == failCrop) {
                            false
                        } else {
                            val state = blocks.getValue(pos)
                            state.age++
                            true
                        }
                    },
                )

            // Clicking nether wart does nothing
            val wartEvent = interactEvent(player, fakeBlock(world, wart, blocks.getValue(wart)))
            listener.onInteract(wartEvent)
            assertFalse(wartEvent.isCancelled)
            assertEquals(2, inv.mainHand?.amount ?: 0)

            val event = interactEvent(player, fakeBlock(world, crop1, blocks.getValue(crop1)))
            listener.onInteract(event)
            assertTrue(event.isCancelled)
            assertEquals(7, blocks.getValue(crop1).age)
            assertEquals(0, blocks.getValue(failCrop).age)
            assertEquals(6, blocks.getValue(crop2).age)
            assertEquals(0, inv.mainHand?.amount ?: 0)
        }
    }

    @Test
    fun `clicking mature crop while holding bone meal still harvests instead of bone mealing`() {
        val playerId = UUID.randomUUID()
        val blocks = linkedMapOf<BlockPos, FakeBlockState>()
        val world = fakeWorld(blocks)

        val matureCrop = BlockPos(0, 64, 0)
        blocks[matureCrop] =
            FakeBlockState(
                Material.WHEAT,
                age = 7,
                maxAge = 7,
                drops = listOf(FakeItemStack(Material.WHEAT_SEEDS, 1)),
            )

        val inv = FakeInventoryState(mainHand = FakeItemStack(Material.BONE_MEAL, 3))
        val player = fakePlayer(playerId, inv)
        var boneMealCalls = 0
        var harvestSoundCalls = 0

        MdchDatabase(tempDir.resolve("harvest-priority.db").toFile()).use { db ->
            val service = WorldMdchService(db, WorldMdchConfig.defaults())
            val listener =
                CropActionListener(
                    service = service,
                    playHarvestSound = { _, _ -> harvestSoundCalls++ },
                    callBlockBreakEvent = {},
                    applyBoneMeal = {
                        boneMealCalls++
                        true
                    },
                )

            val event = interactEvent(player, fakeBlock(world, matureCrop, blocks.getValue(matureCrop)))
            listener.onInteract(event)

            assertTrue(event.isCancelled)
            assertEquals(0, boneMealCalls)
            assertEquals(1, harvestSoundCalls)
            assertEquals(0, blocks.getValue(matureCrop).age)
            assertEquals(3, inv.mainHand?.amount)
            assertEquals(1L, service.getStats(playerId).cropsHarvested)
        }
    }

    private fun interactEvent(player: Player, block: Block): PlayerInteractEvent = PlayerInteractEvent(
        player,
        Action.RIGHT_CLICK_BLOCK,
        null,
        block,
        BlockFace.UP,
        EquipmentSlot.HAND,
    )

    private data class FakeBlockState(
        var type: Material,
        var age: Int = 0,
        val maxAge: Int = 0,
        val drops: List<ItemStack> = emptyList(),
    )

    private data class FakeInventoryState(
        var mainHand: FakeItemStack? = null,
        val storage: MutableList<FakeItemStack?> = mutableListOf(),
    )

    private class FakeItemStack(
        private val material: Material,
        private var stackAmount: Int,
        private val hasPdc: Boolean = false,
    ) : ItemStack() {
        private val pdcView =
            Proxy.newProxyInstance(
                PersistentDataContainerView::class.java.classLoader,
                arrayOf(PersistentDataContainerView::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "isEmpty" -> !hasPdc
                    else -> null
                }
            } as PersistentDataContainerView

        override fun getType(): Material = material

        override fun getAmount(): Int = stackAmount

        override fun setAmount(amount: Int) {
            stackAmount = amount
        }

        override fun getPersistentDataContainer(): PersistentDataContainerView = pdcView

        override fun clone(): ItemStack = FakeItemStack(material, stackAmount, hasPdc)
    }

    private fun fakeWorld(blocks: Map<BlockPos, FakeBlockState>): World {
        val airState = FakeBlockState(Material.AIR)
        lateinit var world: World
        world =
            Proxy.newProxyInstance(
                World::class.java.classLoader,
                arrayOf(World::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "getName" -> "world"

                    "getFullTime" -> 100L

                    "getBlockAt" -> {
                        val pos = BlockPos(args!![0] as Int, args[1] as Int, args[2] as Int)
                        fakeBlock(world, pos, blocks[pos] ?: airState)
                    }

                    "playSound", "dropItemNaturally" -> null

                    "hashCode" -> 1

                    "equals" -> false

                    "toString" -> "FakeWorld"

                    else -> null
                }
            } as World
        return world
    }

    private fun fakeBlock(world: World, pos: BlockPos, state: FakeBlockState): Block {
        val blockStateProxy =
            Proxy.newProxyInstance(
                BlockState::class.java.classLoader,
                arrayOf(BlockState::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getType" -> state.type
                    "hashCode" -> pos.hashCode()
                    "equals" -> false
                    "toString" -> "FakeBlockState($pos)"
                    else -> null
                }
            } as BlockState

        val blockData: BlockData =
            if (state.maxAge > 0) {
                fakeAgeable(state)
            } else {
                Proxy.newProxyInstance(
                    BlockData::class.java.classLoader,
                    arrayOf(BlockData::class.java),
                ) { _, method, _ ->
                    when (method.name) {
                        "getMaterial" -> state.type
                        "hashCode" -> state.type.hashCode()
                        "equals" -> false
                        "toString" -> "FakeBlockData(${state.type})"
                        else -> null
                    }
                } as BlockData
            }

        return Proxy.newProxyInstance(
            Block::class.java.classLoader,
            arrayOf(Block::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getWorld" -> world

                "getX" -> pos.x

                "getY" -> pos.y

                "getZ" -> pos.z

                "getLocation" -> Location(world, pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble())

                "getType" -> state.type

                "setType" -> {
                    state.type = args!![0] as Material
                    null
                }

                "getState" -> blockStateProxy

                "getBlockData" -> blockData

                "setBlockData" -> null

                "getDrops" -> state.drops

                "hashCode" -> pos.hashCode()

                "equals" -> false

                "toString" -> "FakeBlock($pos, ${state.type})"

                else -> null
            }
        } as Block
    }

    private fun fakeAgeable(state: FakeBlockState): Ageable = Proxy.newProxyInstance(
        Ageable::class.java.classLoader,
        arrayOf(Ageable::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getAge" -> state.age

            "setAge" -> {
                state.age = args!![0] as Int
                null
            }

            "getMaximumAge" -> state.maxAge

            "getMaterial" -> state.type

            "hashCode" -> state.age

            "equals" -> false

            "toString" -> "FakeAgeable(age=${state.age})"

            else -> null
        }
    } as Ageable

    private fun fakePlayer(playerId: UUID, inv: FakeInventoryState): Player {
        val air = FakeItemStack(Material.AIR, 0)
        val inventory =
            Proxy.newProxyInstance(
                PlayerInventory::class.java.classLoader,
                arrayOf(PlayerInventory::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "getItemInMainHand" -> inv.mainHand ?: air

                    "setItemInMainHand" -> {
                        inv.mainHand = args!![0] as? FakeItemStack
                        null
                    }

                    "getStorageContents" -> inv.storage.toTypedArray()

                    "setItem" -> {
                        val slot = args!![0] as Int
                        if (slot in inv.storage.indices) {
                            inv.storage[slot] = args[1] as? FakeItemStack
                        }
                        null
                    }

                    "hashCode" -> 0

                    "equals" -> false

                    "toString" -> "FakePlayerInventory"

                    else -> null
                }
            } as PlayerInventory
        return Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getUniqueId" -> playerId
                "getGameMode" -> GameMode.SURVIVAL
                "isSneaking" -> true
                "getInventory" -> inventory
                "sendActionBar" -> null
                "hashCode" -> playerId.hashCode()
                "equals" -> false
                "toString" -> "FakePlayer($playerId)"
                else -> null
            }
        } as Player
    }
}
