package com.ququla89.ququlaworld.beer.gui

import com.ququla89.ququlaworld.beer.item.CraftedBeerItem
import com.ququla89.ququlaworld.beer.service.WorldBeerService
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Color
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
import org.bukkit.inventory.meta.PotionMeta
import org.bukkit.plugin.Plugin
import org.bukkit.potion.PotionType
import kotlin.math.roundToInt

class BeerCollectionGui(
    private val plugin: Plugin,
    private val service: WorldBeerService,
    private val worldCoreApi: WorldCoreApi,
) : Listener {
    fun open(player: Player, requestedPage: Int = 0) {
        val inventory = buildCollectionInventory(player, requestedPage)
        player.openInventory(inventory)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? BeerCollectionGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val totalItems = service.getRecipes().size
        when (val action = BeerCollectionGuiState.resolveClick(holder.page, event.rawSlot, totalItems)) {
            is BeerCollectionAction.OpenPage -> {
                playSound(player, action.sound)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is BeerCollectionGuiHolder) {
                            open(player, action.page)
                        }
                    },
                )
            }

            BeerCollectionAction.BackToProfile -> {
                playSound(player, BeerGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is BeerCollectionGuiHolder) {
                            worldCoreApi.openProfileGui(player)
                        }
                    },
                )
            }

            BeerCollectionAction.Close -> {
                playSound(player, BeerGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is BeerCollectionGuiHolder) {
                            player.closeInventory()
                        }
                    },
                )
            }

            BeerCollectionAction.Deny -> playSound(player, BeerGuiSound.DENY)

            BeerCollectionAction.Ignore -> Unit
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is BeerCollectionGuiHolder) {
            event.isCancelled = true
        }
    }

    private fun buildCollectionInventory(player: Player, requestedPage: Int): Inventory {
        val recipes = service.getRecipes()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)
        val totalPages = BeerCollectionGuiState.totalPages(recipes.size)
        val page = BeerCollectionGuiState.clampPage(requestedPage, totalPages)

        val holder = BeerCollectionGuiHolder(page)
        val inventory =
            Bukkit.createInventory(
                holder,
                BeerCollectionGuiState.LIST_SIZE,
                noItalic(Component.text("造酒コレクション (${page + 1}/$totalPages)", NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        if (recipes.isEmpty()) {
            inventory.setItem(
                BeerCollectionGuiState.LIST_EMPTY_SLOT,
                createButton(
                    material = Material.PAPER,
                    name = Component.text("酒種レシピが登録されていません", NamedTextColor.YELLOW),
                    lore = listOf(Component.text("config.yml の recipes を確認してください。", NamedTextColor.GRAY)),
                ),
            )
        } else {
            val pageItems = BeerCollectionGuiState.pageSlice(recipes, page)
            for ((index, recipe) in pageItems.withIndex()) {
                val record = records[recipe.id]
                if (record != null && record.brewedCount > 0L) {
                    val item = ItemStack(Material.POTION, 1)
                    val meta = item.itemMeta as PotionMeta
                    meta.basePotionType = PotionType.WATER
                    meta.color = Color.fromRGB(recipe.colorRgb and 0xFFFFFF)
                    meta.setEnchantmentGlintOverride(true)
                    try {
                        val hideFlag = ItemFlag.entries.firstOrNull { it.name == "HIDE_ADDITIONAL_TOOLTIP" }
                        if (hideFlag != null) meta.addItemFlags(hideFlag)
                    } catch (_: Throwable) {
                        // API非対応環境ではフラグ付与をスキップする
                    }
                    val rank = record.bestRank
                    val rankText = rank?.displayName ?: "なし"
                    val rankColor = rank?.let { CraftedBeerItem.rankColor(it) } ?: NamedTextColor.WHITE
                    meta.displayName(noItalic(Component.text(recipe.displayName, rankColor)))
                    val lore = mutableListOf<Component>()
                    lore.add(
                        noItalic(
                            Component.text(
                                "醸造数: ${record.brewedCount} 本（納品: ${record.deliveredCount} 本）",
                                NamedTextColor.GREEN,
                            ),
                        ),
                    )
                    lore.add(noItalic(Component.text("最高ランク: $rankText", rankColor)))
                    lore.add(noItalic(Component.text("基礎納品価値: ${recipe.baseGold} G", NamedTextColor.GOLD)))
                    if (recipe.hint.isNotEmpty()) {
                        lore.add(Component.empty())
                        lore.add(noItalic(Component.text("風味: ${recipe.hint}", NamedTextColor.GRAY)))
                    }
                    meta.lore(lore)
                    item.itemMeta = meta
                    inventory.setItem(index, item)
                } else {
                    val lore = mutableListOf<Component>()
                    lore.add(Component.text("基礎納品価値: ${recipe.baseGold} G", NamedTextColor.DARK_GRAY))
                    if (recipe.hint.isNotEmpty()) {
                        lore.add(Component.text("ヒント: ${recipe.hint}", NamedTextColor.AQUA))
                    }
                    if (record != null && record.deliveredCount > 0L) {
                        lore.add(Component.text("納品済み: ${record.deliveredCount} 本（未醸造）", NamedTextColor.YELLOW))
                    } else {
                        lore.add(Component.text("まだ醸造したことがありません。", NamedTextColor.GRAY))
                    }
                    lore.add(Component.empty())
                    lore.add(Component.text("醸造台を右クリックして仕込みを開始できます。", NamedTextColor.GRAY))
                    inventory.setItem(
                        index,
                        createButton(
                            material = Material.GRAY_DYE,
                            name = Component.text("${recipe.displayName}（未醸造）", NamedTextColor.GRAY),
                            lore = lore,
                        ),
                    )
                }
            }
        }

        val totalRecipes = recipes.size
        val percent =
            if (totalRecipes == 0) {
                0
            } else {
                ((summary.discoveredRecipes.toDouble() / totalRecipes.toDouble()) * 100.0).roundToInt()
            }
        val durationSec = service.getConfig().durationSeconds

        applyNavigationBar(
            inventory = inventory,
            page = page,
            totalPages = totalPages,
            infoItem =
            createButton(
                material = Material.BOOK,
                name = Component.text("造酒統計", NamedTextColor.GOLD),
                lore =
                listOf(
                    Component.text(
                        "醸造済み酒種: ${summary.discoveredRecipes} / $totalRecipes ($percent%)",
                        NamedTextColor.YELLOW,
                    ),
                    Component.text("累計醸造数: ${summary.totalBrewed} 本", NamedTextColor.GREEN),
                    Component.text("累計納品数: ${summary.totalDelivered} 本", NamedTextColor.AQUA),
                    Component.text("標準熟成時間: $durationSec 秒", NamedTextColor.GRAY),
                    Component.text("※スニーク+右クリックで通常醸造台", NamedTextColor.DARK_GRAY),
                ),
            ),
        )

        return inventory
    }

    private fun applyNavigationBar(inventory: Inventory, page: Int, totalPages: Int, infoItem: ItemStack) {
        val filler = createFiller()
        for (slot in BeerCollectionGuiState.LIST_SLOT_BACK until BeerCollectionGuiState.LIST_SIZE) {
            inventory.setItem(slot, filler)
        }

        inventory.setItem(
            BeerCollectionGuiState.LIST_SLOT_BACK,
            createButton(
                material = Material.ARROW,
                name = Component.text("プロフィールへ戻る", NamedTextColor.YELLOW),
                lore = listOf(Component.text("▶ 左クリック: プロフィールへ戻る", NamedTextColor.YELLOW)),
            ),
        )

        val hasPrev = page > 0
        inventory.setItem(
            BeerCollectionGuiState.LIST_SLOT_PREV,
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
            BeerCollectionGuiState.LIST_SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: メニューを閉じる", NamedTextColor.YELLOW)),
            ),
        )

        val hasNext = page + 1 < totalPages
        inventory.setItem(
            BeerCollectionGuiState.LIST_SLOT_NEXT,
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

        inventory.setItem(BeerCollectionGuiState.LIST_SLOT_INFO, infoItem)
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

    private fun playSound(player: Player, sound: BeerGuiSound) {
        val bukkitSound =
            when (sound) {
                BeerGuiSound.CLICK -> Sound.UI_BUTTON_CLICK
                BeerGuiSound.SUCCESS -> Sound.ENTITY_EXPERIENCE_ORB_PICKUP
                BeerGuiSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }
}
