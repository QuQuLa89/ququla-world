package com.ququla89.ququlaworld.carrier.listener

import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import com.ququla89.ququlaworld.carrier.service.WorldCarrierService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.GameMode
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.entity.EntityType
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockPlaceEvent
import java.util.logging.Level
import java.util.logging.Logger

class CarrierPlaceListener(
    private val service: WorldCarrierService,
    private val mobHeadItem: MobHeadItem,
    private val logger: Logger,
) : Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockPlace(event: BlockPlaceEvent) {
        val meta = mobHeadItem.readMetadata(event.itemInHand) ?: return
        event.isCancelled = true

        val player = event.player
        val placedBlock = event.blockPlaced
        val requiredAbove = requiredHeadroomBlocks(meta.entityType)
        if (!hasRequiredSpace(placedBlock, requiredAbove)) {
            deny(player, "召喚するための空間が足りません。周囲や頭上を空けてください。")
            return
        }

        val record = service.claimForRelease(meta.carrierUid)
        if (record == null) {
            deny(player, "このMOBヘッドはすでに召喚済みか無効です。")
            return
        }

        val spawnLocation =
            placedBlock.location.add(0.5, 0.0, 0.5).apply {
                yaw = (player.location.yaw + 180f) % 360f
            }

        try {
            val snapshot = Bukkit.getEntityFactory().createEntitySnapshot(record.snapshotSnbt)
            val spawned = snapshot.createEntity(spawnLocation)
            if (spawned is LivingEntity) {
                spawned.noDamageTicks = 20
            }
        } catch (e: Exception) {
            service.revertRelease(meta.carrierUid)
            logger.log(Level.WARNING, "Failed to restore carried mob ${meta.carrierUid} (${record.entityType})", e)
            deny(player, "MOBの召喚に失敗しました。ヘッドは消費されていません。")
            return
        }

        if (player.gameMode != GameMode.CREATIVE) {
            val currentItem = player.inventory.getItem(event.hand)
            if (mobHeadItem.readMetadata(currentItem)?.carrierUid == meta.carrierUid) {
                val nextAmount = currentItem.amount - 1
                if (nextAmount <= 0) {
                    player.inventory.setItem(event.hand, null)
                } else {
                    val updated = currentItem.clone()
                    updated.amount = nextAmount
                    player.inventory.setItem(event.hand, updated)
                }
            } else {
                logger.warning("Skipped consuming mob head ${meta.carrierUid}: hand item changed during spawn.")
            }
        }

        val displayName = service.getConfig().resolveDisplayName(record.entityType)
        player.playSound(spawnLocation, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f)
        player.sendMessage(Component.text("${displayName}を召喚しました！", NamedTextColor.GREEN))
    }

    private fun hasRequiredSpace(
        baseBlock: Block,
        requiredAboveBlocks: Int,
    ): Boolean {
        var current = baseBlock
        repeat(requiredAboveBlocks) {
            current = current.getRelative(BlockFace.UP)
            if (!current.isPassable) {
                return false
            }
        }
        return true
    }

    private fun deny(
        player: Player,
        message: String,
    ) {
        player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f)
        player.sendMessage(Component.text(message, NamedTextColor.RED))
    }

    companion object {
        private val COMPACT_ONE_BLOCK_MOBS: Set<EntityType> =
            setOf(
                EntityType.ALLAY,
                EntityType.ARMADILLO,
                EntityType.AXOLOTL,
                EntityType.BAT,
                EntityType.BEE,
                EntityType.CAT,
                EntityType.CHICKEN,
                EntityType.COD,
                EntityType.FOX,
                EntityType.FROG,
                EntityType.GLOW_SQUID,
                EntityType.OCELOT,
                EntityType.PARROT,
                EntityType.PUFFERFISH,
                EntityType.RABBIT,
                EntityType.SALMON,
                EntityType.SQUID,
                EntityType.TADPOLE,
                EntityType.TROPICAL_FISH,
                EntityType.TURTLE,
                EntityType.WOLF,
            )

        private val TALL_THREE_BLOCK_MOBS: Set<EntityType> =
            setOf(
                EntityType.IRON_GOLEM,
                EntityType.CAMEL,
                EntityType.SNIFFER,
                EntityType.HAPPY_GHAST,
            )

        fun requiredHeadroomBlocks(entityType: EntityType): Int =
            when (entityType) {
                in COMPACT_ONE_BLOCK_MOBS -> 0
                in TALL_THREE_BLOCK_MOBS -> 2
                else -> 1
            }
    }
}
