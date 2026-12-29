package com.ququla89.ququlaworld.carrier.listener

import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import com.ququla89.ququlaworld.carrier.service.WorldCarrierService
import com.ququla89.ququlaworld.core.service.WorldCoreService
import io.papermc.paper.entity.Leashable
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.GameMode
import org.bukkit.Sound
import org.bukkit.attribute.Attribute
import org.bukkit.entity.AbstractHorse
import org.bukkit.entity.Allay
import org.bukkit.entity.Boss
import org.bukkit.entity.ChestedHorse
import org.bukkit.entity.Enemy
import org.bukkit.entity.Fox
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Llama
import org.bukkit.entity.Mob
import org.bukkit.entity.Player
import org.bukkit.entity.Tameable
import org.bukkit.entity.memory.MemoryKey
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerInteractAtEntityEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.Merchant

class CarrierCaptureListener(private val service: WorldCarrierService, private val mobHeadItem: MobHeadItem) :
    Listener {
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onInteractEntity(event: PlayerInteractAtEntityEvent) {
        if (event.hand != EquipmentSlot.HAND) return

        val player = event.player
        if (player.gameMode == GameMode.SPECTATOR) return
        if (!player.isSneaking) return
        if (!WorldCoreService.isAirMaterial(player.inventory.itemInMainHand.type)) return
        if (!WorldCoreService.isAirMaterial(player.inventory.itemInOffHand.type)) return

        val entity = event.rightClicked
        if (entity !is Mob || !entity.isValid || entity.isDead || entity.health <= 0.0) return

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

        if (entity is AbstractHorse && entity.isTamed) {
            val hasSaddle = isNonAir(entity.inventory.saddle)
            val hasCargo = entity is ChestedHorse && entity.isCarryingChest && hasCargoItems(entity)
            if (hasSaddle || hasCargo) {
                return
            }
        }

        if (entity is ChestedHorse && entity.isCarryingChest && hasCargoItems(entity)) {
            event.isCancelled = true
            deny(player, "チェストに荷物が入ったMOBは運搬できません。先に荷物を出してください。")
            return
        }

        if (hasEquipmentOrHeldItems(entity)) {
            event.isCancelled = true
            deny(player, "装備や持ち物があるMOBは運搬できません。先に外してください。")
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
            entity.customName()?.let {
                PlainTextComponentSerializer.plainText().serialize(it)
            }?.takeIf { it.isNotBlank() }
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
                "${mobDisplayName}をヘッドブロックに収めました！（王国納品価値: $deliveryPoints G）",
                NamedTextColor.GREEN,
            ),
        )
    }

    private fun hasCargoItems(horse: ChestedHorse): Boolean {
        val inventory = horse.inventory
        val startSlot = cargoStartSlot(horse is Llama)
        for (slot in startSlot until inventory.size) {
            if (isNonAir(inventory.getItem(slot))) {
                return true
            }
        }
        return false
    }

    private fun hasEquipmentOrHeldItems(entity: LivingEntity): Boolean {
        if (entity is AbstractHorse && isNonAir(entity.inventory.saddle)) return true
        val equip = entity.equipment
        if (equip != null) {
            if (isNonAir(equip.getItem(EquipmentSlot.BODY))) return true
            if (isNonAir(equip.itemInMainHand)) return true
            if (isNonAir(equip.itemInOffHand)) return true
        }
        if (entity is Allay && entity.inventory.contents.any(::isNonAir)) return true
        return false
    }

    private fun isNonAir(item: ItemStack?): Boolean =
        item != null && !WorldCoreService.isAirMaterial(item.type) && item.amount > 0

    private fun canCaptureOwnedEntity(entity: LivingEntity, player: Player): Boolean {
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

        if (entity is Allay) {
            val likedPlayer = entity.getMemory(MemoryKey.LIKED_PLAYER)
            if (likedPlayer != null && likedPlayer != player.uniqueId) {
                return false
            }
        }

        return true
    }

    private fun resolveTamedStatus(entity: LivingEntity): String? = when (entity) {
        is Tameable -> if (entity.isTamed) "懐き済み" else "野生"

        is Fox ->
            if (entity.firstTrustedPlayer != null || entity.secondTrustedPlayer != null) {
                "懐き済み"
            } else {
                "野生"
            }

        else -> null
    }

    private fun deny(player: Player, message: String) {
        player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f)
        player.sendMessage(Component.text(message, NamedTextColor.RED))
    }

    companion object {
        const val ADMIN_PERMISSION = "worldcarrier.admin"

        internal fun cargoStartSlot(isLlama: Boolean): Int = if (isLlama) 2 else 1
    }
}
