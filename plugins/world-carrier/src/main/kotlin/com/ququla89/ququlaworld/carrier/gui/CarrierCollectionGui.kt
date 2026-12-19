package com.ququla89.ququlaworld.carrier.gui

import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import com.ququla89.ququlaworld.carrier.service.WorldCarrierService
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import org.bukkit.plugin.Plugin
import kotlin.math.roundToInt

class CarrierCollectionGui(
    private val plugin: Plugin,
    private val service: WorldCarrierService,
    private val worldCoreApi: WorldCoreApi,
) : Listener {
    fun open(
        player: Player,
        requestedPage: Int = 0,
    ) {
        val inventory = buildCollectionInventory(player, requestedPage)
        player.openInventory(inventory)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? CarrierCollectionGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val totalItems = service.getCollectionEntries(player.uniqueId).size
        when (val action = CarrierCollectionGuiState.resolveClick(holder.page, event.rawSlot, totalItems)) {
            is CarrierCollectionAction.OpenPage -> {
                playSound(player, action.sound)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is CarrierCollectionGuiHolder) {
                            open(player, action.page)
                        }
                    },
                )
            }
            CarrierCollectionAction.BackToProfile -> {
                playSound(player, CarrierGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is CarrierCollectionGuiHolder) {
                            worldCoreApi.openProfileGui(player)
                        }
                    },
                )
            }
            CarrierCollectionAction.Close -> {
                playSound(player, CarrierGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is CarrierCollectionGuiHolder) {
                            player.closeInventory()
                        }
                    },
                )
            }
            CarrierCollectionAction.Deny -> playSound(player, CarrierGuiSound.DENY)
            CarrierCollectionAction.Ignore -> Unit
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is CarrierCollectionGuiHolder) {
            event.isCancelled = true
        }
    }

    private fun buildCollectionInventory(
        player: Player,
        requestedPage: Int,
    ): Inventory {
        val entries = service.getCollectionEntries(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)
        val totalPages = CarrierCollectionGuiState.totalPages(entries.size)
        val page = CarrierCollectionGuiState.clampPage(requestedPage, totalPages)

        val holder = CarrierCollectionGuiHolder(page)
        val inventory =
            Bukkit.createInventory(
                holder,
                CarrierCollectionGuiState.LIST_SIZE,
                noItalic(Component.text("MOB納品コレクション (${page + 1}/$totalPages)", NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        if (entries.isEmpty()) {
            inventory.setItem(
                CarrierCollectionGuiState.LIST_EMPTY_SLOT,
                createButton(
                    material = Material.PAPER,
                    name = Component.text("対象MOBが登録されていません", NamedTextColor.YELLOW),
                    lore = listOf(Component.text("config.yml の mobs を確認してください。", NamedTextColor.GRAY)),
                ),
            )
        } else {
            val pageItems = CarrierCollectionGuiState.pageSlice(entries, page)
            for ((index, entry) in pageItems.withIndex()) {
                val record = entry.record
                if (record != null) {
                    val useCustomHead = !entry.textureBase64.isNullOrBlank()
                    val item = ItemStack(if (useCustomHead) Material.PLAYER_HEAD else entry.icon, 1)
                    val meta = item.itemMeta
                    if (useCustomHead && meta is SkullMeta) {
                        MobHeadItem.applyTexture(meta, entry.entityType, entry.textureBase64)
                    }
                    meta.setEnchantmentGlintOverride(true)
                    meta.displayName(noItalic(Component.text(entry.displayName, NamedTextColor.GREEN)))
                    val lore = mutableListOf<Component>()
                    lore.add(noItalic(Component.text("納品済み: ${record.deliveredCount} 体", NamedTextColor.GREEN)))
                    lore.add(noItalic(Component.text("累計獲得ポイント: ${record.totalPoints} pt", NamedTextColor.GOLD)))
                    lore.add(noItalic(Component.text("1体あたり納品価値: ${entry.deliveryPoints} pt", NamedTextColor.YELLOW)))
                    if (!entry.isCatalogMob) {
                        lore.add(noItalic(Component.text("※カタログ外MOB", NamedTextColor.DARK_GRAY)))
                    }
                    lore.add(Component.empty())
                    lore.add(noItalic(Component.text("素手 + Shift + 右クリックで捕獲できます。", NamedTextColor.GRAY)))
                    meta.lore(lore)
                    item.itemMeta = meta
                    inventory.setItem(index, item)
                } else {
                    inventory.setItem(
                        index,
                        createButton(
                            material = Material.GRAY_DYE,
                            name = Component.text("${entry.displayName}（未納品）", NamedTextColor.GRAY),
                            lore =
                                listOf(
                                    Component.text("納品価値: ${entry.deliveryPoints} pt", NamedTextColor.DARK_GRAY),
                                    Component.text("まだ王国へ納品したことがありません。", NamedTextColor.GRAY),
                                    Component.empty(),
                                    Component.text("素手 + Shift + 右クリックで捕獲し", NamedTextColor.GRAY),
                                    Component.text("王国納品用チェストに入れて納品できます。", NamedTextColor.GRAY),
                                ),
                        ),
                    )
                }
            }
        }

        val catalogCount = service.getConfig().mobCatalog.size
        val discoveredCatalogCount = entries.count { it.isCatalogMob && it.record != null }
        val percent =
            if (catalogCount == 0) {
                0
            } else {
                ((discoveredCatalogCount.toDouble() / catalogCount.toDouble()) * 100.0).roundToInt()
            }
        val extraSpeciesCount = entries.count { !it.isCatalogMob && it.record != null }
        val infoLore = mutableListOf<Component>()
        infoLore.add(Component.text("カタログ納品済み: $discoveredCatalogCount / $catalogCount 種 ($percent%)", NamedTextColor.YELLOW))
        if (extraSpeciesCount > 0) {
            infoLore.add(Component.text("カタログ外納品: $extraSpeciesCount 種", NamedTextColor.AQUA))
        }
        infoLore.add(Component.text("累計納品数: ${summary.totalDeliveredMobs} 体", NamedTextColor.GREEN))
        infoLore.add(Component.text("累計獲得ポイント: ${summary.totalEarnedPoints} pt", NamedTextColor.GOLD))

        applyNavigationBar(
            inventory = inventory,
            page = page,
            totalPages = totalPages,
            infoItem =
                createButton(
                    material = Material.BOOK,
                    name = Component.text("生体納品統計", NamedTextColor.GOLD),
                    lore = infoLore,
                ),
        )

        return inventory
    }

    private fun applyNavigationBar(
        inventory: Inventory,
        page: Int,
        totalPages: Int,
        infoItem: ItemStack,
    ) {
        val filler = createFiller()
        for (slot in CarrierCollectionGuiState.LIST_SLOT_BACK until CarrierCollectionGuiState.LIST_SIZE) {
            inventory.setItem(slot, filler)
        }

        inventory.setItem(
            CarrierCollectionGuiState.LIST_SLOT_BACK,
            createButton(
                material = Material.ARROW,
                name = Component.text("プロフィールへ戻る", NamedTextColor.YELLOW),
                lore = listOf(Component.text("▶ 左クリック: プロフィールへ戻る", NamedTextColor.YELLOW)),
            ),
        )

        val hasPrev = page > 0
        inventory.setItem(
            CarrierCollectionGuiState.LIST_SLOT_PREV,
            if (hasPrev) {
                createButton(
                    material = Material.SPECTRAL_ARROW,
                    name = Component.text("前のページ ($page/$totalPages)", NamedTextColor.AQUA),
                    lore = listOf(Component.text("▶ 左クリック: 前のページへ", NamedTextColor.YELLOW)),
                )
            } else {
                createButton(
                    material = Material.GRAY_STAINED_GLASS_PANE,
                    name = Component.text("前のページ", NamedTextColor.DARK_GRAY),
                    lore = listOf(Component.text("最初のページです。", NamedTextColor.GRAY)),
                )
            },
        )

        inventory.setItem(
            CarrierCollectionGuiState.LIST_SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: メニューを閉じる", NamedTextColor.YELLOW)),
            ),
        )

        val hasNext = page + 1 < totalPages
        inventory.setItem(
            CarrierCollectionGuiState.LIST_SLOT_NEXT,
            if (hasNext) {
                createButton(
                    material = Material.SPECTRAL_ARROW,
                    name = Component.text("次のページ (${page + 2}/$totalPages)", NamedTextColor.AQUA),
                    lore = listOf(Component.text("▶ 左クリック: 次のページへ", NamedTextColor.YELLOW)),
                )
            } else {
                createButton(
                    material = Material.GRAY_STAINED_GLASS_PANE,
                    name = Component.text("次のページ", NamedTextColor.DARK_GRAY),
                    lore = listOf(Component.text("最後のページです。", NamedTextColor.GRAY)),
                )
            },
        )

        inventory.setItem(CarrierCollectionGuiState.LIST_SLOT_INFO, infoItem)
    }

    private fun createButton(
        material: Material,
        name: Component,
        lore: List<Component>,
    ): ItemStack {
        val item = ItemStack(material, 1)
        val meta = item.itemMeta
        meta.displayName(noItalic(name))
        meta.lore(lore.map { noItalic(it) })
        item.itemMeta = meta
        return item
    }

    private fun createFiller(): ItemStack {
        val item = ItemStack(Material.GRAY_STAINED_GLASS_PANE, 1)
        val meta = item.itemMeta
        meta.displayName(Component.empty())
        item.itemMeta = meta
        return item
    }

    private fun noItalic(component: Component): Component = component.decoration(TextDecoration.ITALIC, false)

    private fun playSound(
        player: Player,
        sound: CarrierGuiSound,
    ) {
        val bukkitSound =
            when (sound) {
                CarrierGuiSound.CLICK -> Sound.UI_BUTTON_CLICK
                CarrierGuiSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }
}
