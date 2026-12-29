package com.ququla89.ququlaworld.mdch.listener

import com.ququla89.ququlaworld.core.service.WorldCoreService
import com.ququla89.ququlaworld.mdch.config.MdchMode
import com.ququla89.ququlaworld.mdch.config.WorldMdchConfig
import com.ququla89.ququlaworld.mdch.service.BlockPos
import com.ququla89.ququlaworld.mdch.service.CropDropPlanner
import com.ququla89.ququlaworld.mdch.service.DropEntry
import com.ququla89.ququlaworld.mdch.service.VeinSearch
import com.ququla89.ququlaworld.mdch.service.WorldMdchService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.data.Ageable
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockFertilizeEvent
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import java.util.UUID

class CropActionListener(
    private val service: WorldMdchService,
    private val playHarvestSound: (World, Location) -> Unit = { world, location ->
        world.playSound(location, Sound.BLOCK_CROP_BREAK, 0.9f, 1.0f)
    },
    private val playPlantSound: (World, Location, Material) -> Unit = { world, location, crop ->
        val sound = if (crop == Material.NETHER_WART) Sound.ITEM_NETHER_WART_PLANT else Sound.ITEM_CROP_PLANT
        world.playSound(location, sound, 0.9f, 1.0f)
    },
    private val playBoneMealSound: (World, Location) -> Unit = { world, location ->
        world.playSound(location, Sound.ITEM_BONE_MEAL_USE, 0.9f, 1.0f)
    },
    private val callBlockBreakEvent: (BlockBreakEvent) -> Unit = { event ->
        event.player.server.pluginManager.callEvent(event)
    },
    private val callBlockPlaceEvent: (BlockPlaceEvent) -> Unit = { event ->
        event.player.server.pluginManager.callEvent(event)
    },
    private val callBlockFertilizeEvent: (BlockFertilizeEvent) -> Unit = { event ->
        event.player?.server?.pluginManager?.callEvent(event)
    },
    private val canPlaceCrop: (Block, Material) -> Boolean = { aboveBlock, targetCrop ->
        aboveBlock.canPlace(targetCrop.createBlockData())
    },
    private val applyBoneMeal: (Block) -> Boolean = { block ->
        block.applyBoneMeal(BlockFace.UP)
    },
) : Listener {
    private val recentActionTicks = HashMap<UUID, Long>()
    private val activePlayers = HashSet<UUID>()

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInteract(event: PlayerInteractEvent) {
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        val clickedBlock = event.clickedBlock ?: return
        val player = event.player
        if (player.gameMode != GameMode.SURVIVAL || !player.isSneaking) return
        if (!service.getSettings(player.uniqueId).cropEnabled) return

        val world = clickedBlock.world
        val currentTick = world.fullTime

        if (event.hand == EquipmentSlot.OFF_HAND) {
            if (recentActionTicks[player.uniqueId] == currentTick) {
                event.isCancelled = true
            }
            return
        }
        if (event.hand != EquipmentSlot.HAND) return

        if (!activePlayers.add(player.uniqueId)) return
        try {
            val config = service.config
            val heldItem = player.inventory.itemInMainHand
            val isNormalHeld =
                heldItem.amount > 0 &&
                    heldItem.persistentDataContainer.isEmpty &&
                    WorldCoreService.isPlainVanillaItem(heldItem)

            // 1. 一斉種植え（種を持って対応土壌＋上が空気をクリック）
            if (isNormalHeld) {
                val targetCrop = WorldMdchConfig.cropForSeed(heldItem.type)
                if (targetCrop != null && targetCrop in config.cropBlocks) {
                    val requiredSoil = WorldMdchConfig.soilForCrop(targetCrop)
                    val aboveClicked = world.getBlockAt(clickedBlock.x, clickedBlock.y + 1, clickedBlock.z)
                    if (requiredSoil != null && clickedBlock.type == requiredSoil && isAirMaterial(aboveClicked.type)) {
                        handleBulkPlant(
                            event,
                            clickedBlock,
                            player,
                            heldItem.type,
                            targetCrop,
                            requiredSoil,
                            currentTick,
                        )
                        return
                    }
                }
            }

            // 2. 一斉骨粉使用（骨粉を持って未成熟な骨粉対応作物をクリック）
            if (isNormalHeld &&
                heldItem.type == Material.BONE_MEAL &&
                clickedBlock.type in config.cropBlocks &&
                WorldMdchConfig.isBoneMealableCrop(clickedBlock.type)
            ) {
                val ageable = clickedBlock.blockData as? Ageable
                if (ageable != null && ageable.age < ageable.maximumAge) {
                    handleBulkBoneMeal(event, clickedBlock, player, currentTick)
                    return
                }
            }

            // 3. 一斉収穫（従来どおり、成熟済みの対象作物をクリック）
            if (clickedBlock.type in config.cropBlocks) {
                val clickedAgeable = clickedBlock.blockData as? Ageable
                if (clickedAgeable != null && clickedAgeable.age >= clickedAgeable.maximumAge) {
                    handleCropHarvest(event, clickedBlock, player, currentTick)
                }
            }
        } finally {
            activePlayers.remove(player.uniqueId)
        }
    }

    private fun handleBulkPlant(
        event: PlayerInteractEvent,
        clickedBlock: Block,
        player: Player,
        seedMaterial: Material,
        targetCrop: Material,
        requiredSoil: Material,
        currentTick: Long,
    ) {
        val config = service.config
        val world = clickedBlock.world
        val origin = BlockPos(clickedBlock.x, clickedBlock.y, clickedBlock.z)
        val rawTargets =
            VeinSearch.findBlocksInRadius(
                origin = origin,
                horizontalRadius = config.cropHarvestRadius,
                verticalRadius = config.cropHarvestVerticalRadius,
            ) { pos ->
                val soil = world.getBlockAt(pos.x, pos.y, pos.z)
                if (soil.type != requiredSoil) return@findBlocksInRadius false
                val above = world.getBlockAt(pos.x, pos.y + 1, pos.z)
                isAirMaterial(above.type)
            }

        if (rawTargets.isEmpty()) return

        val targets = VeinSearch.sortByDistanceFrom(origin, rawTargets)
        val heldItemSnapshot = player.inventory.itemInMainHand.clone()
        var plantedCount = 0
        var ranOutOfSeeds = false

        for (pos in targets) {
            if (!hasNormalItem(player, seedMaterial)) {
                ranOutOfSeeds = true
                break
            }

            val soilBlock = world.getBlockAt(pos.x, pos.y, pos.z)
            if (soilBlock.type != requiredSoil) continue
            val aboveBlock = world.getBlockAt(pos.x, pos.y + 1, pos.z)
            if (!isAirMaterial(aboveBlock.type)) continue
            if (!canPlaceCrop(aboveBlock, targetCrop)) continue

            val previousType = aboveBlock.type
            val replacedState = aboveBlock.state
            aboveBlock.type = targetCrop
            val placedAgeable = aboveBlock.blockData as? Ageable
            if (placedAgeable != null) {
                placedAgeable.age = 0
                aboveBlock.blockData = placedAgeable
            }

            val placeEvent =
                BlockPlaceEvent(
                    aboveBlock,
                    replacedState,
                    soilBlock,
                    heldItemSnapshot.clone(),
                    player,
                    true,
                    EquipmentSlot.HAND,
                )
            callBlockPlaceEvent(placeEvent)
            if (placeEvent.isCancelled || !placeEvent.canBuild()) {
                aboveBlock.type = previousType
                continue
            }

            if (!consumeNormalItem(player, seedMaterial)) {
                aboveBlock.type = previousType
                ranOutOfSeeds = true
                break
            }

            plantedCount++
        }

        if (plantedCount > 0) {
            event.isCancelled = true
            recentActionTicks[player.uniqueId] = currentTick
            playPlantSound(world, clickedBlock.location, targetCrop)
            val suffix = if (ranOutOfSeeds) "（種切れ）" else ""
            player.sendActionBar(
                Component.text("種を $plantedCount マス一斉に植えました$suffix", NamedTextColor.GREEN),
            )
        }
    }

    private fun handleBulkBoneMeal(
        event: PlayerInteractEvent,
        clickedBlock: Block,
        player: Player,
        currentTick: Long,
    ) {
        val config = service.config
        val world = clickedBlock.world
        val origin = BlockPos(clickedBlock.x, clickedBlock.y, clickedBlock.z)
        val rawTargets =
            VeinSearch.findBlocksInRadius(
                origin = origin,
                horizontalRadius = config.cropHarvestRadius,
                verticalRadius = config.cropHarvestVerticalRadius,
            ) { pos ->
                val block = world.getBlockAt(pos.x, pos.y, pos.z)
                if (block.type !in config.cropBlocks) return@findBlocksInRadius false
                if (!WorldMdchConfig.isBoneMealableCrop(block.type)) return@findBlocksInRadius false
                val ageable = block.blockData as? Ageable ?: return@findBlocksInRadius false
                ageable.age < ageable.maximumAge
            }

        if (rawTargets.isEmpty()) return

        val targets = VeinSearch.sortByDistanceFrom(origin, rawTargets)
        var grownBlocks = 0
        var boneMealUsed = 0
        var ranOutOfBoneMeal = false

        for (pos in targets) {
            val block = world.getBlockAt(pos.x, pos.y, pos.z)
            if (block.type !in config.cropBlocks || !WorldMdchConfig.isBoneMealableCrop(block.type)) continue

            var grewThisBlock = false
            for (attempt in 0 until MAX_BONEMEAL_ATTEMPTS_PER_BLOCK) {
                val ageable = block.blockData as? Ageable ?: break
                if (ageable.age >= ageable.maximumAge) break
                if (!hasNormalItem(player, Material.BONE_MEAL)) {
                    ranOutOfBoneMeal = true
                    break
                }
                val fertilizeEvent = BlockFertilizeEvent(block, player, mutableListOf(block.state))
                callBlockFertilizeEvent(fertilizeEvent)
                if (fertilizeEvent.isCancelled) break
                if (!applyBoneMeal(block)) break
                if (!consumeNormalItem(player, Material.BONE_MEAL)) {
                    ranOutOfBoneMeal = true
                    break
                }
                boneMealUsed++
                grewThisBlock = true
            }
            if (grewThisBlock) {
                grownBlocks++
            }
            if (ranOutOfBoneMeal) break
        }

        if (boneMealUsed > 0) {
            event.isCancelled = true
            recentActionTicks[player.uniqueId] = currentTick
            playBoneMealSound(world, clickedBlock.location)
            val suffix = if (ranOutOfBoneMeal) "（骨粉切れ）" else ""
            player.sendActionBar(
                Component.text(
                    "作物 $grownBlocks マスに骨粉を $boneMealUsed 個使用しました$suffix",
                    NamedTextColor.GREEN,
                ),
            )
        }
    }

    private fun handleCropHarvest(event: PlayerInteractEvent, clickedBlock: Block, player: Player, currentTick: Long) {
        val config = service.config
        val world = clickedBlock.world
        val origin = BlockPos(clickedBlock.x, clickedBlock.y, clickedBlock.z)
        val targets =
            VeinSearch.findHarvestableCrops(
                origin = origin,
                horizontalRadius = config.cropHarvestRadius,
                verticalRadius = config.cropHarvestVerticalRadius,
            ) { pos ->
                val block = world.getBlockAt(pos.x, pos.y, pos.z)
                if (block.type !in config.cropBlocks) return@findHarvestableCrops false
                val ageable = block.blockData as? Ageable ?: return@findHarvestableCrops false
                ageable.age >= ageable.maximumAge
            }

        if (targets.isEmpty()) {
            player.sendActionBar(Component.text("周囲に収穫できる成熟作物がありません", NamedTextColor.GRAY))
            return
        }

        event.isCancelled = true
        recentActionTicks[player.uniqueId] = currentTick

        val tool = player.inventory.itemInMainHand
        var harvestedCount = 0
        var missingSeedCount = 0

        for (pos in targets) {
            val block = world.getBlockAt(pos.x, pos.y, pos.z)
            val cropType = block.type
            if (cropType !in config.cropBlocks) continue
            val seedMaterial = WorldMdchConfig.seedForCrop(cropType) ?: continue
            val ageable = block.blockData as? Ageable ?: continue
            if (ageable.age < ageable.maximumAge) continue

            val breakEvent = BlockBreakEvent(block, player)
            callBlockBreakEvent(breakEvent)
            if (breakEvent.isCancelled) continue

            val rawDrops =
                block
                    .getDrops(tool, player)
                    .filter { !isAirMaterial(it.type) && it.amount > 0 }
                    .map { DropEntry(it.type, it.amount) }

            val plan =
                CropDropPlanner.planReplant(
                    drops = rawDrops,
                    seedMaterial = seedMaterial,
                    hasInventorySeed = hasNormalItem(player, seedMaterial),
                )

            val shouldReplant =
                if (plan.shouldReplant && plan.consumeFromInventory) {
                    consumeNormalItem(player, seedMaterial)
                } else {
                    plan.shouldReplant
                }

            if (shouldReplant) {
                ageable.age = 0
                block.blockData = ageable
            } else {
                block.type = Material.AIR
                missingSeedCount++
            }

            val dropLocation = block.location.add(0.5, 0.25, 0.5)
            for (drop in plan.remainingDrops) {
                if (drop.amount > 0 && !isAirMaterial(drop.material)) {
                    world.dropItemNaturally(dropLocation, ItemStack(drop.material, drop.amount))
                }
            }
            harvestedCount++
        }

        if (harvestedCount > 0) {
            playHarvestSound(world, clickedBlock.location)
            service.recordAction(player.uniqueId, MdchMode.CROP, harvestedCount)
            val suffix = if (missingSeedCount > 0) "（種不足: ${missingSeedCount}マス）" else ""
            player.sendActionBar(
                Component.text(
                    "作物を $harvestedCount マス自動収穫して植え直しました$suffix",
                    NamedTextColor.GREEN,
                ),
            )
        }
    }

    private fun isNormalStack(item: ItemStack?, material: Material): Boolean = item != null &&
        item.type == material &&
        item.amount > 0 &&
        item.persistentDataContainer.isEmpty &&
        WorldCoreService.isPlainVanillaItem(item)

    private fun hasNormalItem(player: Player, material: Material): Boolean {
        val inventory = player.inventory
        if (isNormalStack(inventory.itemInMainHand, material)) return true
        return inventory.storageContents.any { isNormalStack(it, material) }
    }

    private fun consumeNormalItem(player: Player, material: Material): Boolean {
        val inventory = player.inventory
        val mainHand = inventory.itemInMainHand
        if (isNormalStack(mainHand, material)) {
            if (mainHand.amount == 1) {
                inventory.setItemInMainHand(null)
            } else {
                val updated = mainHand.clone()
                updated.amount = mainHand.amount - 1
                inventory.setItemInMainHand(updated)
            }
            return true
        }

        val contents = inventory.storageContents
        for (slot in contents.indices) {
            val item = contents[slot] ?: continue
            if (!isNormalStack(item, material)) continue
            if (item.amount == 1) {
                inventory.setItem(slot, null)
            } else {
                val updated = item.clone()
                updated.amount = item.amount - 1
                inventory.setItem(slot, updated)
            }
            return true
        }
        return false
    }

    private fun isAirMaterial(material: Material): Boolean =
        material == Material.AIR || material == Material.CAVE_AIR || material == Material.VOID_AIR

    companion object {
        internal const val MAX_BONEMEAL_ATTEMPTS_PER_BLOCK = 16
    }
}
