package com.ququla89.ququlaworld.beer.listener

import com.ququla89.ququlaworld.beer.gui.StillGui
import com.ququla89.ququlaworld.beer.item.CraftedBeerItem
import com.ququla89.ququlaworld.beer.service.WorldBeerService
import com.ququla89.ququlaworld.beer.storage.StillBatch
import com.ququla89.ququlaworld.beer.storage.StillBatchStatus
import com.ququla89.ququlaworld.beer.storage.StillPos
import com.ququla89.ququlaworld.core.service.WorldCoreService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Server
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.block.BrewingStand
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.PotionMeta
import org.bukkit.potion.PotionType
import java.util.concurrent.ConcurrentHashMap

class BrewingStillListener(
    private val service: WorldBeerService,
    private val stillGui: StillGui,
    private val craftedBeerItem: CraftedBeerItem,
    private val server: Server,
) : Listener {
    private val notifiedReadyStills = ConcurrentHashMap.newKeySet<StillPos>()

    fun clearReadyNotification(pos: StillPos) {
        notifiedReadyStills.remove(pos)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onPlayerInteract(event: PlayerInteractEvent) {
        if (event.hand != EquipmentSlot.HAND) return
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        val block = event.clickedBlock ?: return
        if (block.type != Material.BREWING_STAND) return

        val player = event.player
        val pos = block.toStillPos()
        val batch = service.getStill(pos)
        if (batch != null && !canAccessStill(batch, player)) {
            event.isCancelled = true
            player.sendMessage(
                Component.text("他のプレイヤーが使用中の蒸留台は操作できません。", NamedTextColor.RED),
            )
            return
        }

        if (player.isSneaking) {
            if (batch != null) {
                event.isCancelled = true
                player.sendMessage(
                    Component.text(
                        "この蒸留台は造酒で使用中です。空の蒸留台ならスニーク＋右クリックで通常の醸造台として開けます。",
                        NamedTextColor.YELLOW,
                    ),
                )
                return
            }
            val held = event.item
            if (held == null || WorldCoreService.isAirMaterial(held.type) || !held.type.isBlock) {
                val stand = block.state as? BrewingStand
                if (stand != null) {
                    event.isCancelled = true
                    player.openInventory(stand.inventory)
                }
            }
            return
        }

        if (batch == null && StillGui.hasVanillaContents(block)) {
            event.isCancelled = true
            player.sendMessage(
                Component.text(
                    "通常の醸造台にアイテムが入っています。スニーク＋右クリックで中身を取り出してから造酒に使ってください。",
                    NamedTextColor.RED,
                ),
            )
            return
        }

        event.isCancelled = true
        stillGui.open(player, block)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockBreak(event: BlockBreakEvent) {
        val block = event.block
        if (block.type != Material.BREWING_STAND) return
        val pos = block.toStillPos()
        val batch = service.getStill(pos)
        if (batch == null) {
            stillGui.clearAllViewersForPos(pos)
            return
        }

        val player = event.player
        if (!canAccessStill(batch, player)) {
            event.isCancelled = true
            player.sendMessage(
                Component.text("他のプレイヤーが使用中の蒸留台を破壊できません。", NamedTextColor.RED),
            )
            return
        }

        stillGui.clearAllViewersForPos(pos)
        clearReadyNotification(pos)
        val now = service.currentEpochSeconds()
        if (service.isReady(batch, now)) {
            val claimed = service.claimCompleted(pos, player.uniqueId)
            if (claimed != null) {
                val beerPrototype = craftedBeerItem.create(claimed.outcome.recipe, 1, claimed.outcome)
                dropItems(block, beerPrototype, claimed.bottleCount, block.location.add(0.5, 0.5, 0.5))
                player.sendMessage(
                    Component.text(
                        "完成していた ${claimed.outcome.recipe.displayName} を ${claimed.bottleCount} 本回収しました。",
                        NamedTextColor.GREEN,
                    ),
                )
            }
            return
        }

        val removed = service.cancelOrDiscard(pos) ?: return
        val dropLoc = block.location.add(0.5, 0.5, 0.5)
        if (removed.status == StillBatchStatus.PREPARING) {
            if (removed.bottleCount > 0) {
                dropItems(block, createVanillaWaterBottle(), removed.bottleCount, dropLoc)
            }
            for ((material, count) in removed.ingredients) {
                if (count > 0) {
                    dropItems(block, ItemStack(material, 1), count, dropLoc)
                }
            }
            player.sendMessage(Component.text("仕込み準備中の蒸留台を壊したため、投入アイテムをドロップしました。", NamedTextColor.YELLOW))
        } else {
            player.sendMessage(Component.text("熟成中の蒸留台を破壊したため、バッチは破棄されました。", NamedTextColor.RED))
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockExplode(event: BlockExplodeEvent) {
        event.blockList().removeIf { it.type == Material.BREWING_STAND && service.hasActiveStill(it.toStillPos()) }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityExplode(event: EntityExplodeEvent) {
        event.blockList().removeIf { it.type == Material.BREWING_STAND && service.hasActiveStill(it.toStillPos()) }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityChangeBlock(event: EntityChangeBlockEvent) {
        val block = event.block
        if (block.type == Material.BREWING_STAND && service.hasActiveStill(block.toStillPos())) {
            event.isCancelled = true
        }
    }

    fun tickActiveStills() {
        val now = service.currentEpochSeconds()
        for (batch in service.getAllStills()) {
            if (batch.status != StillBatchStatus.BREWING) continue
            val pos = batch.pos
            val world = server.getWorld(pos.world) ?: continue
            if (!world.isChunkLoaded(pos.x shr 4, pos.z shr 4)) continue

            val block = world.getBlockAt(pos.x, pos.y, pos.z)
            if (block.type != Material.BREWING_STAND) {
                stillGui.clearAllViewersForPos(pos)
                service.cancelOrDiscard(pos)
                clearReadyNotification(pos)
                continue
            }

            val loc = block.location.add(0.5, 1.05, 0.5)
            if (service.isReady(batch, now)) {
                world.spawnParticle(Particle.HAPPY_VILLAGER, loc, 6, 0.25, 0.2, 0.25, 0.02)
                world.spawnParticle(Particle.END_ROD, loc, 2, 0.2, 0.2, 0.2, 0.01)
                if (notifiedReadyStills.add(pos)) {
                    val owner = server.getPlayer(batch.ownerId)
                    if (owner != null && owner.isOnline) {
                        owner.playSound(owner.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f)
                        owner.sendMessage(
                            Component.text(
                                "蒸留台のお酒が完成しました！ (${pos.x}, ${pos.y}, ${pos.z}) を右クリックして受け取れます。",
                                NamedTextColor.GOLD,
                            ),
                        )
                    }
                }
            } else {
                world.spawnParticle(Particle.BUBBLE_POP, loc, 4, 0.22, 0.15, 0.22, 0.01)
                world.spawnParticle(Particle.SMOKE, loc, 2, 0.15, 0.15, 0.15, 0.01)
            }
        }
    }

    private fun dropItems(block: Block, prototype: ItemStack, count: Int, dropLoc: org.bukkit.Location) {
        var remaining = count
        val maxStack = prototype.maxStackSize.coerceAtLeast(1)
        while (remaining > 0) {
            val take = minOf(remaining, maxStack)
            val stack = prototype.clone().also { it.amount = take }
            block.world.dropItemNaturally(dropLoc, stack)
            remaining -= take
        }
    }

    private fun createVanillaWaterBottle(): ItemStack {
        val item = ItemStack(Material.POTION, 1)
        val meta = item.itemMeta as PotionMeta
        meta.basePotionType = PotionType.WATER
        item.itemMeta = meta
        return item
    }

    private fun Block.toStillPos(): StillPos = StillPos(world.name, x, y, z)

    companion object {
        const val ADMIN_PERMISSION = "worldbeer.admin"

        fun canAccessStill(batch: StillBatch, player: Player): Boolean =
            batch.ownerId == player.uniqueId || player.hasPermission(ADMIN_PERMISSION)
    }
}
