package com.ququla89.ququlaworld.meat.listener

import com.ququla89.ququlaworld.meat.item.SmokedMeatItem
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.block.Crafter
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockCookEvent
import org.bukkit.event.block.CrafterCraftEvent
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.inventory.BrewEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.CraftItemEvent
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryMoveItemEvent
import org.bukkit.event.inventory.PrepareAnvilEvent
import org.bukkit.event.inventory.PrepareItemCraftEvent
import org.bukkit.event.inventory.TradeSelectEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerItemConsumeEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack

class SmokedMeatProtectionListener(
    smokedMeatItem: SmokedMeatItem,
    private val isSmokedMeat: (ItemStack?) -> Boolean = smokedMeatItem::isSmokedMeat,
    private val inventoryTypeNameOf: (Inventory) -> String = { it.type.name },
) : Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onConsume(event: PlayerItemConsumeEvent) {
        if (!isSmokedMeat(event.item)) return
        if (event.hand == EquipmentSlot.OFF_HAND) {
            event.isCancelled = true
            event.player.sendMessage(
                Component.text(
                    "誤消費防止のため、オフハンドからは消費できません。メインハンドに持ち替えてスニークしながら使用してください。",
                    NamedTextColor.RED,
                ),
            )
            return
        }
        if (event.player.isSneaking) return
        event.isCancelled = true
        event.player.sendMessage(
            Component.text(
                "この燻製肉を消費するにはスニークしながら食べてください（納品・コレクション誤消費防止）。",
                NamedTextColor.RED,
            ),
        )
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onPrepareAnvil(event: PrepareAnvilEvent) {
        if (isSmokedMeat(event.inventory.firstItem) || isSmokedMeat(event.inventory.secondItem)) {
            event.result = null
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onPrepareCraft(event: PrepareItemCraftEvent) {
        if (event.inventory.matrix.any { isSmokedMeat(it) }) {
            event.inventory.result = null
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onCraft(event: CraftItemEvent) {
        if (event.inventory.matrix.any { isSmokedMeat(it) }) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let { notifyProtected(it) }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onCrafterCraft(event: CrafterCraftEvent) {
        val crafter = event.block.state as? Crafter ?: return
        if (crafter.inventory.contents.any { isSmokedMeat(it) }) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockCook(event: BlockCookEvent) {
        if (isSmokedMeat(event.source)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBrew(event: BrewEvent) {
        if (isSmokedMeat(event.contents.ingredient)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInteractBlock(event: PlayerInteractEvent) {
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        val block = event.clickedBlock ?: return
        if (block.type !in PROTECTED_BLOCKS) return
        if (!isSmokedMeat(event.item)) return
        event.isCancelled = true
        notifyProtected(event.player)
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
        if (!isSmokedMeat(heldItem)) return
        event.isCancelled = true
        notifyProtected(event.player)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryClick(event: InventoryClickEvent) {
        val topInventory = event.view.topInventory
        val topTypeName = inventoryTypeNameOf(topInventory)
        if (topTypeName !in PROTECTED_INVENTORY_TYPE_NAMES) return

        val topSize = topInventory.size
        val rawSlot = event.rawSlot
        val merchantResultBlocked =
            topTypeName == "MERCHANT" &&
                rawSlot == MERCHANT_RESULT_SLOT &&
                (
                    isSmokedMeat(topInventory.getItem(0)) ||
                        isSmokedMeat(topInventory.getItem(1))
                    )
        val blocked =
            merchantResultBlocked ||
                if (rawSlot in 0 until topSize) {
                    val hotbarItem =
                        if (event.click == ClickType.NUMBER_KEY && event.hotbarButton >= 0) {
                            event.whoClicked.inventory.getItem(event.hotbarButton)
                        } else {
                            null
                        }
                    val offhandItem =
                        if (event.click == ClickType.SWAP_OFFHAND) {
                            event.whoClicked.inventory.itemInOffHand
                        } else {
                            null
                        }
                    isSmokedMeat(event.cursor) ||
                        isSmokedMeat(hotbarItem) ||
                        isSmokedMeat(offhandItem)
                } else {
                    event.isShiftClick && isSmokedMeat(event.currentItem)
                }

        if (blocked) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let { notifyProtected(it) }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onTradeSelect(event: TradeSelectEvent) {
        val recipe = runCatching { event.merchant.getRecipe(event.index) }.getOrNull() ?: return
        val ingredientTypes = recipe.ingredients.map { it.type }.toSet()
        if (ingredientTypes.isEmpty()) return

        val hasMatchingInPlayerInv =
            event.whoClicked.inventory.contents.any { item ->
                item != null && item.type in ingredientTypes && isSmokedMeat(item)
            }
        val hasMatchingInMerchant =
            (0..1).any { slot ->
                val item = event.inventory.getItem(slot)
                item != null && item.type in ingredientTypes && isSmokedMeat(item)
            }
        if (hasMatchingInPlayerInv || hasMatchingInMerchant) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let { notifyProtected(it) }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryDrag(event: InventoryDragEvent) {
        val topInventory = event.view.topInventory
        if (inventoryTypeNameOf(topInventory) !in PROTECTED_INVENTORY_TYPE_NAMES) return
        if (!isSmokedMeat(event.oldCursor)) return
        val topSize = topInventory.size
        if (event.rawSlots.any { it < topSize }) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let { notifyProtected(it) }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryMoveItem(event: InventoryMoveItemEvent) {
        if (inventoryTypeNameOf(event.destination) in PROTECTED_INVENTORY_TYPE_NAMES && isSmokedMeat(event.item)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityPickup(event: EntityPickupItemEvent) {
        if (event.entity is Player) return
        if (isSmokedMeat(event.item.itemStack)) {
            event.isCancelled = true
        }
    }

    private fun notifyProtected(player: Player) {
        player.sendMessage(
            Component.text(
                "この燻製肉はコレクション・王国納品用のため消費できません（捨てる・額縁装飾は可能）。",
                NamedTextColor.RED,
            ),
        )
    }

    companion object {
        private const val MERCHANT_RESULT_SLOT = 2

        private val PROTECTED_BLOCKS =
            setOf(
                Material.CAMPFIRE,
                Material.SOUL_CAMPFIRE,
                Material.COMPOSTER,
            )

        private val PROTECTED_INVENTORY_TYPE_NAMES =
            setOf(
                "FURNACE",
                "SMOKER",
                "BLAST_FURNACE",
                "BREWING",
                "MERCHANT",
                "CRAFTER",
            )
    }
}
