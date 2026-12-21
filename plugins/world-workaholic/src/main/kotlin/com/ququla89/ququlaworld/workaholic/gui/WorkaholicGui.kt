package com.ququla89.ququlaworld.workaholic.gui

import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.workaholic.config.WorkaholicCatalogEntry
import com.ququla89.ququlaworld.workaholic.config.WorkaholicTier
import com.ququla89.ququlaworld.workaholic.service.WorldWorkaholicService
import com.ququla89.ququlaworld.workaholic.storage.WorkaholicProgressRecord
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

class WorkaholicGui(
    private val plugin: Plugin,
    private val service: WorldWorkaholicService,
    private val worldCoreApi: WorldCoreApi,
) : Listener {
    fun open(player: Player, requestedState: WorkaholicGuiViewState = WorkaholicGuiViewState()) {
        val inventory = buildInventory(player, requestedState)
        player.openInventory(inventory)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? WorkaholicGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val records = service.getPlayerRecords(player.uniqueId)
        val filtered =
            WorkaholicGuiState.filterAndSort(
                catalog = service.getCatalogList(),
                records = records,
                state = holder.viewState,
                kingdomDesignatedMaterials = service.getWorldCoreVanillaMaterials(),
                unitGoldProvider = { service.getWorldCoreVanillaUnitGold(it.material) ?: it.unitGold },
            )
        val action =
            WorkaholicGuiState.resolveClick(
                state = holder.viewState,
                rawSlot = event.rawSlot,
                totalItems = filtered.size,
                isRightClick = event.isRightClick,
            )

        when (action) {
            is WorkaholicGuiAction.Refresh -> {
                playSound(player, action.sound)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is WorkaholicGuiHolder) {
                            open(player, action.state)
                        }
                    },
                )
            }

            WorkaholicGuiAction.BackToProfile -> {
                playSound(player, WorkaholicGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is WorkaholicGuiHolder) {
                            worldCoreApi.openProfileGui(player)
                        }
                    },
                )
            }

            WorkaholicGuiAction.Close -> {
                playSound(player, WorkaholicGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is WorkaholicGuiHolder) {
                            player.closeInventory()
                        }
                    },
                )
            }

            WorkaholicGuiAction.Deny -> playSound(player, WorkaholicGuiSound.DENY)

            WorkaholicGuiAction.Ignore -> Unit
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is WorkaholicGuiHolder) {
            event.isCancelled = true
        }
    }

    private fun buildInventory(player: Player, requestedState: WorkaholicGuiViewState): Inventory {
        val catalog = service.getCatalogList()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)
        val filtered =
            WorkaholicGuiState.filterAndSort(
                catalog = catalog,
                records = records,
                state = requestedState,
                kingdomDesignatedMaterials = service.getWorldCoreVanillaMaterials(),
                unitGoldProvider = { service.getWorldCoreVanillaUnitGold(it.material) ?: it.unitGold },
            )
        val totalPages = WorkaholicGuiState.totalPages(filtered.size)
        val page = WorkaholicGuiState.clampPage(requestedState.page, totalPages)
        val effectiveState = requestedState.copy(page = page)

        val holder = WorkaholicGuiHolder(effectiveState)
        val inventory =
            Bukkit.createInventory(
                holder,
                WorkaholicGuiState.SIZE,
                noItalic(Component.text("王国納品図鑑 (${page + 1}/$totalPages)", NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        if (filtered.isEmpty()) {
            inventory.setItem(
                WorkaholicGuiState.EMPTY_SLOT,
                createButton(
                    material = Material.PAPER,
                    name = Component.text("該当する品目がありません", NamedTextColor.YELLOW),
                    lore =
                    listOf(
                        Component.text("状態または分類フィルタを切り替えるか、", NamedTextColor.GRAY),
                        Component.text("王国納品用チェストへアイテムを納品してください。", NamedTextColor.GRAY),
                    ),
                ),
            )
        } else {
            val pageItems = WorkaholicGuiState.pageSlice(filtered, page)
            for ((index, entry) in pageItems.withIndex()) {
                val record = records[entry.material.name]
                inventory.setItem(index, buildEntryItem(entry, record))
            }
        }

        applyNavigationBar(
            inventory = inventory,
            state = effectiveState,
            totalPages = totalPages,
            filteredCount = filtered.size,
            catalogSize = catalog.size,
            completedCount = summary.completedMaterials,
            totalDelivered = summary.totalDeliveredItems,
            totalBonusGold = summary.totalBonusGold,
        )

        return inventory
    }

    private fun buildEntryItem(entry: WorkaholicCatalogEntry, record: WorkaholicProgressRecord?): ItemStack {
        val delivered = record?.deliveredCount ?: 0L
        val completed = record?.completed == true
        val percent = ((delivered.toDouble() / entry.targetCount.coerceAtLeast(1L).toDouble()) * 100.0)
            .coerceIn(0.0, 100.0)
            .roundToInt()
        val tierSettings = service.getConfig().getTierSettings(entry.tier)
        val tierColor = tierColor(entry.tier)

        val item = ItemStack(entry.material, 1)
        val meta = item.itemMeta
        if (completed) {
            meta.setEnchantmentGlintOverride(true)
        }
        val titlePrefix = if (completed) "[達成] " else ""
        val titleColor = if (completed) NamedTextColor.GREEN else NamedTextColor.WHITE
        meta.displayName(
            noItalic(
                Component.text(titlePrefix, titleColor)
                    .append(Component.translatable(entry.material.translationKey(), titleColor)),
            ),
        )

        val kingdomUnitGold = service.getWorldCoreVanillaUnitGold(entry.material)
        val effectiveUnitGold = kingdomUnitGold ?: entry.unitGold
        val maxStack = entry.material.maxStackSize
        val lore = mutableListOf<Component>()
        lore.add(noItalic(Component.text("難度: ${tierSettings.displayName}", tierColor)))
        if (kingdomUnitGold != null) {
            lore.add(noItalic(Component.text("分類: 王国指定品（高単価対象）", NamedTextColor.AQUA)))
        }
        lore.add(
            noItalic(
                Component.text(
                    "納品単価: +$effectiveUnitGold G / 1個",
                    if (kingdomUnitGold != null) NamedTextColor.GOLD else NamedTextColor.GRAY,
                ),
            ),
        )
        if (maxStack > 1) {
            lore.add(
                noItalic(
                    Component.text(
                        "1スタック(${maxStack}個): +${effectiveUnitGold * maxStack.toLong()} G",
                        if (kingdomUnitGold != null) NamedTextColor.YELLOW else NamedTextColor.DARK_GRAY,
                    ),
                ),
            )
        }
        lore.add(
            noItalic(
                Component.text(
                    "開拓進捗: $delivered / ${entry.targetCount} 個 ($percent%)",
                    if (completed) NamedTextColor.GREEN else NamedTextColor.YELLOW,
                ),
            ),
        )
        lore.add(
            noItalic(
                Component.text(
                    if (completed) {
                        "達成ボーナス: ${entry.bonusGold} G（受取済み）"
                    } else {
                        "達成ボーナス: +${entry.bonusGold} G"
                    },
                    if (completed) NamedTextColor.DARK_GREEN else NamedTextColor.GOLD,
                ),
            ),
        )
        lore.add(Component.empty())
        lore.add(noItalic(Component.text("王国納品用チェストに入れて閉じると納品・加算されます。", NamedTextColor.GRAY)))
        lore.add(noItalic(Component.text("※名付き・エンチャント・破損・中身入りは対象外", NamedTextColor.DARK_GRAY)))
        meta.lore(lore)
        item.itemMeta = meta
        return item
    }

    private fun applyNavigationBar(
        inventory: Inventory,
        state: WorkaholicGuiViewState,
        totalPages: Int,
        filteredCount: Int,
        catalogSize: Int,
        completedCount: Int,
        totalDelivered: Long,
        totalBonusGold: Long,
    ) {
        inventory.setItem(
            WorkaholicGuiState.SLOT_BACK,
            createButton(
                material = Material.ARROW,
                name = Component.text("プロフィールへ戻る", NamedTextColor.YELLOW),
                lore = listOf(Component.text("▶ 左クリック: プロフィールへ戻る", NamedTextColor.YELLOW)),
            ),
        )

        inventory.setItem(
            WorkaholicGuiState.SLOT_STATUS_FILTER,
            createButton(
                material = Material.HOPPER,
                name = Component.text("状態フィルタ: ${state.statusFilter.displayName}", NamedTextColor.AQUA),
                lore =
                listOf(
                    Component.text("表示件数: $filteredCount 品目", NamedTextColor.GRAY),
                    Component.empty(),
                    Component.text("▶ 左クリック: 次のフィルタへ", NamedTextColor.YELLOW),
                    Component.text("▶ 右クリック: 前のフィルタへ", NamedTextColor.YELLOW),
                ),
            ),
        )

        inventory.setItem(
            WorkaholicGuiState.SLOT_TIER_FILTER,
            createButton(
                material = Material.EMERALD,
                name = Component.text("分類フィルタ: ${state.tierFilter.displayName}", NamedTextColor.GREEN),
                lore =
                listOf(
                    Component.text("王国指定品や入手難度ごとに対象を絞り込みます。", NamedTextColor.GRAY),
                    Component.empty(),
                    Component.text("▶ 左クリック: 次の分類へ", NamedTextColor.YELLOW),
                    Component.text("▶ 右クリック: 前の分類へ", NamedTextColor.YELLOW),
                ),
            ),
        )

        val hasPrev = state.page > 0
        inventory.setItem(
            WorkaholicGuiState.SLOT_PREV,
            if (hasPrev) {
                createButton(
                    material = Material.SPECTRAL_ARROW,
                    name = Component.text("前のページ (${state.page}/$totalPages)", NamedTextColor.AQUA),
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
            WorkaholicGuiState.SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: メニューを閉じる", NamedTextColor.YELLOW)),
            ),
        )

        val hasNext = state.page + 1 < totalPages
        inventory.setItem(
            WorkaholicGuiState.SLOT_NEXT,
            if (hasNext) {
                createButton(
                    material = Material.SPECTRAL_ARROW,
                    name = Component.text("次のページ (${state.page + 2}/$totalPages)", NamedTextColor.AQUA),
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

        inventory.setItem(WorkaholicGuiState.SLOT_FILLER, createFiller())

        inventory.setItem(
            WorkaholicGuiState.SLOT_SORT,
            createButton(
                material = Material.COMPARATOR,
                name = Component.text("並び替え: ${state.sortMode.displayName}", NamedTextColor.LIGHT_PURPLE),
                lore =
                listOf(
                    Component.text("一覧の表示順を切り替えます。", NamedTextColor.GRAY),
                    Component.empty(),
                    Component.text("▶ 左クリック: 次の並び順へ", NamedTextColor.YELLOW),
                    Component.text("▶ 右クリック: 前の並び順へ", NamedTextColor.YELLOW),
                ),
            ),
        )

        val percent =
            if (catalogSize == 0) {
                0
            } else {
                ((completedCount.toDouble() / catalogSize.toDouble()) * 100.0).roundToInt()
            }
        val infoLore =
            mutableListOf(
                Component.text("全品目納品を命じられた開拓者の記録です。", NamedTextColor.GRAY),
                Component.text("達成品目: $completedCount / $catalogSize ($percent%)", NamedTextColor.YELLOW),
                Component.text("累計納品数: $totalDelivered 個", NamedTextColor.AQUA),
                Component.text("累計達成ボーナス: $totalBonusGold G", NamedTextColor.GOLD),
                Component.empty(),
            )
        val rules = worldCoreApi.getDeliveryRuleSummary()
        if (rules != null) {
            val minDuration = formatDuration(rules.minDelaySeconds)
            val maxDuration = formatDuration(rules.maxDelaySeconds)
            val feePercent = (rules.reviveFeeRate * 100.0).roundToInt()
            infoLore.add(Component.text("報酬反映まで: $minDuration 〜 $maxDuration", NamedTextColor.YELLOW))
            infoLore.add(Component.text("死亡時蘇生代: 所持ゴールドの $feePercent%", NamedTextColor.RED))
            infoLore.add(Component.text("納品チェスト作成: /deliv（チェスト+コンパス）", NamedTextColor.AQUA))
        }
        infoLore.add(Component.text("※/ww check で手持ち品の納品判定ができます。", NamedTextColor.DARK_GRAY))
        infoLore.add(Component.text("※釣果・MOB・燻製肉・造酒などの特産品も納品可能です。", NamedTextColor.DARK_GRAY))

        inventory.setItem(
            WorkaholicGuiState.SLOT_INFO,
            createButton(
                material = Material.BOOK,
                name = Component.text("パイオニア記録・納品ルール", NamedTextColor.GOLD),
                lore = infoLore,
            ),
        )
    }

    private fun createButton(material: Material, name: Component, lore: List<Component>): ItemStack {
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

    private fun playSound(player: Player, sound: WorkaholicGuiSound) {
        val bukkitSound =
            when (sound) {
                WorkaholicGuiSound.CLICK -> Sound.UI_BUTTON_CLICK
                WorkaholicGuiSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }

    companion object {
        fun tierColor(tier: WorkaholicTier): NamedTextColor = when (tier) {
            WorkaholicTier.COMMON -> NamedTextColor.WHITE
            WorkaholicTier.UNCOMMON -> NamedTextColor.GREEN
            WorkaholicTier.RARE -> NamedTextColor.AQUA
            WorkaholicTier.EPIC -> NamedTextColor.LIGHT_PURPLE
            WorkaholicTier.MYTHIC -> NamedTextColor.GOLD
        }

        fun formatDuration(remainingSeconds: Long): String {
            val clamped = remainingSeconds.coerceAtLeast(0L)
            if (clamped == 0L) return "まもなく"
            val days = clamped / 86_400L
            val hours = (clamped % 86_400L) / 3_600L
            val minutes = (clamped % 3_600L) / 60L
            val seconds = clamped % 60L
            return when {
                days > 0L -> "${days}日${hours}時間${minutes}分"
                hours > 0L -> "${hours}時間${minutes}分"
                minutes > 0L -> "${minutes}分${seconds}秒"
                else -> "${seconds}秒"
            }
        }
    }
}
