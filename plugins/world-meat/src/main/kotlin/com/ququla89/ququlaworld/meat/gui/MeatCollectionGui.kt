package com.ququla89.ququlaworld.meat.gui

import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.meat.item.SmokedMeatItem
import com.ququla89.ququlaworld.meat.service.WorldMeatService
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
import org.bukkit.plugin.Plugin
import kotlin.math.roundToInt

class MeatCollectionGui(
    private val plugin: Plugin,
    private val service: WorldMeatService,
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
        val holder = event.view.topInventory.holder as? MeatCollectionGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val totalItems = service.getMeatList().size
        when (val action = MeatCollectionGuiState.resolveClick(holder.page, event.rawSlot, totalItems)) {
            is MeatCollectionAction.OpenPage -> {
                playSound(player, action.sound)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is MeatCollectionGuiHolder) {
                            open(player, action.page)
                        }
                    },
                )
            }
            MeatCollectionAction.BackToProfile -> {
                playSound(player, MeatGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is MeatCollectionGuiHolder) {
                            worldCoreApi.openProfileGui(player)
                        }
                    },
                )
            }
            MeatCollectionAction.Close -> {
                playSound(player, MeatGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is MeatCollectionGuiHolder) {
                            player.closeInventory()
                        }
                    },
                )
            }
            MeatCollectionAction.Deny -> playSound(player, MeatGuiSound.DENY)
            MeatCollectionAction.Ignore -> Unit
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is MeatCollectionGuiHolder) {
            event.isCancelled = true
        }
    }

    private fun buildCollectionInventory(
        player: Player,
        requestedPage: Int,
    ): Inventory {
        val meatList = service.getMeatList()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)
        val totalPages = MeatCollectionGuiState.totalPages(meatList.size)
        val page = MeatCollectionGuiState.clampPage(requestedPage, totalPages)

        val holder = MeatCollectionGuiHolder(page)
        val inventory =
            Bukkit.createInventory(
                holder,
                MeatCollectionGuiState.LIST_SIZE,
                noItalic(Component.text("燻製肉コレクション (${page + 1}/$totalPages)", NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        if (meatList.isEmpty()) {
            inventory.setItem(
                MeatCollectionGuiState.LIST_EMPTY_SLOT,
                createButton(
                    material = Material.PAPER,
                    name = Component.text("対象肉種が登録されていません", NamedTextColor.YELLOW),
                    lore = listOf(Component.text("config.yml の meats を確認してください。", NamedTextColor.GRAY)),
                ),
            )
        } else {
            val pageItems = MeatCollectionGuiState.pageSlice(meatList, page)
            for ((index, meat) in pageItems.withIndex()) {
                val record = records[meat.id]
                if (record != null && record.smokedCount > 0L) {
                    val item = ItemStack(meat.smokedMaterial, 1)
                    val meta = item.itemMeta
                    meta.setEnchantmentGlintOverride(true)
                    val rank = record.bestRank
                    val rankText = rank?.displayName ?: "なし"
                    val rankColor = rank?.let { SmokedMeatItem.rankColor(it) } ?: NamedTextColor.WHITE
                    meta.displayName(noItalic(Component.text(meat.displayName, rankColor)))
                    val lore = mutableListOf<Component>()
                    lore.add(noItalic(Component.text("作成数: ${record.smokedCount} 個（納品: ${record.deliveredCount} 個）", NamedTextColor.GREEN)))
                    lore.add(noItalic(Component.text("最高ランク: $rankText", rankColor)))
                    if (record.bestAroma != null && record.bestUmami != null) {
                        lore.add(
                            noItalic(
                                Component.text(
                                    "最高記録: 香り ${SmokedMeatItem.formatScore(
                                        record.bestAroma,
                                    )} / 旨味 ${SmokedMeatItem.formatScore(record.bestUmami)}",
                                    NamedTextColor.WHITE,
                                ),
                            ),
                        )
                    }
                    lore.add(noItalic(Component.text("基礎納品ポイント: ${meat.basePoints} pt", NamedTextColor.GOLD)))
                    meta.lore(lore)
                    item.itemMeta = meta
                    inventory.setItem(index, item)
                } else {
                    val lore = mutableListOf<Component>()
                    lore.add(Component.text("基礎納品ポイント: ${meat.basePoints} pt", NamedTextColor.DARK_GRAY))
                    if (record != null && record.deliveredCount > 0L) {
                        lore.add(Component.text("納品済み: ${record.deliveredCount} 個（未作成）", NamedTextColor.AQUA))
                    } else {
                        lore.add(Component.text("まだ燻製したことがありません。", NamedTextColor.GRAY))
                    }
                    lore.add(Component.empty())
                    lore.add(Component.text("焚き火の上の樽に生肉と原木を入れると作成できます。", NamedTextColor.GRAY))
                    inventory.setItem(
                        index,
                        createButton(
                            material = Material.GRAY_DYE,
                            name = Component.text("${meat.displayName}（未作成）", NamedTextColor.GRAY),
                            lore = lore,
                        ),
                    )
                }
            }
        }

        val totalMeats = meatList.size
        val percent =
            if (totalMeats == 0) {
                0
            } else {
                ((summary.discoveredMeats.toDouble() / totalMeats.toDouble()) * 100.0).roundToInt()
            }
        val durationSec = service.getConfig().durationSeconds

        applyNavigationBar(
            inventory = inventory,
            page = page,
            totalPages = totalPages,
            infoItem =
                createButton(
                    material = Material.BOOK,
                    name = Component.text("燻製統計", NamedTextColor.GOLD),
                    lore =
                        listOf(
                            Component.text(
                                "作成済み肉種: ${summary.discoveredMeats} / $totalMeats ($percent%)",
                                NamedTextColor.YELLOW,
                            ),
                            Component.text("累計作成数: ${summary.totalSmoked} 個", NamedTextColor.GREEN),
                            Component.text("累計納品数: ${summary.totalDelivered} 個", NamedTextColor.AQUA),
                            Component.text("標準燻製時間: $durationSec 秒", NamedTextColor.GRAY),
                        ),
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
        for (slot in MeatCollectionGuiState.LIST_SLOT_BACK until MeatCollectionGuiState.LIST_SIZE) {
            inventory.setItem(slot, filler)
        }

        inventory.setItem(
            MeatCollectionGuiState.LIST_SLOT_BACK,
            createButton(
                material = Material.ARROW,
                name = Component.text("プロフィールへ戻る", NamedTextColor.YELLOW),
                lore = listOf(Component.text("▶ 左クリック: プロフィールへ戻る", NamedTextColor.YELLOW)),
            ),
        )

        val hasPrev = page > 0
        inventory.setItem(
            MeatCollectionGuiState.LIST_SLOT_PREV,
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
            MeatCollectionGuiState.LIST_SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: メニューを閉じる", NamedTextColor.YELLOW)),
            ),
        )

        val hasNext = page + 1 < totalPages
        inventory.setItem(
            MeatCollectionGuiState.LIST_SLOT_NEXT,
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

        inventory.setItem(MeatCollectionGuiState.LIST_SLOT_INFO, infoItem)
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
        sound: MeatGuiSound,
    ) {
        val bukkitSound =
            when (sound) {
                MeatGuiSound.CLICK -> Sound.UI_BUTTON_CLICK
                MeatGuiSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }
}
