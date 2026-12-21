package com.ququla89.ququlaworld.core.gui

import com.ququla89.ququlaworld.core.service.WorldCoreService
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

class ProfileGui(private val plugin: Plugin, private val service: WorldCoreService) : Listener {
    fun open(player: Player, screen: ProfileScreen = ProfileScreen.Main) {
        if (screen is ProfileScreen.Deliverables) {
            val provider = service.getDeliverablesGuiProvider()
            if (provider != null) {
                provider.onOpen(player)
                return
            }
        }
        val inventory =
            when (screen) {
                ProfileScreen.Main -> buildMainInventory(player)
                is ProfileScreen.Achievements -> buildAchievementsInventory(player, screen.page)
                is ProfileScreen.Deliverables -> buildDeliverablesInventory(screen.page)
            }
        player.openInventory(inventory)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? ProfileGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val totalItems =
            when (holder.screen) {
                ProfileScreen.Main -> 0
                is ProfileScreen.Achievements -> service.getAchievementDefinitions().size
                is ProfileScreen.Deliverables -> service.getConfig().vanillaItemPoints.size
            }

        when (
            val action =
                ProfileGuiState.resolveClick(
                    screen = holder.screen,
                    rawSlot = event.rawSlot,
                    totalItemsForList = totalItems,
                    shortcutCount = holder.shortcutIds.size,
                )
        ) {
            is GuiAction.Open -> {
                playSound(player, action.sound)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is ProfileGuiHolder) {
                            open(player, action.screen)
                        }
                    },
                )
            }

            is GuiAction.TriggerShortcut -> {
                val shortcutId = holder.shortcutIds.getOrNull(action.index) ?: return
                playSound(player, action.sound)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is ProfileGuiHolder) {
                            service
                                .getProfileShortcuts()
                                .firstOrNull { it.id == shortcutId }
                                ?.onClick
                                ?.invoke(player)
                        }
                    },
                )
            }

            GuiAction.Close -> {
                playSound(player, GuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline) {
                            player.closeInventory()
                        }
                    },
                )
            }

            GuiAction.Deny -> playSound(player, GuiSound.DENY)

            GuiAction.Ignore -> Unit
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is ProfileGuiHolder) {
            event.isCancelled = true
        }
    }

    private fun buildMainInventory(player: Player): Inventory {
        val shortcuts = service.getProfileShortcuts().take(ProfileGuiState.MAX_SHORTCUTS)
        val size = ProfileGuiState.mainSize(shortcuts.size)
        val closeSlot = ProfileGuiState.mainCloseSlot(shortcuts.size)
        val holder = ProfileGuiHolder(ProfileScreen.Main, shortcuts.map { it.id })
        val inventory =
            Bukkit.createInventory(
                holder,
                size,
                noItalic(Component.text("王国プロフィール", NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        val filler = createFiller()
        for (slot in 0 until size) {
            inventory.setItem(slot, filler)
        }

        val profile = service.getProfile(player.uniqueId)
        val definitions = service.getAchievementDefinitions()
        val config = service.getConfig()
        val deliverablesCount = config.vanillaItemPoints.size
        val minDuration = WorldCoreService.formatRemainingDuration(config.minDelaySeconds)
        val maxDuration = WorldCoreService.formatRemainingDuration(config.maxDelaySeconds)
        val now = service.currentEpochSeconds()

        val pendingLine =
            if (profile.pendingDeliveriesCount > 0) {
                val remaining =
                    profile.nextDeliveryAtEpochSec?.let { nextAt ->
                        WorldCoreService.formatRemainingDuration((nextAt - now).coerceAtLeast(0L))
                    } ?: "計算中"
                Component.text(
                    "入金待ち: ${profile.pendingDeliveriesCount} 件 (+${profile.pendingPointsTotal} G / 次回: $remaining)",
                    NamedTextColor.GREEN,
                )
            } else {
                Component.text("入金待ち: なし", NamedTextColor.GRAY)
            }

        val head = ItemStack(Material.PLAYER_HEAD, 1)
        val headMeta = head.itemMeta as SkullMeta
        headMeta.owningPlayer = player
        headMeta.displayName(noItalic(Component.text("${player.name} の王国プロフィール", NamedTextColor.GOLD)))
        headMeta.lore(
            listOf(
                noItalic(Component.text("所持ゴールド: ${profile.points} G", NamedTextColor.YELLOW)),
                noItalic(Component.text("累計納品数: ${profile.totalDeliveredItems} 個", NamedTextColor.AQUA)),
                noItalic(pendingLine),
                noItalic(
                    Component.text(
                        "解除済み実績: ${profile.unlockedAchievements.size} / ${definitions.size}",
                        NamedTextColor.LIGHT_PURPLE,
                    ),
                ),
            ),
        )
        head.itemMeta = headMeta
        inventory.setItem(ProfileGuiState.MAIN_SLOT_PROFILE, head)

        inventory.setItem(
            ProfileGuiState.MAIN_SLOT_ACHIEVEMENTS,
            createButton(
                material = Material.NETHER_STAR,
                name = Component.text(
                    "実績一覧 (${profile.unlockedAchievements.size} / ${definitions.size})",
                    NamedTextColor.LIGHT_PURPLE,
                ),
                lore =
                listOf(
                    Component.text("解除済み・未達成の実績を確認できます。", NamedTextColor.GRAY),
                    Component.empty(),
                    Component.text("▶ 左クリック: 実績一覧を開く", NamedTextColor.YELLOW),
                ),
            ),
        )

        val deliverablesProvider = service.getDeliverablesGuiProvider()
        inventory.setItem(
            ProfileGuiState.MAIN_SLOT_DELIVERABLES,
            if (deliverablesProvider != null) {
                createButton(
                    material = Material.CHEST,
                    name = deliverablesProvider.buttonTitleProvider(player.uniqueId),
                    lore = deliverablesProvider.buttonLoreProvider(player.uniqueId),
                )
            } else {
                createButton(
                    material = Material.CHEST,
                    name = Component.text("王国納品図鑑 ($deliverablesCount 種)", NamedTextColor.GREEN),
                    lore =
                    listOf(
                        Component.text("王国納品用チェストを閉じると自動回収され、", NamedTextColor.GRAY),
                        Component.text("約 $minDuration 〜 $maxDuration 後に報酬が反映されます。", NamedTextColor.GRAY),
                        Component.empty(),
                        Component.text("▶ 左クリック: 王国納品図鑑を開く", NamedTextColor.YELLOW),
                    ),
                )
            },
        )

        for ((slot, shortcut) in ProfileGuiState.shortcutSlots(shortcuts.size).zip(shortcuts)) {
            inventory.setItem(
                slot,
                createButton(
                    material = shortcut.icon,
                    name = shortcut.title,
                    lore = shortcut.loreProvider(player.uniqueId),
                ),
            )
        }

        inventory.setItem(
            closeSlot,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: メニューを閉じる", NamedTextColor.YELLOW)),
            ),
        )

        return inventory
    }

    private fun buildAchievementsInventory(player: Player, requestedPage: Int): Inventory {
        val definitions = service.getAchievementDefinitions().values.toList()
        val unlocked = service.getUnlockedAchievements(player.uniqueId)
        val totalPages = ProfileGuiState.totalPages(definitions.size)
        val page = ProfileGuiState.clampPage(requestedPage, totalPages)

        val holder = ProfileGuiHolder(ProfileScreen.Achievements(page))
        val inventory =
            Bukkit.createInventory(
                holder,
                ProfileGuiState.LIST_SIZE,
                noItalic(Component.text("実績一覧 (${page + 1}/$totalPages)", NamedTextColor.LIGHT_PURPLE)),
            )
        holder.bind(inventory)

        if (definitions.isEmpty()) {
            inventory.setItem(
                ProfileGuiState.LIST_EMPTY_SLOT,
                createButton(
                    material = Material.PAPER,
                    name = Component.text("実績はまだ登録されていません", NamedTextColor.YELLOW),
                    lore = listOf(Component.text("今後のアップデートで追加されます。", NamedTextColor.GRAY)),
                ),
            )
        } else {
            val pageItems = ProfileGuiState.pageSlice(definitions, page)
            for ((index, def) in pageItems.withIndex()) {
                val isUnlocked = unlocked.contains(def.id)
                val item = ItemStack(if (isUnlocked) Material.EMERALD else Material.GRAY_DYE, 1)
                val meta = item.itemMeta
                if (isUnlocked) {
                    meta.setEnchantmentGlintOverride(true)
                    meta.displayName(noItalic(Component.text("[達成] ${def.name}", NamedTextColor.GREEN)))
                    meta.lore(
                        listOf(
                            noItalic(Component.text(def.description, NamedTextColor.GRAY)),
                            noItalic(Component.text("状態: 解除済み", NamedTextColor.GREEN)),
                        ),
                    )
                } else {
                    meta.displayName(noItalic(Component.text("[未達成] ${def.name}", NamedTextColor.GRAY)))
                    meta.lore(
                        listOf(
                            noItalic(Component.text(def.description, NamedTextColor.GRAY)),
                            noItalic(Component.text("状態: 未解除", NamedTextColor.DARK_GRAY)),
                        ),
                    )
                }
                item.itemMeta = meta
                inventory.setItem(index, item)
            }
        }

        val unlockedCount = definitions.count { unlocked.contains(it.id) }
        val percent =
            if (definitions.isEmpty()) {
                0
            } else {
                ((unlockedCount.toDouble() / definitions.size.toDouble()) * 100.0).roundToInt()
            }

        applyNavigationBar(
            inventory = inventory,
            page = page,
            totalPages = totalPages,
            infoItem =
            createButton(
                material = Material.BOOK,
                name = Component.text("実績進捗", NamedTextColor.LIGHT_PURPLE),
                lore =
                listOf(
                    Component.text(
                        "解除済み: $unlockedCount / ${definitions.size} ($percent%)",
                        NamedTextColor.YELLOW,
                    ),
                    Component.text("納品や追加コンテンツで解除されます。", NamedTextColor.GRAY),
                ),
            ),
        )

        return inventory
    }

    private fun buildDeliverablesInventory(requestedPage: Int): Inventory {
        val config = service.getConfig()
        val entries = config.vanillaItemPoints.entries.toList()
        val totalPages = ProfileGuiState.totalPages(entries.size)
        val page = ProfileGuiState.clampPage(requestedPage, totalPages)

        val holder = ProfileGuiHolder(ProfileScreen.Deliverables(page))
        val inventory =
            Bukkit.createInventory(
                holder,
                ProfileGuiState.LIST_SIZE,
                noItalic(Component.text("王国納品図鑑 (${page + 1}/$totalPages)", NamedTextColor.GREEN)),
            )
        holder.bind(inventory)

        if (entries.isEmpty()) {
            inventory.setItem(
                ProfileGuiState.LIST_EMPTY_SLOT,
                createButton(
                    material = Material.PAPER,
                    name = Component.text("納品対象アイテムがありません", NamedTextColor.YELLOW),
                    lore = listOf(Component.text("config.yml の delivery.items を確認してください。", NamedTextColor.GRAY)),
                ),
            )
        } else {
            val pageItems = ProfileGuiState.pageSlice(entries, page)
            for ((index, entry) in pageItems.withIndex()) {
                val material = entry.key
                val unitPoints = entry.value
                val item = ItemStack(material, 1)
                val meta = item.itemMeta
                meta.displayName(noItalic(Component.translatable(material.translationKey(), NamedTextColor.WHITE)))

                val lore = mutableListOf(noItalic(Component.text("納品報酬: +$unitPoints G / 1個", NamedTextColor.GOLD)))
                val maxStack = material.maxStackSize
                if (maxStack > 1) {
                    lore.add(
                        noItalic(
                            Component.text(
                                "1スタック(${maxStack}個): +${unitPoints * maxStack.toLong()} G",
                                NamedTextColor.YELLOW,
                            ),
                        ),
                    )
                }
                lore.add(noItalic(Component.text("王国納品用チェストに入れて閉じると納品されます。", NamedTextColor.GRAY)))
                meta.lore(lore)
                item.itemMeta = meta
                inventory.setItem(index, item)
            }
        }

        val minDuration = WorldCoreService.formatRemainingDuration(config.minDelaySeconds)
        val maxDuration = WorldCoreService.formatRemainingDuration(config.maxDelaySeconds)
        val feePercent = (config.reviveFeeRate * 100.0).roundToInt()

        applyNavigationBar(
            inventory = inventory,
            page = page,
            totalPages = totalPages,
            infoItem =
            createButton(
                material = Material.BOOK,
                name = Component.text("納品ルール", NamedTextColor.GOLD),
                lore =
                listOf(
                    Component.text("報酬反映まで: $minDuration 〜 $maxDuration", NamedTextColor.YELLOW),
                    Component.text("死亡時蘇生代: 所持ゴールドの $feePercent%", NamedTextColor.RED),
                    Component.text("追加チェスト作成: /deliv（チェスト+コンパス）", NamedTextColor.AQUA),
                    Component.text("※カスタム魚などの特殊アイテムも納品できます。", NamedTextColor.GRAY),
                ),
            ),
        )

        return inventory
    }

    private fun applyNavigationBar(inventory: Inventory, page: Int, totalPages: Int, infoItem: ItemStack) {
        val filler = createFiller()
        for (slot in ProfileGuiState.LIST_SLOT_BACK until ProfileGuiState.LIST_SIZE) {
            inventory.setItem(slot, filler)
        }

        inventory.setItem(
            ProfileGuiState.LIST_SLOT_BACK,
            createButton(
                material = Material.ARROW,
                name = Component.text("メインへ戻る", NamedTextColor.YELLOW),
                lore = listOf(Component.text("▶ 左クリック: プロフィールへ戻る", NamedTextColor.YELLOW)),
            ),
        )

        val hasPrev = page > 0
        inventory.setItem(
            ProfileGuiState.LIST_SLOT_PREV,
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
            ProfileGuiState.LIST_SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: メニューを閉じる", NamedTextColor.YELLOW)),
            ),
        )

        val hasNext = page + 1 < totalPages
        inventory.setItem(
            ProfileGuiState.LIST_SLOT_NEXT,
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

        inventory.setItem(ProfileGuiState.LIST_SLOT_INFO, infoItem)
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

    private fun playSound(player: Player, sound: GuiSound) {
        val bukkitSound =
            when (sound) {
                GuiSound.CLICK -> Sound.UI_BUTTON_CLICK
                GuiSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }
}
