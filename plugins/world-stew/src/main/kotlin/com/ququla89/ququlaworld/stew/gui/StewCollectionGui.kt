package com.ququla89.ququlaworld.stew.gui

import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.stew.item.CraftedStewItem
import com.ququla89.ququlaworld.stew.service.StewRecipeCalculator
import com.ququla89.ququlaworld.stew.service.WorldStewService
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

class StewCollectionGui(
    private val plugin: Plugin,
    private val service: WorldStewService,
    private val worldCoreApi: WorldCoreApi,
) : Listener {
    fun open(player: Player, requestedPage: Int = 0) {
        val inventory = buildInventory(player, requestedPage)
        player.openInventory(inventory)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is StewCollectionGuiHolder) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? StewCollectionGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val total = service.getConfig().recipes.size
        when (val action = StewCollectionGuiState.resolveClick(event.rawSlot, holder.page, total)) {
            is StewCollectionAction.OpenPage -> {
                playSound(player, StewCollectionSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is StewCollectionGuiHolder) {
                            open(player, action.page)
                        }
                    },
                )
            }

            StewCollectionAction.BackToProfile -> {
                playSound(player, StewCollectionSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is StewCollectionGuiHolder) {
                            worldCoreApi.openProfileGui(player)
                        }
                    },
                )
            }

            StewCollectionAction.Close -> {
                playSound(player, StewCollectionSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is StewCollectionGuiHolder) {
                            player.closeInventory()
                        }
                    },
                )
            }

            StewCollectionAction.Deny -> playSound(player, StewCollectionSound.DENY)

            StewCollectionAction.Ignore -> Unit
        }
    }

    private fun buildInventory(player: Player, requestedPage: Int): Inventory {
        val recipes = service.getConfig().recipes
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)
        val totalPages = StewCollectionGuiState.totalPages(recipes.size)
        val page = StewCollectionGuiState.clampPage(requestedPage, totalPages)

        val holder = StewCollectionGuiHolder(page)
        val inventory =
            Bukkit.createInventory(
                holder,
                StewCollectionGuiState.SIZE,
                noItalic(Component.text("大釜シチュー図鑑 (${page + 1}/$totalPages)", NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        val pageItems = StewCollectionGuiState.pageSlice(recipes, page)
        for ((index, recipe) in pageItems.withIndex()) {
            val record = records[recipe.id]
            val discovered = record != null && record.cookedCount > 0
            if (discovered) {
                val item = ItemStack(Material.SUSPICIOUS_STEW, 1)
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
                val rankColor = CraftedStewItem.rankColor(record.highestRank)
                val bestGold = StewRecipeCalculator.calculateUnitGold(recipe.baseGold, record.highestRank)
                meta.displayName(noItalic(Component.text("[発見済] ${recipe.displayName}", rankColor)))
                meta.lore(
                    listOf(
                        noItalic(
                            Component.text("最高ランク: ${record.highestRank.displayName} ($bestGold G / 皿)", rankColor),
                        ),
                        noItalic(
                            Component.text(
                                "調理回数: ${record.cookedCount} 皿 / 納品: ${record.deliveredCount} 皿",
                                NamedTextColor.YELLOW,
                            ),
                        ),
                        noItalic(Component.text("相性の良い火加減: ${recipe.preferredFire.shortName}", NamedTextColor.AQUA)),
                        noItalic(Component.text(recipe.hint, NamedTextColor.GRAY)),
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
                            Component.text("まだ調理していないシチューです。", NamedTextColor.DARK_GRAY),
                            Component.text("ヒント: ${recipe.hint}", NamedTextColor.GRAY),
                            Component.text("相性の良い火加減: ${recipe.preferredFire.shortName}", NamedTextColor.DARK_AQUA),
                        ),
                    ),
                )
            }
        }

        val filler = createFiller()
        for (slot in StewCollectionGuiState.SLOT_BACK until StewCollectionGuiState.SIZE) {
            inventory.setItem(slot, filler)
        }

        inventory.setItem(
            StewCollectionGuiState.SLOT_BACK,
            createButton(
                material = Material.ARROW,
                name = Component.text("プロフィールへ戻る", NamedTextColor.YELLOW),
                lore = listOf(Component.text("▶ 左クリック: プロフィールへ戻る", NamedTextColor.YELLOW)),
            ),
        )

        val hasPrev = page > 0
        inventory.setItem(
            StewCollectionGuiState.SLOT_PREV,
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
            StewCollectionGuiState.SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: 画面を閉じる", NamedTextColor.YELLOW)),
            ),
        )

        val hasNext = page + 1 < totalPages
        inventory.setItem(
            StewCollectionGuiState.SLOT_NEXT,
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

        val specialtyTotal = service.getConfig().specialtyRecipes.size
        val percent =
            if (specialtyTotal == 0) {
                0
            } else {
                ((summary.discoveredSpecialtyRecipes.toDouble() / specialtyTotal.toDouble()) * 100.0).roundToInt()
            }
        inventory.setItem(
            StewCollectionGuiState.SLOT_INFO,
            createButton(
                material = Material.BOOK,
                name = Component.text("大釜料理の記録", NamedTextColor.GOLD),
                lore =
                listOf(
                    Component.text(
                        "発見済み名物: ${summary.discoveredSpecialtyRecipes} / $specialtyTotal ($percent%)",
                        NamedTextColor.YELLOW,
                    ),
                    Component.text("累計調理数: ${summary.totalCooked} 皿", NamedTextColor.AQUA),
                    Component.text("累計納品数: ${summary.totalDelivered} 皿", NamedTextColor.GREEN),
                    Component.empty(),
                    Component.text("※点灯焚き火の上の大釜を右クリックで調理", NamedTextColor.GRAY),
                    Component.text("※/ws ingredients で具材一覧を表示", NamedTextColor.DARK_GRAY),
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

    private fun playSound(player: Player, sound: StewCollectionSound) {
        val bukkitSound =
            when (sound) {
                StewCollectionSound.CLICK -> Sound.UI_BUTTON_CLICK
                StewCollectionSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }
}
