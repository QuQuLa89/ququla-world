package com.ququla89.ququlaworld.carrier.listener

import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockDispenseEvent
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.CraftItemEvent
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.inventory.PrepareItemCraftEvent
import org.bukkit.event.player.PlayerArmorStandManipulateEvent

class CarrierProtectionListener(private val mobHeadItem: MobHeadItem) : Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryClick(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        val armorSlotBlocked =
            event.slotType == InventoryType.SlotType.ARMOR &&
                (
                    mobHeadItem.isCarriedMobHead(event.cursor) ||
                        (
                            event.click == ClickType.NUMBER_KEY &&
                                event.hotbarButton >= 0 &&
                                mobHeadItem.isCarriedMobHead(player.inventory.getItem(event.hotbarButton))
                            ) ||
                        (
                            event.click == ClickType.SWAP_OFFHAND &&
                                mobHeadItem.isCarriedMobHead(player.inventory.itemInOffHand)
                            )
                    )
        val shiftEquipBlocked =
            event.isShiftClick &&
                event.view.topInventory.type == InventoryType.CRAFTING &&
                event.slotType != InventoryType.SlotType.ARMOR &&
                mobHeadItem.isCarriedMobHead(event.currentItem)

        if (armorSlotBlocked || shiftEquipBlocked) {
            event.isCancelled = true
            notifyNoEquip(player)
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (!mobHeadItem.isCarriedMobHead(event.oldCursor)) return
        val touchesArmorSlot =
            event.rawSlots.any { rawSlot ->
                event.view.getSlotType(rawSlot) == InventoryType.SlotType.ARMOR
            }
        if (touchesArmorSlot) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let { notifyNoEquip(it) }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onArmorStandManipulate(event: PlayerArmorStandManipulateEvent) {
        if (!mobHeadItem.isCarriedMobHead(event.playerItem)) return
        event.isCancelled = true
        notifyNoEquip(event.player)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockDispense(event: BlockDispenseEvent) {
        // BlockDispenseArmorEvent も BlockDispenseEvent のサブクラスのため、発射・装備の両方を阻止できる
        if (mobHeadItem.isCarriedMobHead(event.item)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onPrepareCraft(event: PrepareItemCraftEvent) {
        if (event.inventory.matrix.any { mobHeadItem.isCarriedMobHead(it) }) {
            event.inventory.result = null
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onCraft(event: CraftItemEvent) {
        if (event.inventory.matrix.any { mobHeadItem.isCarriedMobHead(it) }) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.sendMessage(
                Component.text("運搬中のMOBヘッドはクラフト素材に使用できません。", NamedTextColor.RED),
            )
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityPickup(event: EntityPickupItemEvent) {
        if (event.entity is Player) return
        if (mobHeadItem.isCarriedMobHead(event.item.itemStack)) {
            event.isCancelled = true
        }
    }

    private fun notifyNoEquip(player: Player) {
        player.sendMessage(
            Component.text("運搬中のMOBヘッドは頭や防具立てに装備できません。", NamedTextColor.RED),
        )
    }
}
