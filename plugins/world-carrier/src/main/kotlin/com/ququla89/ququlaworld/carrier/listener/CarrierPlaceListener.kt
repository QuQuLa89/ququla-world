package com.ququla89.ququlaworld.carrier.listener

import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import com.ququla89.ququlaworld.carrier.service.WorldCarrierService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.entity.EntityType
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockPlaceEvent
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.math.floor

class CarrierPlaceListener(
    private val service: WorldCarrierService,
    private val mobHeadItem: MobHeadItem,
    private val logger: Logger,
) : Listener {
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onBlockPlace(event: BlockPlaceEvent) {
        val meta = mobHeadItem.readMetadata(event.itemInHand) ?: return
        event.isCancelled = true

        val player = event.player
        val placedBlock = event.blockPlaced
        val spawnLocation =
            placedBlock.location.add(0.5, 0.0, 0.5).apply {
                yaw = (player.location.yaw + 180f) % 360f
            }

        if (!placedBlock.world.worldBorder.isInside(spawnLocation)) {
            deny(player, "ワールド境界の外には召喚できません。")
            return
        }

        val dims = mobDimensions(meta.entityType)
        val spaceIssue = checkSpawnSpace(placedBlock, event.blockReplacedState.type, dims)
        if (spaceIssue != null) {
            deny(player, spaceIssue)
            return
        }

        val record = service.claimForRelease(meta.carrierUid)
        if (record == null) {
            deny(player, "このMOBヘッドはすでに召喚済みか無効です。")
            return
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

    private fun checkSpawnSpace(baseBlock: Block, replacedType: Material, dims: MobDimensions): String? {
        for ((dx, dy, dz) in occupiedBlockOffsets(dims.halfWidth, dims.height)) {
            if (dx == 0 && dy == 0 && dz == 0) {
                if (isHazardousMaterial(replacedType)) {
                    return "溶岩や炎などの危険な場所には召喚できません。"
                }
                continue
            }
            val target = baseBlock.getRelative(dx, dy, dz)
            if (isHazardousMaterial(target.type)) {
                return "溶岩や炎などの危険な場所には召喚できません。"
            }
            if (!target.isPassable) {
                return "召喚するための空間が足りません。周囲や頭上を空けてください。"
            }
        }
        return null
    }

    private fun deny(player: Player, message: String) {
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

        private val HAZARDOUS_BLOCKS: Set<Material> =
            setOf(
                Material.LAVA,
                Material.FIRE,
                Material.SOUL_FIRE,
                Material.POWDER_SNOW,
                Material.CAMPFIRE,
                Material.SOUL_CAMPFIRE,
                Material.MAGMA_BLOCK,
                Material.CACTUS,
                Material.SWEET_BERRY_BUSH,
                Material.WITHER_ROSE,
            )

        data class MobDimensions(val halfWidth: Double, val height: Double)

        fun mobDimensions(entityType: EntityType): MobDimensions = when (entityType) {
            EntityType.HAPPY_GHAST -> MobDimensions(2.0, 4.0)

            EntityType.SNIFFER -> MobDimensions(0.95, 1.75)

            EntityType.CAMEL -> MobDimensions(0.85, 2.375)

            EntityType.IRON_GOLEM -> MobDimensions(0.7, 2.7)

            EntityType.HORSE,
            EntityType.DONKEY,
            EntityType.MULE,
            EntityType.SKELETON_HORSE,
            EntityType.ZOMBIE_HORSE,
            -> MobDimensions(0.7, 1.6)

            EntityType.POLAR_BEAR -> MobDimensions(0.7, 1.4)

            EntityType.PANDA -> MobDimensions(0.65, 1.25)

            EntityType.TURTLE -> MobDimensions(0.6, 0.4)

            EntityType.LLAMA,
            EntityType.TRADER_LLAMA,
            -> MobDimensions(0.45, 1.87)

            EntityType.ENDERMAN -> MobDimensions(0.3, 2.9)

            else -> MobDimensions(0.35, (requiredHeadroomBlocks(entityType) + 1).toDouble())
        }

        internal fun isHazardousMaterial(material: Material): Boolean = material in HAZARDOUS_BLOCKS

        internal fun occupiedBlockOffsets(halfWidth: Double, height: Double): List<Triple<Int, Int, Int>> {
            val eps = 1e-4
            val minX = floor(0.5 - halfWidth + eps).toInt()
            val maxX = floor(0.5 + halfWidth - eps).toInt()
            val minY = 0
            val maxY = floor(height - eps).toInt().coerceAtLeast(0)
            val minZ = floor(0.5 - halfWidth + eps).toInt()
            val maxZ = floor(0.5 + halfWidth - eps).toInt()
            val offsets = mutableListOf<Triple<Int, Int, Int>>()
            for (dy in minY..maxY) {
                for (dx in minX..maxX) {
                    for (dz in minZ..maxZ) {
                        offsets.add(Triple(dx, dy, dz))
                    }
                }
            }
            return offsets
        }

        fun requiredHeadroomBlocks(entityType: EntityType): Int = when (entityType) {
            in COMPACT_ONE_BLOCK_MOBS -> 0
            in TALL_THREE_BLOCK_MOBS -> 2
            else -> 1
        }
    }
}
