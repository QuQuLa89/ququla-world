package com.ququla89.ququlaworld.mdc.listener

import com.ququla89.ququlaworld.mdc.config.MdcMode
import com.ququla89.ququlaworld.mdc.config.WorldMdcConfig
import com.ququla89.ququlaworld.mdc.service.BlockPos
import com.ququla89.ququlaworld.mdc.service.CropDropPlanner
import com.ququla89.ququlaworld.mdc.service.DropEntry
import com.ququla89.ququlaworld.mdc.service.VeinSearch
import com.ququla89.ququlaworld.mdc.service.WorldMdcService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.data.Ageable
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import java.util.UUID

class CropHarvestListener(
    private val service: WorldMdcService,
    private val playHarvestSound: (World, Location) -> Unit = { world, location ->
        world.playSound(location, Sound.BLOCK_CROP_BREAK, 0.9f, 1.0f)
    },
    private val callBlockBreakEvent: (BlockBreakEvent) -> Unit = { event ->
        event.player.server.pluginManager.callEvent(event)
    },
) : Listener {
    private val recentHarvestTicks = HashMap<UUID, Long>()
    private val activeHarvesters = HashSet<UUID>()

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInteract(event: PlayerInteractEvent) {
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        val clickedBlock = event.clickedBlock ?: return
        val player = event.player
        if (player.gameMode != GameMode.SURVIVAL || !player.isSneaking) return

        val config = service.config
        if (clickedBlock.type !in config.cropBlocks) return
        if (!service.getSettings(player.uniqueId).cropEnabled) return

        val world = clickedBlock.world
        val currentTick = world.fullTime

        if (event.hand == EquipmentSlot.OFF_HAND) {
            if (recentHarvestTicks[player.uniqueId] == currentTick) {
                event.isCancelled = true
            }
            return
        }
        if (event.hand != EquipmentSlot.HAND) return

        if (!activeHarvesters.add(player.uniqueId)) return
        try {
            handleCropHarvest(event, clickedBlock, player, currentTick)
        } finally {
            activeHarvesters.remove(player.uniqueId)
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
        recentHarvestTicks[player.uniqueId] = currentTick

        val tool = player.inventory.itemInMainHand
        var harvestedCount = 0
        var missingSeedCount = 0

        for (pos in targets) {
            val block = world.getBlockAt(pos.x, pos.y, pos.z)
            val cropType = block.type
            if (cropType !in config.cropBlocks) continue
            val seedMaterial = WorldMdcConfig.seedForCrop(cropType) ?: continue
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
                    hasInventorySeed = hasInventorySeed(player, seedMaterial),
                )

            val shouldReplant =
                if (plan.shouldReplant && plan.consumeFromInventory) {
                    consumeInventorySeed(player, seedMaterial)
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
            service.recordAction(player.uniqueId, MdcMode.CROP, harvestedCount)
            val suffix = if (missingSeedCount > 0) "（種不足: ${missingSeedCount}マス）" else ""
            player.sendActionBar(
                Component.text(
                    "作物を $harvestedCount マス自動収穫して植え直しました$suffix",
                    NamedTextColor.GREEN,
                ),
            )
        }
    }

    private fun hasInventorySeed(player: Player, seedMaterial: Material): Boolean =
        player.inventory.storageContents.any { item ->
            item != null && item.type == seedMaterial && item.amount > 0 && item.persistentDataContainer.isEmpty
        }

    private fun consumeInventorySeed(player: Player, seedMaterial: Material): Boolean {
        val inventory = player.inventory
        val contents = inventory.storageContents
        for (slot in contents.indices) {
            val item = contents[slot] ?: continue
            if (item.type != seedMaterial || item.amount <= 0 || !item.persistentDataContainer.isEmpty) continue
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
}
