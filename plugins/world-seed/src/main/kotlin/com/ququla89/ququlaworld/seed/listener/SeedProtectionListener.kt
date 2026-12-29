package com.ququla89.ququlaworld.seed.listener

import com.ququla89.ququlaworld.seed.item.CraftedSeedItem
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
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.block.CrafterCraftEvent
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.inventory.BrewEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.CraftItemEvent
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryMoveItemEvent
import org.bukkit.event.inventory.PrepareItemCraftEvent
import org.bukkit.event.inventory.TradeSelectEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.BundleMeta

class SeedProtectionListener(
    craftedSeedItem: CraftedSeedItem,
    private val isCraftedSeed: (ItemStack?) -> Boolean = craftedSeedItem::isCraftedSeed,
    private val inventoryTypeNameOf: (Inventory) -> String = { it.type.name },
) : Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockPlace(event: BlockPlaceEvent) {
        if (!isCraftedSeed(event.itemInHand)) return
        event.isCancelled = true
        notifyProtected(event.player)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInteractEntity(event: PlayerInteractEntityEvent) {
        if (event.rightClicked !is LivingEntity) return
        val heldItem =
            if (event.hand == EquipmentSlot.OFF_HAND) {
                event.player.inventory.itemInOffHand
            } else {
                event.player.inventory.itemInMainHand
            }
        if (!isCraftedSeed(heldItem)) return
        event.isCancelled = true
        notifyProtected(event.player)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInteractBlock(event: PlayerInteractEvent) {
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        val block = event.clickedBlock ?: return
        if (block.type != Material.COMPOSTER) return
        if (!isCraftedSeed(event.item)) return
        event.isCancelled = true
        notifyProtected(event.player)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onPrepareCraft(event: PrepareItemCraftEvent) {
        if (event.inventory.matrix.any { isCraftedSeed(it) }) {
            event.inventory.result = null
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onCraft(event: CraftItemEvent) {
        if (event.inventory.matrix.any { isCraftedSeed(it) }) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let { notifyProtected(it) }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onCrafterCraft(event: CrafterCraftEvent) {
        val crafter = event.block.state as? Crafter ?: return
        if (crafter.inventory.contents.any { isProtectedOrBundled(it) }) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockCook(event: BlockCookEvent) {
        if (isCraftedSeed(event.source)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBrew(event: BrewEvent) {
        if (isCraftedSeed(event.contents.ingredient)) {
            event.isCancelled = true
        }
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
                    isCraftedSeed(topInventory.getItem(0)) ||
                        isCraftedSeed(topInventory.getItem(1))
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
                    isProtectedOrBundled(event.cursor) ||
                        isProtectedOrBundled(hotbarItem) ||
                        isProtectedOrBundled(offhandItem)
                } else {
                    event.isShiftClick && isProtectedOrBundled(event.currentItem)
                }

        if (blocked) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let { notifyProtected(it) }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onTradeSelect(event: TradeSelectEvent) {
        val recipe =
            try {
                event.merchant.getRecipe(event.index)
            } catch (_: Throwable) {
                null
            } ?: return
        val ingredientTypes = recipe.ingredients.map { it.type }.toSet()
        if (ingredientTypes.isEmpty()) return

        val hasMatchingInPlayerInv =
            event.whoClicked.inventory.contents.any { item ->
                item != null && item.type in ingredientTypes && isCraftedSeed(item)
            }
        val hasMatchingInMerchant =
            (0..1).any { slot ->
                val item = event.inventory.getItem(slot)
                item != null && item.type in ingredientTypes && isCraftedSeed(item)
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
        if (!isProtectedOrBundled(event.oldCursor)) return
        val topSize = topInventory.size
        if (event.rawSlots.any { it < topSize }) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let { notifyProtected(it) }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryMoveItem(event: InventoryMoveItemEvent) {
        if (inventoryTypeNameOf(event.destination) in PROTECTED_INVENTORY_TYPE_NAMES &&
            isProtectedOrBundled(event.item)
        ) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityPickup(event: EntityPickupItemEvent) {
        if (event.entity is Player) return
        if (isCraftedSeed(event.item.itemStack)) {
            event.isCancelled = true
        }
    }

    private fun isProtectedOrBundled(item: ItemStack?): Boolean {
        if (isCraftedSeed(item)) return true
        if (item == null || !item.hasItemMeta()) return false
        val bundleMeta = item.itemMeta as? BundleMeta ?: return false
        return bundleMeta.items.any { isCraftedSeed(it) }
    }

    private fun notifyProtected(player: Player) {
        player.sendMessage(
            Component.text(
                "この厳選の種はコレクション・王国納品用のため植えたり消費できません（捨てる・額縁装飾は可能）。",
                NamedTextColor.RED,
            ),
        )
    }

    companion object {
        private const val MERCHANT_RESULT_SLOT = 2

        private val PROTECTED_INVENTORY_TYPE_NAMES =
            setOf(
                "FURNACE",
                "SMOKER",
                "BLAST_FURNACE",
                "BREWING",
                "MERCHANT",
                "COMPOSTER",
                "CRAFTER",
            )
    }
}
