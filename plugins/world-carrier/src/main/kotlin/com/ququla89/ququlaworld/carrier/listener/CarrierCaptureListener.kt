package com.ququla89.ququlaworld.carrier.listener

import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import com.ququla89.ququlaworld.carrier.service.WorldCarrierService
import com.ququla89.ququlaworld.core.service.WorldCoreService
import io.papermc.paper.entity.Leashable
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Sound
import org.bukkit.attribute.Attribute
import org.bukkit.entity.Boss
import org.bukkit.entity.ChestedHorse
import org.bukkit.entity.Enemy
import org.bukkit.entity.Fox
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Mob
import org.bukkit.entity.Player
import org.bukkit.entity.Tameable
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerInteractAtEntityEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Merchant

class CarrierCaptureListener(
    private val service: WorldCarrierService,
    private val mobHeadItem: MobHeadItem,
) : Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInteractEntity(event: PlayerInteractEntityEvent) {
        if (event is PlayerInteractAtEntityEvent) return
        if (event.hand != EquipmentSlot.HAND) return

        val player = event.player
        if (!player.isSneaking) return
        if (!WorldCoreService.isAirMaterial(player.inventory.itemInMainHand.type)) return
        if (!WorldCoreService.isAirMaterial(player.inventory.itemInOffHand.type)) return

        val entity = event.rightClicked
        if (entity !is LivingEntity || !entity.isValid || entity.isDead || entity.health <= 0.0) return

        if (
            !service.isCapturable(
                entityType = entity.type,
                isMob = entity is Mob,
                isEnemy = entity is Enemy,
                isBoss = entity is Boss,
            )
        ) {
            event.isCancelled = true
            deny(player, "このMOBは運搬できません。")
            return
        }

        if (entity.passengers.isNotEmpty() || entity.vehicle != null) {
            event.isCancelled = true
            deny(player, "騎乗中・搭乗中のMOBは運搬できません。")
            return
        }

        if (entity is Leashable && entity.isLeashed) {
            event.isCancelled = true
            deny(player, "リードにつながれているMOBは運搬できません。")
            return
        }

        if (entity is Merchant && entity.isTrading) {
            event.isCancelled = true
            deny(player, "取引中の村人は運搬できません。")
            return
        }

        if (entity is ChestedHorse && entity.isCarryingChest && hasCargoItems(entity)) {
            event.isCancelled = true
            deny(player, "チェストに荷物が入ったMOBは運搬できません。先に荷物を出してください。")
            return
        }

        if (!canCaptureOwnedEntity(entity, player)) {
            event.isCancelled = true
            deny(player, "他のプレイヤーに懐いているMOBは運搬できません。")
            return
        }

        event.isCancelled = true
        val snapshot = entity.createSnapshot()
        if (snapshot == null) {
            deny(player, "このMOBの状態を保存できませんでした。")
            return
        }

        val entityType = entity.type
        val mobDisplayName = service.getConfig().resolveDisplayName(entityType)
        val customName =
            entity.customName()?.let { PlainTextComponentSerializer.plainText().serialize(it) }?.takeIf { it.isNotBlank() }
        val currentHealth = entity.health
        val maxHealth = entity.getAttribute(Attribute.MAX_HEALTH)?.value ?: currentHealth
        val tamedStatus = resolveTamedStatus(entity)
        val deliveryPoints = service.getConfig().resolvePoints(entityType)
        val texture = service.getConfig().resolveTexture(entityType)

        val record = service.registerCapturedMob(player.uniqueId, entityType, snapshot.asString)
        val head =
            mobHeadItem.create(
                uid = record.carrierUid,
                entityType = entityType,
                mobDisplayName = mobDisplayName,
                customName = customName,
                currentHealth = currentHealth,
                maxHealth = maxHealth,
                tamedStatus = tamedStatus,
                deliveryPoints = deliveryPoints,
                textureBase64 = texture,
            )

        entity.remove()
        player.inventory.setItemInMainHand(head)
        player.playSound(player.location, Sound.ENTITY_ITEM_PICKUP, 0.9f, 1.1f)
        player.sendMessage(
            Component.text(
                "${mobDisplayName}をヘッドブロックに収めました！（王国納品価値: $deliveryPoints pt）",
                NamedTextColor.GREEN,
            ),
        )
    }

    private fun hasCargoItems(horse: ChestedHorse): Boolean {
        val inventory = horse.inventory
        for (slot in CHESTED_HORSE_CARGO_START_SLOT until inventory.size) {
            val item = inventory.getItem(slot) ?: continue
            if (!WorldCoreService.isAirMaterial(item.type) && item.amount > 0) {
                return true
            }
        }
        return false
    }

    private fun canCaptureOwnedEntity(
        entity: LivingEntity,
        player: Player,
    ): Boolean {
        if (player.hasPermission(ADMIN_PERMISSION)) return true

        if (entity is Tameable && entity.isTamed) {
            val ownerId = entity.ownerUniqueId
            if (ownerId != null && ownerId != player.uniqueId) {
                return false
            }
        }

        if (entity is Fox) {
            val trusted =
                listOfNotNull(
                    entity.firstTrustedPlayer?.uniqueId,
                    entity.secondTrustedPlayer?.uniqueId,
                )
            if (trusted.isNotEmpty() && player.uniqueId !in trusted) {
                return false
            }
        }

        return true
    }

    private fun resolveTamedStatus(entity: LivingEntity): String? =
        when (entity) {
            is Tameable -> if (entity.isTamed) "懐き済み" else "野生"
            is Fox ->
                if (entity.firstTrustedPlayer != null || entity.secondTrustedPlayer != null) {
                    "懐き済み"
                } else {
                    "野生"
                }
            else -> null
        }

    private fun deny(
        player: Player,
        message: String,
    ) {
        player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f)
        player.sendMessage(Component.text(message, NamedTextColor.RED))
    }

    companion object {
        const val ADMIN_PERMISSION = "worldcarrier.admin"
        private const val CHESTED_HORSE_CARGO_START_SLOT = 2
    }
}
