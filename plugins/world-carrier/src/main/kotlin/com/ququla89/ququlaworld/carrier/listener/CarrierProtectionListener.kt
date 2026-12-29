package com.ququla89.ququlaworld.carrier.listener

import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.block.Crafter
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockDispenseEvent
import org.bukkit.event.block.CrafterCraftEvent
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.CraftItemEvent
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryMoveItemEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.inventory.PrepareAnvilEvent
import org.bukkit.event.inventory.PrepareItemCraftEvent
import org.bukkit.event.player.PlayerArmorStandManipulateEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.BundleMeta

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

        val topInventory = event.view.topInventory
        val crafterBlocked =
            if (topInventory.type == InventoryType.CRAFTER) {
                if (event.rawSlot in 0 until topInventory.size) {
                    val hotbarItem =
                        if (event.click == ClickType.NUMBER_KEY && event.hotbarButton >= 0) {
                            player.inventory.getItem(event.hotbarButton)
                        } else {
                            null
                        }
                    val offhandItem =
                        if (event.click == ClickType.SWAP_OFFHAND) {
                            player.inventory.itemInOffHand
                        } else {
                            null
                        }
                    isProtectedOrBundled(event.cursor) ||
                        isProtectedOrBundled(hotbarItem) ||
                        isProtectedOrBundled(offhandItem)
                } else {
                    event.isShiftClick && isProtectedOrBundled(event.currentItem)
                }
            } else {
                false
            }

        if (crafterBlocked) {
            event.isCancelled = true
            player.sendMessage(
                Component.text("運搬中のMOBヘッドは自動作業台に入れられません。", NamedTextColor.RED),
            )
            return
        }

        if (armorSlotBlocked || shiftEquipBlocked) {
            event.isCancelled = true
            notifyNoEquip(player)
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryDrag(event: InventoryDragEvent) {
        val topInventory = event.view.topInventory
        val touchesArmorSlot =
            mobHeadItem.isCarriedMobHead(event.oldCursor) &&
                event.rawSlots.any { rawSlot ->
                    event.view.getSlotType(rawSlot) == InventoryType.SlotType.ARMOR
                }
        val touchesCrafter =
            topInventory.type == InventoryType.CRAFTER &&
                isProtectedOrBundled(event.oldCursor) &&
                event.rawSlots.any { it < topInventory.size }
        if (touchesArmorSlot) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let { notifyNoEquip(it) }
        } else if (touchesCrafter) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.sendMessage(
                Component.text("運搬中のMOBヘッドは自動作業台に入れられません。", NamedTextColor.RED),
            )
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryMoveItem(event: InventoryMoveItemEvent) {
        if (event.destination.type == InventoryType.CRAFTER && isProtectedOrBundled(event.item)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInteractEntity(event: PlayerInteractEntityEvent) {
        if (event.rightClicked !is LivingEntity) return
        val heldItem =
            when (event.hand) {
                EquipmentSlot.HAND -> event.player.inventory.itemInMainHand
                EquipmentSlot.OFF_HAND -> event.player.inventory.itemInOffHand
                else -> return
            }
        if (!mobHeadItem.isCarriedMobHead(heldItem)) return
        event.isCancelled = true
        event.player.sendMessage(
            Component.text("運搬中のMOBヘッドはMOBに渡せません。", NamedTextColor.RED),
        )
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
    fun onPrepareAnvil(event: PrepareAnvilEvent) {
        if (mobHeadItem.isCarriedMobHead(event.inventory.firstItem) ||
            mobHeadItem.isCarriedMobHead(event.inventory.secondItem)
        ) {
            event.result = null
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
    fun onCrafterCraft(event: CrafterCraftEvent) {
        val crafter = event.block.state as? Crafter ?: return
        if (crafter.inventory.contents.any { isProtectedOrBundled(it) }) {
            event.isCancelled = true
        }
    }

    private fun isProtectedOrBundled(item: ItemStack?): Boolean {
        if (mobHeadItem.isCarriedMobHead(item)) return true
        if (item == null || !item.hasItemMeta()) return false
        val bundleMeta = item.itemMeta as? BundleMeta ?: return false
        return bundleMeta.items.any { mobHeadItem.isCarriedMobHead(it) }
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
