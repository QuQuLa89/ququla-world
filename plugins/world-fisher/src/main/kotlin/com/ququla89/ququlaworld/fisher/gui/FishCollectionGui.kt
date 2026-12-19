package com.ququla89.ququlaworld.fisher.gui

import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.fisher.item.CustomFishItem
import com.ququla89.ququlaworld.fisher.service.AnomalyTier
import com.ququla89.ququlaworld.fisher.service.WorldFisherService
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

class FishCollectionGui(
    private val plugin: Plugin,
    private val service: WorldFisherService,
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
        val holder = event.view.topInventory.holder as? FishCollectionGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val totalItems = service.getSpeciesList().size
        when (val action = FishCollectionGuiState.resolveClick(holder.page, event.rawSlot, totalItems)) {
            is FishCollectionAction.OpenPage -> {
                playSound(player, action.sound)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is FishCollectionGuiHolder) {
                            open(player, action.page)
                        }
                    },
                )
            }
            FishCollectionAction.BackToProfile -> {
                playSound(player, FisherGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is FishCollectionGuiHolder) {
                            worldCoreApi.openProfileGui(player)
                        }
                    },
                )
            }
            FishCollectionAction.Close -> {
                playSound(player, FisherGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is FishCollectionGuiHolder) {
                            player.closeInventory()
                        }
                    },
                )
            }
            FishCollectionAction.Deny -> playSound(player, FisherGuiSound.DENY)
            FishCollectionAction.Ignore -> Unit
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is FishCollectionGuiHolder) {
            event.isCancelled = true
        }
    }

    private fun buildCollectionInventory(
        player: Player,
        requestedPage: Int,
    ): Inventory {
        val speciesList = service.getSpeciesList()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)
        val totalPages = FishCollectionGuiState.totalPages(speciesList.size)
        val page = FishCollectionGuiState.clampPage(requestedPage, totalPages)

        val holder = FishCollectionGuiHolder(page)
        val inventory =
            Bukkit.createInventory(
                holder,
                FishCollectionGuiState.LIST_SIZE,
                noItalic(Component.text("釣りコレクション (${page + 1}/$totalPages)", NamedTextColor.AQUA)),
            )
        holder.bind(inventory)

        if (speciesList.isEmpty()) {
            inventory.setItem(
                FishCollectionGuiState.LIST_EMPTY_SLOT,
                createButton(
                    material = Material.PAPER,
                    name = Component.text("魚種が登録されていません", NamedTextColor.YELLOW),
                    lore = listOf(Component.text("config.yml の fishes を確認してください。", NamedTextColor.GRAY)),
                ),
            )
        } else {
            val pageItems = FishCollectionGuiState.pageSlice(speciesList, page)
            for ((index, species) in pageItems.withIndex()) {
                val record = records[species.id]
                val biomeHint =
                    if (species.biomes.isEmpty()) {
                        "全バイオーム"
                    } else {
                        species.biomes.joinToString(", ")
                    }

                if (record != null) {
                    val item = ItemStack(species.material, 1)
                    val meta = item.itemMeta
                    meta.setEnchantmentGlintOverride(true)
                    meta.displayName(noItalic(Component.text(species.name, NamedTextColor.AQUA)))
                    val anomalyLine =
                        when (record.bestAnomalyTier) {
                            AnomalyTier.NORMAL ->
                                noItalic(Component.text("珍品記録: なし", NamedTextColor.GRAY))
                            AnomalyTier.ODD ->
                                noItalic(
                                    Component.text(
                                        "最珍品: 珍品 (${CustomFishItem.formatSize(
                                            record.bestAnomalySizeCm,
                                        )} / ${CustomFishItem.formatWeight(record.bestAnomalyWeightKg)})",
                                        NamedTextColor.LIGHT_PURPLE,
                                    ),
                                )
                            AnomalyTier.LEGENDARY_ODD ->
                                noItalic(
                                    Component.text(
                                        "最珍品: 激レア珍品 (${CustomFishItem.formatSize(
                                            record.bestAnomalySizeCm,
                                        )} / ${CustomFishItem.formatWeight(record.bestAnomalyWeightKg)})",
                                        NamedTextColor.GOLD,
                                    ),
                                )
                        }
                    meta.lore(
                        listOf(
                            noItalic(
                                Component.text(
                                    "釣獲数: ${record.catchCount} 匹（珍品: ${record.oddCount} 匹）",
                                    NamedTextColor.GREEN,
                                ),
                            ),
                            noItalic(
                                Component.text(
                                    "体長記録: ${CustomFishItem.formatSize(record.minSizeCm)} 〜 ${CustomFishItem.formatSize(record.maxSizeCm)}",
                                    NamedTextColor.WHITE,
                                ),
                            ),
                            noItalic(
                                Component.text(
                                    "重量記録: ${CustomFishItem.formatWeight(
                                        record.minWeightKg,
                                    )} 〜 ${CustomFishItem.formatWeight(record.maxWeightKg)}",
                                    NamedTextColor.WHITE,
                                ),
                            ),
                            anomalyLine,
                            noItalic(Component.text("基礎納品ポイント: ${species.basePoints} pt", NamedTextColor.GOLD)),
                            noItalic(Component.text("生息域: $biomeHint", NamedTextColor.GRAY)),
                        ),
                    )
                    item.itemMeta = meta
                    inventory.setItem(index, item)
                } else {
                    inventory.setItem(
                        index,
                        createButton(
                            material = Material.GRAY_DYE,
                            name = Component.text("???（未発見）", NamedTextColor.GRAY),
                            lore =
                                listOf(
                                    Component.text("生息域ヒント: $biomeHint", NamedTextColor.DARK_GRAY),
                                    Component.text("まだ釣り上げたことがありません。", NamedTextColor.GRAY),
                                ),
                        ),
                    )
                }
            }
        }

        val speciesCount = speciesList.size
        val percent =
            if (speciesCount == 0) {
                0
            } else {
                ((summary.discoveredSpecies.toDouble() / speciesCount.toDouble()) * 100.0).roundToInt()
            }
        val chancePercent = (service.getConfig().catchChance * 100.0).roundToInt()

        applyNavigationBar(
            inventory = inventory,
            page = page,
            totalPages = totalPages,
            infoItem =
                createButton(
                    material = Material.BOOK,
                    name = Component.text("釣果統計", NamedTextColor.AQUA),
                    lore =
                        listOf(
                            Component.text(
                                "発見済み: ${summary.discoveredSpecies} / $speciesCount ($percent%)",
                                NamedTextColor.YELLOW,
                            ),
                            Component.text("累計釣獲数: ${summary.totalCatches} 匹", NamedTextColor.GREEN),
                            Component.text("珍品釣獲数: ${summary.totalOddCatches} 匹", NamedTextColor.LIGHT_PURPLE),
                            Component.text("追加釣獲率: $chancePercent%", NamedTextColor.GRAY),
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
        for (slot in FishCollectionGuiState.LIST_SLOT_BACK until FishCollectionGuiState.LIST_SIZE) {
            inventory.setItem(slot, filler)
        }

        inventory.setItem(
            FishCollectionGuiState.LIST_SLOT_BACK,
            createButton(
                material = Material.ARROW,
                name = Component.text("プロフィールへ戻る", NamedTextColor.YELLOW),
                lore = listOf(Component.text("▶ 左クリック: プロフィールへ戻る", NamedTextColor.YELLOW)),
            ),
        )

        val hasPrev = page > 0
        inventory.setItem(
            FishCollectionGuiState.LIST_SLOT_PREV,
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
            FishCollectionGuiState.LIST_SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: メニューを閉じる", NamedTextColor.YELLOW)),
            ),
        )

        val hasNext = page + 1 < totalPages
        inventory.setItem(
            FishCollectionGuiState.LIST_SLOT_NEXT,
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

        inventory.setItem(FishCollectionGuiState.LIST_SLOT_INFO, infoItem)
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
        sound: FisherGuiSound,
    ) {
        val bukkitSound =
            when (sound) {
                FisherGuiSound.CLICK -> Sound.UI_BUTTON_CLICK
                FisherGuiSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }
}
