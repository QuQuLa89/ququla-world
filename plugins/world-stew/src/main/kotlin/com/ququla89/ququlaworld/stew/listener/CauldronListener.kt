package com.ququla89.ququlaworld.stew.listener

import com.ququla89.ququlaworld.stew.gui.CauldronGui
import com.ququla89.ququlaworld.stew.gui.CauldronGui.Companion.toCauldronPos
import com.ququla89.ququlaworld.stew.item.CraftedStewItem
import com.ququla89.ququlaworld.stew.service.WorldStewService
import com.ququla89.ququlaworld.stew.storage.CauldronBatch
import com.ququla89.ququlaworld.stew.storage.CauldronBatchStatus
import com.ququla89.ququlaworld.stew.storage.CauldronPos
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Server
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.block.data.Levelled
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.block.BlockPistonExtendEvent
import org.bukkit.event.block.BlockPistonRetractEvent
import org.bukkit.event.block.CauldronLevelChangeEvent
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import java.util.concurrent.ConcurrentHashMap

class CauldronListener(
    private val service: WorldStewService,
    private val cauldronGui: CauldronGui,
    private val craftedStewItem: CraftedStewItem,
    private val server: Server,
) : Listener {
    private val notifiedReadyCauldrons = ConcurrentHashMap.newKeySet<CauldronPos>()

    fun clearReadyNotification(pos: CauldronPos) {
        notifiedReadyCauldrons.remove(pos)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onPlayerInteract(event: PlayerInteractEvent) {
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        val block = event.clickedBlock ?: return
        if (!CauldronGui.isCauldronBlock(block.type)) return

        val pos = block.toCauldronPos()
        val batch = service.getCauldron(pos)
        if (batch != null) {
            event.isCancelled = true
            if (event.hand != EquipmentSlot.HAND) return

            val player = event.player
            if (!canAccessCauldron(batch, player)) {
                player.sendMessage(
                    Component.text("他のプレイヤーが使用中の大釜は操作できません。", NamedTextColor.RED),
                )
                return
            }
            if (player.isSneaking) {
                player.sendMessage(
                    Component.text(
                        "この大釜はシチュー調理で使用中です。空の大釜ならスニーク＋右クリックで通常操作できます。",
                        NamedTextColor.YELLOW,
                    ),
                )
                return
            }
            cauldronGui.open(player, block)
            return
        }

        if (event.hand != EquipmentSlot.HAND) return
        val hasLitFire = CauldronGui.detectLitFireBelow(block) != null
        if (!hasLitFire) return

        val player = event.player
        val heldItem = event.item
        val cauldronWaterLevel = CauldronGui.getCauldronWaterLevel(block)

        when (
            resolveUnusedCauldronAction(
                isSneaking = player.isSneaking,
                heldMaterial = heldItem?.type,
                cauldronType = block.type,
                waterLevel = cauldronWaterLevel,
            )
        ) {
            UnusedCauldronAction.ALLOW_VANILLA -> return

            UnusedCauldronAction.FILL_CAULDRON_FROM_BUCKET -> {
                event.isCancelled = true
                if (!CraftedStewItem.isVanillaWaterBucket(heldItem)) {
                    player.sendMessage(
                        Component.text("通常の水入りバケツのみ使用できます。", NamedTextColor.RED),
                    )
                    return
                }
                fillCauldronFromWaterBucket(block, player, heldItem)
                return
            }

            UnusedCauldronAction.PREVENT_SPILL_FULL -> {
                event.isCancelled = true
                player.sendMessage(
                    Component.text("この大釜はすでに満水です。", NamedTextColor.AQUA),
                )
                return
            }

            UnusedCauldronAction.OPEN_GUI -> {
                event.isCancelled = true
                cauldronGui.open(player, block)
            }
        }
    }

    private fun fillCauldronFromWaterBucket(block: Block, player: Player, heldItem: ItemStack?) {
        block.type = Material.WATER_CAULDRON
        val levelled = block.blockData as? Levelled
        if (levelled != null) {
            levelled.level = levelled.maximumLevel
            block.blockData = levelled
        }
        block.world.playSound(block.location.add(0.5, 0.5, 0.5), Sound.ITEM_BUCKET_EMPTY, 0.9f, 1.0f)

        if (player.gameMode != GameMode.CREATIVE && heldItem != null && heldItem.type == Material.WATER_BUCKET) {
            if (heldItem.amount <= 1) {
                player.inventory.setItemInMainHand(ItemStack(Material.BUCKET, 1))
            } else {
                val updated = heldItem.clone().also { it.amount -= 1 }
                player.inventory.setItemInMainHand(updated)
                val leftovers = player.inventory.addItem(ItemStack(Material.BUCKET, 1))
                for (leftover in leftovers.values) {
                    player.world.dropItemNaturally(player.location, leftover)
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockBreak(event: BlockBreakEvent) {
        val block = event.block
        if (CauldronGui.isCauldronBlock(block.type)) {
            handleCauldronBreak(event, block)
            return
        }
        if (block.type == Material.CAMPFIRE || block.type == Material.SOUL_CAMPFIRE) {
            val above = block.getRelative(0, 1, 0)
            if (CauldronGui.isCauldronBlock(above.type) && service.hasActiveCauldron(above.toCauldronPos())) {
                event.isCancelled = true
                event.player.sendMessage(
                    Component.text("調理中の大釜の下にある焚き火は破壊できません。", NamedTextColor.RED),
                )
            }
        }
    }

    private fun handleCauldronBreak(event: BlockBreakEvent, block: Block) {
        val pos = block.toCauldronPos()
        val batch = service.getCauldron(pos)
        if (batch == null) {
            cauldronGui.clearAllViewersForPos(pos)
            return
        }
        val player = event.player
        if (!canAccessCauldron(batch, player)) {
            event.isCancelled = true
            player.sendMessage(
                Component.text("他のプレイヤーが使用中の大釜を破壊できません。", NamedTextColor.RED),
            )
            return
        }

        cauldronGui.clearAllViewersForPos(pos)
        clearReadyNotification(pos)
        if (service.isReady(batch)) {
            val claimed = service.claimCompleted(pos, player.uniqueId)
            if (claimed != null) {
                val stew = craftedStewItem.create(claimed.outcome.recipe, claimed.bowlCount, claimed.outcome)
                block.world.dropItemNaturally(block.location.add(0.5, 0.5, 0.5), stew)
                player.sendMessage(
                    Component.text(
                        "完成していた ${claimed.outcome.recipe.displayName} を ${claimed.bowlCount} 皿回収しました。",
                        NamedTextColor.GREEN,
                    ),
                )
            }
            return
        }

        val removed = service.cancelOrDiscard(pos) ?: return
        val dropLoc = block.location.add(0.5, 0.5, 0.5)
        if (removed.status == CauldronBatchStatus.PREPARING) {
            if (removed.bowlCount > 0) {
                dropItems(block, ItemStack(Material.BOWL, 1), removed.bowlCount, dropLoc)
            }
            if (removed.hasWaterBucket) {
                block.world.dropItemNaturally(dropLoc, ItemStack(Material.WATER_BUCKET, 1))
            }
            for ((material, count) in removed.ingredients) {
                if (count > 0) {
                    dropItems(block, ItemStack(material, 1), count, dropLoc)
                }
            }
            player.sendMessage(Component.text("仕込み準備中の大釜を壊したため、投入アイテムをドロップしました。", NamedTextColor.YELLOW))
        } else {
            player.sendMessage(Component.text("煮込み中の大釜を破壊したため、シチューは破棄されました。", NamedTextColor.RED))
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onCauldronLevelChange(event: CauldronLevelChangeEvent) {
        if (service.hasActiveCauldron(event.block.toCauldronPos())) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockExplode(event: BlockExplodeEvent) {
        event.blockList().removeIf { isProtectedBlock(it) }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityExplode(event: EntityExplodeEvent) {
        event.blockList().removeIf { isProtectedBlock(it) }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityChangeBlock(event: EntityChangeBlockEvent) {
        if (isProtectedBlock(event.block)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onPistonExtend(event: BlockPistonExtendEvent) {
        if (event.blocks.any { isProtectedBlock(it) }) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onPistonRetract(event: BlockPistonRetractEvent) {
        if (event.blocks.any { isProtectedBlock(it) }) {
            event.isCancelled = true
        }
    }

    private fun isProtectedBlock(block: Block): Boolean {
        if (CauldronGui.isCauldronBlock(block.type) && service.hasActiveCauldron(block.toCauldronPos())) {
            return true
        }
        if (block.type == Material.CAMPFIRE || block.type == Material.SOUL_CAMPFIRE) {
            val above = block.getRelative(0, 1, 0)
            if (CauldronGui.isCauldronBlock(above.type) && service.hasActiveCauldron(above.toCauldronPos())) {
                return true
            }
        }
        return false
    }

    fun tickActiveCauldrons() {
        val now = service.currentEpochSeconds()
        for (batch in service.getAllCauldrons()) {
            if (batch.status != CauldronBatchStatus.SIMMERING) continue
            val pos = batch.pos
            val world = server.getWorld(pos.world) ?: continue
            if (!world.isChunkLoaded(pos.x shr 4, pos.z shr 4)) continue

            val block = world.getBlockAt(pos.x, pos.y, pos.z)
            if (!CauldronGui.isCauldronBlock(block.type)) {
                cauldronGui.clearAllViewersForPos(pos)
                service.cancelOrDiscard(pos)
                clearReadyNotification(pos)
                continue
            }

            val loc = block.location.add(0.5, 1.05, 0.5)
            if (service.isReady(batch, now)) {
                world.spawnParticle(Particle.HAPPY_VILLAGER, loc, 6, 0.25, 0.2, 0.25, 0.02)
                world.spawnParticle(Particle.END_ROD, loc, 2, 0.2, 0.2, 0.2, 0.01)
                if (notifiedReadyCauldrons.add(pos)) {
                    val owner = server.getPlayer(batch.ownerId)
                    if (owner != null && owner.isOnline) {
                        owner.playSound(owner.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f)
                        owner.sendMessage(
                            Component.text(
                                "大釜のシチューが完成しました！ (${pos.x}, ${pos.y}, ${pos.z}) を右クリックして受け取れます。",
                                NamedTextColor.GOLD,
                            ),
                        )
                    }
                }
            } else {
                world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc, 2, 0.15, 0.15, 0.15, 0.01)
                world.spawnParticle(Particle.BUBBLE_POP, loc, 4, 0.22, 0.1, 0.22, 0.01)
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

    enum class UnusedCauldronAction {
        ALLOW_VANILLA,
        FILL_CAULDRON_FROM_BUCKET,
        PREVENT_SPILL_FULL,
        OPEN_GUI,
    }

    companion object {
        const val ADMIN_PERMISSION = "worldstew.admin"

        fun canAccessCauldron(batch: CauldronBatch, player: Player): Boolean =
            batch.ownerId == player.uniqueId || player.hasPermission(ADMIN_PERMISSION)

        fun resolveUnusedCauldronAction(
            isSneaking: Boolean,
            heldMaterial: Material?,
            cauldronType: Material,
            waterLevel: Int,
        ): UnusedCauldronAction {
            val canFillWater =
                cauldronType == Material.CAULDRON || (cauldronType == Material.WATER_CAULDRON && waterLevel < 3)
            val isFullWater = cauldronType == Material.WATER_CAULDRON && waterLevel >= 3
            val hasAnyWater = cauldronType == Material.WATER_CAULDRON && waterLevel >= 1

            if (isSneaking) {
                return when {
                    heldMaterial == Material.WATER_BUCKET && canFillWater ->
                        UnusedCauldronAction.FILL_CAULDRON_FROM_BUCKET

                    heldMaterial == Material.WATER_BUCKET && isFullWater ->
                        UnusedCauldronAction.PREVENT_SPILL_FULL

                    else -> UnusedCauldronAction.ALLOW_VANILLA
                }
            }

            return when {
                heldMaterial == Material.WATER_BUCKET && canFillWater ->
                    UnusedCauldronAction.ALLOW_VANILLA

                heldMaterial == Material.POTION && canFillWater ->
                    UnusedCauldronAction.ALLOW_VANILLA

                heldMaterial == Material.LAVA_BUCKET && cauldronType == Material.CAULDRON ->
                    UnusedCauldronAction.ALLOW_VANILLA

                heldMaterial == Material.POWDER_SNOW_BUCKET && cauldronType == Material.CAULDRON ->
                    UnusedCauldronAction.ALLOW_VANILLA

                heldMaterial == Material.BUCKET && isFullWater ->
                    UnusedCauldronAction.ALLOW_VANILLA

                heldMaterial == Material.GLASS_BOTTLE && hasAnyWater ->
                    UnusedCauldronAction.ALLOW_VANILLA

                else -> UnusedCauldronAction.OPEN_GUI
            }
        }
    }
}
