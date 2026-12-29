package com.ququla89.ququlaworld.core.listener

import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import com.ququla89.ququlaworld.core.chest.DeliveryChestItem
import com.ququla89.ququlaworld.core.service.WorldCoreService
import com.ququla89.ququlaworld.core.storage.ChestPos
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.Chest
import org.bukkit.block.DoubleChest
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryMoveItemEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger
import org.bukkit.block.data.type.Chest as ChestBlockData

class DeliveryChestListener(
    private val service: WorldCoreService,
    private val deliveryChestItem: DeliveryChestItem,
    private val logger: Logger? = null,
) : Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockPlace(event: BlockPlaceEvent) {
        val placed = event.blockPlaced
        if (placed.type != Material.CHEST) return

        val placedIsDelivery = deliveryChestItem.isDeliveryChest(event.itemInHand)
        val chestData = placed.blockData as? ChestBlockData
        val partnerBlock =
            if (chestData != null && chestData.type != ChestBlockData.Type.SINGLE) {
                findConnectedChestPartner(placed, chestData)
            } else {
                null
            }

        if (partnerBlock != null) {
            val partnerOwner = service.getChestOwner(partnerBlock.toChestPos())
            if (placedIsDelivery) {
                if (partnerOwner == null) {
                    event.isCancelled = true
                    event.player.sendMessage(
                        Component.text("王国納品用チェストは通常のチェストと連結できません。", NamedTextColor.RED),
                    )
                    return
                }
                if (partnerOwner != event.player.uniqueId) {
                    event.isCancelled = true
                    event.player.sendMessage(
                        Component.text("他のプレイヤーの王国納品用チェストとは連結できません。", NamedTextColor.RED),
                    )
                    return
                }
            } else if (partnerOwner != null) {
                event.isCancelled = true
                event.player.sendMessage(
                    Component.text("通常のチェストを王国納品用チェストの横に連結することはできません。", NamedTextColor.RED),
                )
                return
            }
        }

        val placedPos = placed.toChestPos()
        if (placedIsDelivery) {
            service.registerChest(placedPos, event.player.uniqueId)
        } else if (service.isDeliveryChest(placedPos)) {
            service.unregisterChest(placedPos)
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onPlayerInteract(event: PlayerInteractEvent) {
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        val block = event.clickedBlock ?: return
        if (block.type != Material.CHEST) return

        val ownerId =
            service.getChestOwner(block.toChestPos())
                ?: (block.state as? Chest)?.inventory?.let(::resolveDeliveryChestOwner)
                ?: return
        val player = event.player
        if (ownerId != player.uniqueId && !player.hasPermission(ADMIN_PERMISSION)) {
            event.isCancelled = true
            player.sendMessage(
                Component.text("この王国納品用チェストは他のプレイヤーの所有物です。", NamedTextColor.RED),
            )
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockBreakProtect(event: BlockBreakEvent) {
        val block = event.block
        if (block.type != Material.CHEST) return

        val pos = block.toChestPos()
        val ownerId = service.getChestOwner(pos) ?: return
        val player = event.player
        if (ownerId != player.uniqueId && !player.hasPermission(ADMIN_PERMISSION)) {
            event.isCancelled = true
            player.sendMessage(
                Component.text("この王国納品用チェストを破壊する権限がありません。", NamedTextColor.RED),
            )
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onBlockBreakCleanup(event: BlockBreakEvent) {
        val block = event.block
        if (block.type != Material.CHEST) return

        val pos = block.toChestPos()
        val ownerId = service.getChestOwner(pos) ?: return
        val player = event.player
        if (ownerId != player.uniqueId && !player.hasPermission(ADMIN_PERMISSION)) {
            event.isCancelled = true
            return
        }

        event.isDropItems = false
        val chestState = block.state as? Chest
        if (chestState != null) {
            val singleInventory = chestState.blockInventory
            for (item in singleInventory.contents) {
                if (item != null && !item.type.isAir) {
                    block.world.dropItemNaturally(block.location.add(0.5, 0.5, 0.5), item.clone())
                }
            }
            singleInventory.clear()
        }

        if (player.gameMode != GameMode.CREATIVE) {
            block.world.dropItemNaturally(
                block.location.add(0.5, 0.5, 0.5),
                deliveryChestItem.create(1),
            )
        }

        service.unregisterChest(pos)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityExplode(event: EntityExplodeEvent) {
        event.blockList().removeIf { block ->
            block.type == Material.CHEST && service.isDeliveryChest(block.toChestPos())
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockExplode(event: BlockExplodeEvent) {
        event.blockList().removeIf { block ->
            block.type == Material.CHEST && service.isDeliveryChest(block.toChestPos())
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityChangeBlock(event: EntityChangeBlockEvent) {
        val block = event.block
        if (block.type == Material.CHEST && service.isDeliveryChest(block.toChestPos())) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryMoveItem(event: InventoryMoveItemEvent) {
        if (isDeliveryChestInventory(event.source) || isDeliveryChestInventory(event.destination)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    fun onInventoryClose(event: InventoryCloseEvent) {
        val player = event.player as? Player ?: return
        val inventory = event.inventory
        val ownerId = resolveDeliveryChestOwner(inventory) ?: return
        if (ownerId != player.uniqueId) return

        val itemsBySlot = linkedMapOf<Int, ItemStack>()
        for (slot in 0 until inventory.size) {
            val item = inventory.getItem(slot) ?: continue
            if (WorldCoreService.isAirMaterial(item.type) || item.amount <= 0) continue
            itemsBySlot[slot] = item
        }
        val batch =
            collectDeliveryBatch(
                itemsBySlot = itemsBySlot,
                appraise = { item -> service.appraiseItemWithSource(player.uniqueId, item) },
                dedupeKeyOf = { appraiser, item -> appraiser.dedupeKey(item) },
                snapshotOf = { item -> item.clone() },
            )
        if (batch.appraisals.isEmpty()) return

        val submission = service.submitDelivery(player.uniqueId, batch.appraisals) ?: return
        for (slot in batch.slotsToClear) {
            inventory.setItem(slot, null)
        }
        runDeliveredCallbacks(batch.callbacks, player.uniqueId, logger)
        for (vanilla in batch.vanillaDeliveries) {
            service.notifyVanillaDelivered(
                playerId = player.uniqueId,
                material = vanilla.itemSnapshot.type,
                itemCount = vanilla.appraisal.itemCount,
                points = vanilla.appraisal.points,
                logger = logger,
            )
        }
        val durationText = WorldCoreService.formatRemainingDuration(submission.delaySeconds)
        val bonusText =
            if (submission.bonusPoints > 0L) {
                val eventName = service.getConfig().donation.eventName
                " / ${eventName}ボーナス +${submission.bonusPoints} G 込み！"
            } else {
                ""
            }
        player.sendMessage(
            Component.text(
                "王国へ ${submission.totalItems} 個のアイテムを納品しました！" +
                    "（予定報酬: +${submission.totalPoints} G$bonusText / 反映まで: 約 $durationText）",
                NamedTextColor.GREEN,
            ),
        )
    }

    private fun isDeliveryChestInventory(inventory: Inventory): Boolean = resolveDeliveryChestOwner(inventory) != null

    internal fun resolveDeliveryChestOwner(inventory: Inventory): UUID? = when (val holder = inventory.holder) {
        is Chest -> service.getChestOwner(holder.block.toChestPos())

        is DoubleChest -> {
            val left = (holder.leftSide as? Chest)?.block?.toChestPos()
            val right = (holder.rightSide as? Chest)?.block?.toChestPos()
            left?.let { service.getChestOwner(it) } ?: right?.let { service.getChestOwner(it) }
        }

        else -> null
    }

    private fun findConnectedChestPartner(placed: Block, placedData: ChestBlockData): Block? {
        val holder = (placed.state as? Chest)?.inventory?.holder
        if (holder is DoubleChest) {
            val leftBlock = (holder.leftSide as? Chest)?.block
            val rightBlock = (holder.rightSide as? Chest)?.block
            if (leftBlock != null && leftBlock.toChestPos() != placed.toChestPos()) {
                return leftBlock
            }
            if (rightBlock != null && rightBlock.toChestPos() != placed.toChestPos()) {
                return rightBlock
            }
        }

        val partnerFace = connectedPartnerFace(placedData.facing, placedData.type) ?: return null
        val neighbor = placed.getRelative(partnerFace)
        if (neighbor.type != Material.CHEST) return null
        val neighborData = neighbor.blockData as? ChestBlockData ?: return null
        val expectedPartnerType =
            when (placedData.type) {
                ChestBlockData.Type.LEFT -> ChestBlockData.Type.RIGHT
                ChestBlockData.Type.RIGHT -> ChestBlockData.Type.LEFT
                ChestBlockData.Type.SINGLE -> return null
            }
        return if (
            neighborData.facing == placedData.facing &&
            (neighborData.type == expectedPartnerType || neighborData.type == ChestBlockData.Type.SINGLE)
        ) {
            neighbor
        } else {
            null
        }
    }

    private fun Block.toChestPos(): ChestPos = ChestPos(world.name, x, y, z)

    companion object {
        const val ADMIN_PERMISSION = "worldcore.admin"

        internal data class PendingCallback<T>(
            val appraiser: DeliveryAppraiser,
            val itemSnapshot: T,
            val appraisal: DeliveryAppraisal,
        )

        internal data class PendingVanillaDelivery<T>(val itemSnapshot: T, val appraisal: DeliveryAppraisal)

        internal data class CollectedDeliveryBatch<T>(
            val appraisals: List<DeliveryAppraisal>,
            val slotsToClear: List<Int>,
            val callbacks: List<PendingCallback<T>>,
            val vanillaDeliveries: List<PendingVanillaDelivery<T>> = emptyList(),
        )

        internal fun <T> collectDeliveryBatch(
            itemsBySlot: Map<Int, T>,
            appraise: (T) -> com.ququla89.ququlaworld.core.service.MatchedAppraisal?,
            dedupeKeyOf: (DeliveryAppraiser, T) -> String?,
            snapshotOf: (T) -> T,
        ): CollectedDeliveryBatch<T> {
            val appraisals = mutableListOf<DeliveryAppraisal>()
            val slotsToClear = mutableListOf<Int>()
            val callbacks = mutableListOf<PendingCallback<T>>()
            val vanillaDeliveries = mutableListOf<PendingVanillaDelivery<T>>()
            val seenDedupeKeys = hashSetOf<String>()

            for ((slot, item) in itemsBySlot) {
                val matched = appraise(item) ?: continue
                val appraiser = matched.appraiser
                if (appraiser != null) {
                    val key = dedupeKeyOf(appraiser, item)
                    if (key != null && !seenDedupeKeys.add("${appraiser.id}:$key")) {
                        continue
                    }
                }
                appraisals.add(matched.appraisal)
                slotsToClear.add(slot)
                if (appraiser != null) {
                    callbacks.add(
                        PendingCallback(
                            appraiser = appraiser,
                            itemSnapshot = snapshotOf(item),
                            appraisal = matched.appraisal,
                        ),
                    )
                } else {
                    vanillaDeliveries.add(
                        PendingVanillaDelivery(
                            itemSnapshot = snapshotOf(item),
                            appraisal = matched.appraisal,
                        ),
                    )
                }
            }
            return CollectedDeliveryBatch(appraisals, slotsToClear, callbacks, vanillaDeliveries)
        }

        internal fun runDeliveredCallbacks(
            callbacks: List<PendingCallback<ItemStack>>,
            playerId: UUID,
            logger: Logger?,
        ) {
            for (callback in callbacks) {
                try {
                    callback.appraiser.onDelivered(playerId, callback.itemSnapshot, callback.appraisal)
                } catch (e: Exception) {
                    logger?.log(
                        Level.WARNING,
                        "Failed to run onDelivered callback for appraiser '${callback.appraiser.id}'",
                        e,
                    )
                }
            }
        }

        fun connectedPartnerFace(facing: BlockFace, type: ChestBlockData.Type): BlockFace? = when (type) {
            ChestBlockData.Type.SINGLE -> null

            ChestBlockData.Type.LEFT ->
                when (facing) {
                    BlockFace.NORTH -> BlockFace.EAST
                    BlockFace.EAST -> BlockFace.SOUTH
                    BlockFace.SOUTH -> BlockFace.WEST
                    BlockFace.WEST -> BlockFace.NORTH
                    else -> null
                }

            ChestBlockData.Type.RIGHT ->
                when (facing) {
                    BlockFace.NORTH -> BlockFace.WEST
                    BlockFace.WEST -> BlockFace.SOUTH
                    BlockFace.SOUTH -> BlockFace.EAST
                    BlockFace.EAST -> BlockFace.NORTH
                    else -> null
                }
        }
    }
}
