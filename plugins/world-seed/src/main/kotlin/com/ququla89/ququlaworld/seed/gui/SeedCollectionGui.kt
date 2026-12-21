package com.ququla89.ququlaworld.seed.gui

import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.seed.item.CraftedSeedItem
import com.ququla89.ququlaworld.seed.service.SeedSelectorCalculator
import com.ququla89.ququlaworld.seed.service.WorldSeedService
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
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import kotlin.math.roundToInt

class SeedCollectionGui(
    private val plugin: Plugin,
    private val service: WorldSeedService,
    private val worldCoreApi: WorldCoreApi,
) : Listener {
    fun open(player: Player, requestedPage: Int = 0) {
        val inventory = buildInventory(player, requestedPage)
        player.openInventory(inventory)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is SeedCollectionGuiHolder) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? SeedCollectionGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val total = service.getConfig().seedList.size
        when (val action = SeedCollectionGuiState.resolveClick(event.rawSlot, holder.page, total)) {
            is SeedCollectionAction.OpenPage -> {
                playSound(player, SeedCollectionSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is SeedCollectionGuiHolder) {
                            open(player, action.page)
                        }
                    },
                )
            }

            SeedCollectionAction.BackToProfile -> {
                playSound(player, SeedCollectionSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is SeedCollectionGuiHolder) {
                            worldCoreApi.openProfileGui(player)
                        }
                    },
                )
            }

            SeedCollectionAction.Close -> {
                playSound(player, SeedCollectionSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is SeedCollectionGuiHolder) {
                            player.closeInventory()
                        }
                    },
                )
            }

            SeedCollectionAction.Deny -> playSound(player, SeedCollectionSound.DENY)

            SeedCollectionAction.Ignore -> Unit
        }
    }

    private fun buildInventory(player: Player, requestedPage: Int): Inventory {
        val seeds = service.getConfig().seedList
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)
        val totalPages = SeedCollectionGuiState.totalPages(seeds.size)
        val page = SeedCollectionGuiState.clampPage(requestedPage, totalPages)

        val holder = SeedCollectionGuiHolder(page)
        val inventory =
            Bukkit.createInventory(
                holder,
                SeedCollectionGuiState.SIZE,
                noItalic(Component.text("厳選の種図鑑 (${page + 1}/$totalPages)", NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        val pageItems = SeedCollectionGuiState.pageSlice(seeds, page)
        for ((index, seed) in pageItems.withIndex()) {
            val record = records[seed.id]
            val highestRank = record?.highestRank
            if (record != null && record.foundCount > 0L && highestRank != null) {
                val item = ItemStack(seed.material, 1)
                val meta = item.itemMeta
                meta.setEnchantmentGlintOverride(true)
                try {
                    val hideFlag = ItemFlag.entries.firstOrNull { it.name == "HIDE_ADDITIONAL_TOOLTIP" }
                    if (hideFlag != null) {
                        meta.addItemFlags(hideFlag)
                    }
                } catch (_: Throwable) {
                    // API非対応環境ではフラグ付与をスキップする
                }
                val rankColor = CraftedSeedItem.rankColor(highestRank)
                val bestGold = SeedSelectorCalculator.calculateUnitGold(seed.baseGold, highestRank)
                meta.displayName(noItalic(Component.text("[発見済] ${seed.displayName}", rankColor)))
                meta.lore(
                    listOf(
                        noItalic(Component.text("最高ランク: ${highestRank.displayName} ($bestGold G / 粒)", rankColor)),
                        noItalic(
                            Component.text(
                                "選別回数: ${record.sievedCount} 個 / 当選: ${record.foundCount} 粒",
                                NamedTextColor.YELLOW,
                            ),
                        ),
                        noItalic(Component.text("累計納品: ${record.deliveredCount} 粒", NamedTextColor.AQUA)),
                        noItalic(Component.text(seed.hint, NamedTextColor.GRAY)),
                    ),
                )
                item.itemMeta = meta
                inventory.setItem(index, item)
            } else {
                inventory.setItem(
                    index,
                    createButton(
                        material = Material.GRAY_DYE,
                        name = Component.text("???", NamedTextColor.GRAY),
                        lore =
                        listOf(
                            Component.text("まだ厳選品を見つけていない種です。", NamedTextColor.DARK_GRAY),
                            Component.text("ヒント: ${seed.hint}", NamedTextColor.GRAY),
                            Component.text("選別回数: ${record?.sievedCount ?: 0L} 個", NamedTextColor.DARK_AQUA),
                        ),
                    ),
                )
            }
        }

        val filler = createFiller()
        for (slot in SeedCollectionGuiState.SLOT_BACK until SeedCollectionGuiState.SIZE) {
            inventory.setItem(slot, filler)
        }

        inventory.setItem(
            SeedCollectionGuiState.SLOT_BACK,
            createButton(
                material = Material.ARROW,
                name = Component.text("プロフィールへ戻る", NamedTextColor.YELLOW),
                lore = listOf(Component.text("▶ 左クリック: プロフィールへ戻る", NamedTextColor.YELLOW)),
            ),
        )

        val hasPrev = page > 0
        inventory.setItem(
            SeedCollectionGuiState.SLOT_PREV,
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
            SeedCollectionGuiState.SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: 画面を閉じる", NamedTextColor.YELLOW)),
            ),
        )

        val hasNext = page + 1 < totalPages
        inventory.setItem(
            SeedCollectionGuiState.SLOT_NEXT,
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

        val percent =
            if (seeds.isEmpty()) {
                0
            } else {
                ((summary.discoveredSeeds.toDouble() / seeds.size.toDouble()) * 100.0).roundToInt()
            }
        inventory.setItem(
            SeedCollectionGuiState.SLOT_INFO,
            createButton(
                material = Material.BOOK,
                name = Component.text("種厳選の記録", NamedTextColor.GOLD),
                lore =
                listOf(
                    Component.text(
                        "発見種: ${summary.discoveredSeeds} / ${seeds.size} ($percent%)",
                        NamedTextColor.YELLOW,
                    ),
                    Component.text("累計選別: ${summary.totalSieved} 個 / 当選: ${summary.totalFound} 粒", NamedTextColor.AQUA),
                    Component.text("累計納品: ${summary.totalDelivered} 粒", NamedTextColor.GREEN),
                    Component.empty(),
                    Component.text("※配置: コンポスター / 鉄格子 / 樽・チェスト", NamedTextColor.GRAY),
                    Component.text("※/seed list で対応種一覧を表示", NamedTextColor.DARK_GRAY),
                ),
            ),
        )

        return inventory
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

    private fun playSound(player: Player, sound: SeedCollectionSound) {
        val bukkitSound =
            when (sound) {
                SeedCollectionSound.CLICK -> Sound.UI_BUTTON_CLICK
                SeedCollectionSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }
}
