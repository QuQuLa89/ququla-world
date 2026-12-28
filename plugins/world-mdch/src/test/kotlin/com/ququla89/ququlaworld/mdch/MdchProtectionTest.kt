package com.ququla89.ququlaworld.mdch

import com.ququla89.ququlaworld.mdch.config.WorldMdchConfig
import com.ququla89.ququlaworld.mdch.listener.CropActionListener
import com.ququla89.ququlaworld.mdch.listener.VeinBreakListener
import com.ququla89.ququlaworld.mdch.service.BlockPos
import com.ququla89.ququlaworld.mdch.service.WorldMdchService
import com.ququla89.ququlaworld.mdch.storage.MdchDatabase
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.data.Ageable
import org.bukkit.block.data.BlockData
import org.bukkit.block.data.type.Leaves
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

class MdchProtectionTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `crop harvest skips blocks when BlockBreakEvent is cancelled and guards against self-recursion`() {
        val playerId = UUID.randomUUID()
        val allowedPos = BlockPos(0, 64, 0)
        val protectedPos = BlockPos(1, 64, 0)

        MdchDatabase(tempDir.resolve("mdch-crop-protect.db").toFile()).use { db ->
            val service = WorldMdchService(db, WorldMdchConfig.defaults())
            val blocks = linkedMapOf<BlockPos, FakeBlockState>()
            val world = fakeWorld(blocks)

            blocks[allowedPos] =
                FakeBlockState(
                    Material.WHEAT,
                    age = 7,
                    maxAge = 7,
                    drops = listOf(FakeItemStack(Material.WHEAT_SEEDS, 1)),
                )
            blocks[protectedPos] =
                FakeBlockState(
                    Material.WHEAT,
                    age = 7,
                    maxAge = 7,
                    drops = listOf(FakeItemStack(Material.WHEAT_SEEDS, 1)),
                )

            val player = fakePlayer(playerId)
            val clickedBlock = fakeBlock(world, allowedPos, blocks.getValue(allowedPos))
            val firedPositions = mutableListOf<BlockPos>()
            lateinit var listener: CropActionListener

            listener =
                CropActionListener(
                    service = service,
                    playHarvestSound = { _, _ -> },
                    callBlockBreakEvent = { breakEvent ->
                        val pos = BlockPos(breakEvent.block.x, breakEvent.block.y, breakEvent.block.z)
                        firedPositions.add(pos)
                        // Simulate a re-entrant interact call from inside BlockBreakEvent
                        val reentrant =
                            PlayerInteractEvent(
                                player,
                                Action.RIGHT_CLICK_BLOCK,
                                null,
                                clickedBlock,
                                BlockFace.UP,
                                EquipmentSlot.HAND,
                            )
                        listener.onInteract(reentrant)
                        if (pos == protectedPos) {
                            breakEvent.isCancelled = true
                        }
                    },
                )

            val interactEvent =
                PlayerInteractEvent(
                    player,
                    Action.RIGHT_CLICK_BLOCK,
                    null,
                    clickedBlock,
                    BlockFace.UP,
                    EquipmentSlot.HAND,
                )
            listener.onInteract(interactEvent)

            assertEquals(setOf(allowedPos, protectedPos), firedPositions.toSet())
            assertEquals(2, firedPositions.size)
            assertEquals(0, blocks.getValue(allowedPos).age)
            assertEquals(7, blocks.getValue(protectedPos).age)
            assertEquals(Material.WHEAT, blocks.getValue(protectedPos).type)
            assertEquals(1L, service.getStats(playerId).cropsHarvested)
        }
    }

    @Test
    fun `breakSurroundingFoliage skips cancelled leaves and prevents BlockBreakEvent self-recursion`() {
        val playerId = UUID.randomUUID()
        val logPos = BlockPos(0, 64, 0)
        val allowedLeaf = BlockPos(1, 64, 0)
        val protectedLeaf = BlockPos(-1, 64, 0)

        MdchDatabase(tempDir.resolve("mdch-leaves-protect.db").toFile()).use { db ->
            val config = WorldMdchConfig.defaults()
            val service = WorldMdchService(db, config)
            val blocks = linkedMapOf<BlockPos, FakeBlockState>()
            val world = fakeWorld(blocks)

            blocks[logPos] = FakeBlockState(Material.OAK_LOG)
            blocks[allowedLeaf] = FakeBlockState(Material.OAK_LEAVES, persistent = false)
            blocks[protectedLeaf] = FakeBlockState(Material.OAK_LEAVES, persistent = false)

            val player = fakePlayer(playerId)
            val firedPositions = mutableListOf<BlockPos>()
            lateinit var listener: VeinBreakListener

            listener =
                VeinBreakListener(service) { breakEvent ->
                    val pos = BlockPos(breakEvent.block.x, breakEvent.block.y, breakEvent.block.z)
                    firedPositions.add(pos)
                    // Simulate Bukkit dispatching BlockBreakEvent back to VeinBreakListener
                    listener.onBlockBreak(breakEvent)
                    if (pos == protectedLeaf) {
                        breakEvent.isCancelled = true
                    }
                }

            val (brokenCount, label) =
                listener.breakSurroundingFoliage(
                    player = player,
                    world = world,
                    originLog = Material.OAK_LOG,
                    allLogPositions = listOf(logPos),
                    config = config,
                )

            assertEquals("自然葉", label)
            assertEquals(1, brokenCount)
            assertEquals(setOf(allowedLeaf, protectedLeaf), firedPositions.toSet())
            assertEquals(2, firedPositions.size)
            assertEquals(1, blocks.getValue(allowedLeaf).breakNaturallyCalls)
            assertEquals(0, blocks.getValue(protectedLeaf).breakNaturallyCalls)
        }
    }

    @Test
    fun `breakSurroundingFoliage skips cancelled nether wart blocks`() {
        val playerId = UUID.randomUUID()
        val stemPos = BlockPos(0, 64, 0)
        val allowedWart = BlockPos(1, 64, 0)
        val protectedWart = BlockPos(-1, 64, 0)

        MdchDatabase(tempDir.resolve("mdch-wart-protect.db").toFile()).use { db ->
            val config = WorldMdchConfig.defaults()
            val service = WorldMdchService(db, config)
            val blocks = linkedMapOf<BlockPos, FakeBlockState>()
            val world = fakeWorld(blocks)

            blocks[stemPos] = FakeBlockState(Material.CRIMSON_STEM)
            blocks[allowedWart] = FakeBlockState(Material.NETHER_WART_BLOCK)
            blocks[protectedWart] = FakeBlockState(Material.NETHER_WART_BLOCK)

            val player = fakePlayer(playerId)
            val listener =
                VeinBreakListener(service) { breakEvent ->
                    if (breakEvent.block.x == protectedWart.x) {
                        breakEvent.isCancelled = true
                    }
                }

            val (brokenCount, label) =
                listener.breakSurroundingFoliage(
                    player = player,
                    world = world,
                    originLog = Material.CRIMSON_STEM,
                    allLogPositions = listOf(stemPos),
                    config = config,
                )

            assertEquals("ワートブロック", label)
            assertEquals(1, brokenCount)
            assertEquals(1, blocks.getValue(allowedWart).breakNaturallyCalls)
            assertEquals(0, blocks.getValue(protectedWart).breakNaturallyCalls)
        }
    }

    private data class FakeBlockState(
        var type: Material,
        var age: Int = 0,
        val maxAge: Int = 0,
        val persistent: Boolean = false,
        val drops: List<ItemStack> = emptyList(),
        var breakNaturallyCalls: Int = 0,
    )

    private class FakeItemStack(private val material: Material, private val stackAmount: Int) : ItemStack() {
        override fun getType(): Material = material

        override fun getAmount(): Int = stackAmount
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
        val blockData: BlockData =
            when {
                state.maxAge > 0 -> fakeAgeable(state)

                state.type == Material.OAK_LEAVES -> fakeLeaves(state)

                else ->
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

                "getBlockData" -> blockData

                "setBlockData" -> null

                "getDrops" -> state.drops

                "breakNaturally" -> {
                    state.breakNaturallyCalls++
                    state.type = Material.AIR
                    true
                }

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

    private fun fakeLeaves(state: FakeBlockState): Leaves = Proxy.newProxyInstance(
        Leaves::class.java.classLoader,
        arrayOf(Leaves::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "isPersistent" -> state.persistent
            "getMaterial" -> state.type
            "hashCode" -> 0
            "equals" -> false
            "toString" -> "FakeLeaves(persistent=${state.persistent})"
            else -> false
        }
    } as Leaves

    private fun fakePlayer(playerId: UUID): Player {
        val mainHand = FakeItemStack(Material.AIR, 0)
        val inventory =
            Proxy.newProxyInstance(
                PlayerInventory::class.java.classLoader,
                arrayOf(PlayerInventory::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getItemInMainHand" -> mainHand
                    "getStorageContents" -> emptyArray<ItemStack?>()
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
