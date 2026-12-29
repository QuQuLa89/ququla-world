package com.ququla89.ququlaworld.core.gui

import com.ququla89.ququlaworld.core.service.DonationResult
import com.ququla89.ququlaworld.core.service.MedalPurchaseResult
import com.ququla89.ququlaworld.core.service.RankUpgradeResult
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
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import org.bukkit.plugin.Plugin
import java.util.Locale
import kotlin.math.roundToInt

class ProfileGui(
    private val plugin: Plugin,
    private val service: WorldCoreService,
    private val onBadgeChanged: (Player) -> Unit = {},
) : Listener {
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
                is ProfileScreen.Nobility -> buildNobilityInventory(player, screen.confirmUpgrade)
                is ProfileScreen.Medals -> buildMedalsInventory(player, screen.page, screen.confirmingMedalId)
                is ProfileScreen.Donation -> buildDonationInventory(player, screen.confirmAmount)
            }
        player.openInventory(inventory)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? ProfileGuiHolder ?: return
        event.isCancelled = true
        if (event.click != ClickType.LEFT) return
        if (holder.actionConsumed) return

        val player = event.whoClicked as? Player ?: return
        val config = service.getConfig()
        val medals = config.medals
        val ownedMedals = if (holder.screen is ProfileScreen.Medals) {
            service.getOwnedMedals(
                player.uniqueId,
            )
        } else {
            emptySet()
        }
        val equippedMedalId =
            if (holder.screen is ProfileScreen.Medals) service.getEquippedMedal(player.uniqueId)?.id else null
        val medalIdsOnPage =
            if (holder.screen is ProfileScreen.Medals) {
                ProfileGuiState.pageSlice(medals, holder.screen.page).map { it.id }
            } else {
                emptyList()
            }
        val totalItems =
            when (holder.screen) {
                ProfileScreen.Main -> 0
                is ProfileScreen.Achievements -> service.getAchievementDefinitions().size
                is ProfileScreen.Deliverables -> config.vanillaItemPoints.size
                is ProfileScreen.Nobility -> config.nobilityRanks.size
                is ProfileScreen.Medals -> medals.size
                is ProfileScreen.Donation -> config.donation.presetAmounts.size
            }
        val canUpgradeNobility =
            if (holder.screen is ProfileScreen.Nobility) {
                val next = service.getNextNobilityRank(player.uniqueId)
                next != null && service.getPoints(player.uniqueId) >= next.cost
            } else {
                false
            }

        val playerPoints =
            if (holder.screen is ProfileScreen.Medals || holder.screen is ProfileScreen.Donation) {
                service.getPoints(player.uniqueId)
            } else {
                Long.MAX_VALUE
            }
        val medalCostsById =
            if (holder.screen is ProfileScreen.Medals) {
                medals.associate { it.id to it.cost }
            } else {
                emptyMap()
            }

        when (
            val action =
                ProfileGuiState.resolveClick(
                    screen = holder.screen,
                    rawSlot = event.rawSlot,
                    totalItemsForList = totalItems,
                    shortcutCount = holder.shortcutIds.size,
                    medalIdsOnPage = medalIdsOnPage,
                    ownedMedals = ownedMedals,
                    equippedMedalId = equippedMedalId,
                    canUpgradeNobility = canUpgradeNobility,
                    donationPresetAmounts = config.donation.presetAmounts,
                    playerPoints = playerPoints,
                    medalCostsById = medalCostsById,
                )
        ) {
            is GuiAction.Open -> {
                holder.actionConsumed = true
                playSound(player, action.sound)
                reopenNextTick(player, action.screen)
            }

            is GuiAction.TriggerShortcut -> {
                val shortcutId = holder.shortcutIds.getOrNull(action.index) ?: return
                holder.actionConsumed = true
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

            GuiAction.UpgradeNobility -> {
                holder.actionConsumed = true
                handleUpgradeNobility(player)
            }

            is GuiAction.PurchaseMedal -> {
                holder.actionConsumed = true
                handlePurchaseMedal(
                    player,
                    action.medalId,
                    (holder.screen as? ProfileScreen.Medals)?.page ?: 0,
                )
            }

            is GuiAction.EquipMedal -> {
                holder.actionConsumed = true
                handleEquipMedal(
                    player,
                    action.medalId,
                    (holder.screen as? ProfileScreen.Medals)?.page ?: 0,
                )
            }

            is GuiAction.Donate -> {
                holder.actionConsumed = true
                handleDonate(player, action.amount)
            }

            GuiAction.Close -> {
                holder.actionConsumed = true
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

    private fun handleUpgradeNobility(player: Player) {
        when (val result = service.upgradeNobilityRank(player.uniqueId, player.name)) {
            is RankUpgradeResult.Success -> {
                onBadgeChanged(player)
                player.playSound(player.location, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f)
                player.sendMessage(
                    Component.text(
                        "おめでとうございます！「${result.rank.name}」へ昇格しました！（残り: ${result.newBalance} G）",
                        result.rank.textColor,
                    ),
                )
                plugin.server.broadcast(
                    Component
                        .text("【王国公告】 ", NamedTextColor.GOLD)
                        .append(Component.text(player.name, NamedTextColor.WHITE))
                        .append(Component.text(" さんが「", NamedTextColor.YELLOW))
                        .append(Component.text(result.rank.name, result.rank.textColor))
                        .append(Component.text("」へ昇格しました！", NamedTextColor.YELLOW)),
                )
            }

            is RankUpgradeResult.InsufficientPoints -> {
                playSound(player, GuiSound.DENY)
                player.sendMessage(
                    Component.text(
                        "ゴールドが不足しています。（所持: ${result.currentBalance} G / 必要: ${result.required} G）",
                        NamedTextColor.RED,
                    ),
                )
            }

            RankUpgradeResult.AlreadyMaxRank -> {
                playSound(player, GuiSound.DENY)
                player.sendMessage(Component.text("すでに最高位の爵位に到達しています。", NamedTextColor.YELLOW))
            }

            RankUpgradeResult.RetryNeeded -> {
                playSound(player, GuiSound.DENY)
                player.sendMessage(Component.text("爵位状態が更新されました。もう一度お試しください。", NamedTextColor.YELLOW))
            }
        }
        reopenNextTick(player, ProfileScreen.Nobility(confirmUpgrade = false))
    }

    private fun handlePurchaseMedal(player: Player, medalId: String, page: Int) {
        when (val result = service.purchaseMedal(player.uniqueId, medalId, player.name)) {
            is MedalPurchaseResult.Success -> {
                service.equipMedal(player.uniqueId, medalId)
                onBadgeChanged(player)
                player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f)
                player.sendMessage(
                    Component.text(
                        "勲章「${result.medal.symbol} ${result.medal.name}」を購入し装備しました！（残り: ${result.newBalance} G）",
                        result.medal.textColor,
                    ),
                )
            }

            is MedalPurchaseResult.InsufficientPoints -> {
                playSound(player, GuiSound.DENY)
                player.sendMessage(
                    Component.text(
                        "ゴールドが不足しています。（所持: ${result.currentBalance} G / 必要: ${result.required} G）",
                        NamedTextColor.RED,
                    ),
                )
            }

            MedalPurchaseResult.AlreadyOwned -> {
                playSound(player, GuiSound.DENY)
                player.sendMessage(Component.text("その勲章はすでに所持しています。", NamedTextColor.YELLOW))
            }

            MedalPurchaseResult.NotFound -> {
                playSound(player, GuiSound.DENY)
                player.sendMessage(Component.text("指定された勲章が見つかりませんでした。", NamedTextColor.RED))
            }
        }
        reopenNextTick(player, ProfileScreen.Medals(page = page, confirmingMedalId = null))
    }

    private fun handleEquipMedal(player: Player, medalId: String?, page: Int) {
        val ok = service.equipMedal(player.uniqueId, medalId)
        if (!ok) {
            playSound(player, GuiSound.DENY)
            player.sendMessage(Component.text("その勲章はまだ所持していません。", NamedTextColor.RED))
        } else {
            onBadgeChanged(player)
            player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.1f)
            if (medalId == null) {
                player.sendMessage(Component.text("勲章の装備を外しました。", NamedTextColor.GRAY))
            } else {
                val medal = service.getConfig().medals.firstOrNull { it.id == medalId }
                val label = medal?.let { "${it.symbol} ${it.name}" } ?: medalId
                player.sendMessage(
                    Component.text("勲章「$label」を装備しました！", medal?.textColor ?: NamedTextColor.GOLD),
                )
            }
        }
        reopenNextTick(player, ProfileScreen.Medals(page = page, confirmingMedalId = null))
    }

    private fun handleDonate(player: Player, amount: Long) {
        when (val result = service.donateToKingdom(player.uniqueId, player.name, amount)) {
            is DonationResult.Success -> {
                player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.15f)
                player.sendMessage(
                    Component.text(
                        "王室金庫へ ${result.donatedAmount} G を寄付しました！（累計: ${result.playerTotalDonated} G / 残り: ${result.newBalance} G）",
                        NamedTextColor.GREEN,
                    ),
                )
                if (result.eventTriggeredCount > 0) {
                    val remText = WorldCoreService.formatRemainingDuration(result.eventRemainingSeconds)
                    val bonusPct = (service.getConfig().donation.deliveryBonusRate * 100.0).roundToInt()
                    for (online in plugin.server.onlinePlayers) {
                        online.playSound(online.location, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.1f)
                    }
                    plugin.server.broadcast(
                        Component.text(
                            "【王国公告】 王室金庫の目標額を達成！ 「${result.eventName}」（納品報酬 +$bonusPct%）が開催/延長されました！（残り: $remText）",
                            NamedTextColor.GOLD,
                        ),
                    )
                }
            }

            is DonationResult.InsufficientPoints -> {
                playSound(player, GuiSound.DENY)
                player.sendMessage(
                    Component.text(
                        "ゴールドが不足しています。（所持: ${result.currentBalance} G / 寄付額: ${result.required} G）",
                        NamedTextColor.RED,
                    ),
                )
            }

            DonationResult.InvalidAmount -> {
                playSound(player, GuiSound.DENY)
                player.sendMessage(Component.text("寄付額が不正です。", NamedTextColor.RED))
            }
        }
        reopenNextTick(player, ProfileScreen.Donation(confirmAmount = null))
    }

    private fun reopenNextTick(player: Player, screen: ProfileScreen) {
        plugin.server.scheduler.runTask(
            plugin,
            Runnable {
                if (player.isOnline && player.openInventory.topInventory.holder is ProfileGuiHolder) {
                    open(player, screen)
                }
            },
        )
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
        val badge = service.getDisplayBadge(player.uniqueId)
        val totalDonated = service.getPlayerTotalDonated(player.uniqueId)
        val fund = service.getKingdomFundStatus()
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

        val medalLabel = badge.equippedMedal?.let { "${it.symbol} ${it.name}" } ?: "未装備"
        val head = ItemStack(Material.PLAYER_HEAD, 1)
        val headMeta = head.itemMeta as SkullMeta
        headMeta.owningPlayer = player
        headMeta.displayName(noItalic(Component.text("${player.name} の王国プロフィール", NamedTextColor.GOLD)))
        headMeta.lore(
            listOf(
                noItalic(Component.text("爵位: ${badge.rank.name}", badge.rank.textColor)),
                noItalic(Component.text("装備中の勲章: $medalLabel", badge.equippedMedal?.textColor ?: NamedTextColor.GRAY)),
                noItalic(Component.text("所持ゴールド: ${profile.points} G", NamedTextColor.YELLOW)),
                noItalic(Component.text("累計寄付額: $totalDonated G", NamedTextColor.GREEN)),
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

        val nextRank = service.getNextNobilityRank(player.uniqueId)
        inventory.setItem(
            ProfileGuiState.MAIN_SLOT_NOBILITY,
            createButton(
                material = Material.GOLDEN_HELMET,
                name = Component.text("王国の爵位 (現在: ${badge.rank.name})", NamedTextColor.GOLD),
                lore =
                listOf(
                    if (nextRank != null) {
                        Component.text("次の爵位: ${nextRank.name} (${nextRank.cost} G)", NamedTextColor.AQUA)
                    } else {
                        Component.text("最高位の爵位に到達済みです。", NamedTextColor.GREEN)
                    },
                    Component.text("チャットとTABに爵位が表示され、微少な蘇生割引が得られます。", NamedTextColor.GRAY),
                    Component.empty(),
                    Component.text("▶ 左クリック: 爵位画面を開く", NamedTextColor.YELLOW),
                ),
            ),
        )

        val ownedCount = service.getOwnedMedals(player.uniqueId).size
        inventory.setItem(
            ProfileGuiState.MAIN_SLOT_MEDALS,
            createButton(
                material = Material.GOLD_INGOT,
                name = Component.text("王室勲章 ($ownedCount / ${config.medals.size})", NamedTextColor.YELLOW),
                lore =
                listOf(
                    Component.text("装備中: $medalLabel", badge.equippedMedal?.textColor ?: NamedTextColor.GRAY),
                    Component.text("Gで購入してチャット・TABに記号を表示できます。", NamedTextColor.GRAY),
                    Component.empty(),
                    Component.text("▶ 左クリック: 勲章一覧を開く", NamedTextColor.YELLOW),
                ),
            ),
        )

        val eventLine =
            if (fund.isEventActive) {
                val rem = WorldCoreService.formatRemainingDuration(fund.eventRemainingSeconds)
                Component.text("開催中: ${fund.eventName} (残り $rem)", NamedTextColor.GOLD)
            } else {
                Component.text("王室金庫: ${fund.currentPool} / ${fund.goalPoints} G", NamedTextColor.GREEN)
            }
        inventory.setItem(
            ProfileGuiState.MAIN_SLOT_DONATION,
            createButton(
                material = Material.EMERALD,
                name = Component.text("王国への寄付", NamedTextColor.GREEN),
                lore =
                listOf(
                    eventLine,
                    Component.text("目標額達成で「${fund.eventName}」（納品報酬+10%）が発動！", NamedTextColor.GRAY),
                    Component.empty(),
                    Component.text("▶ 左クリック: 寄付画面を開く", NamedTextColor.YELLOW),
                ),
            ),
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

    private fun buildNobilityInventory(player: Player, confirmUpgrade: Boolean): Inventory {
        val ranks = service.getConfig().nobilityRanks
        val currentRank = service.getNobilityRank(player.uniqueId)
        val nextRank = service.getNextNobilityRank(player.uniqueId)
        val balance = service.getPoints(player.uniqueId)

        val holder = ProfileGuiHolder(ProfileScreen.Nobility(confirmUpgrade))
        val inventory =
            Bukkit.createInventory(
                holder,
                ProfileGuiState.LIST_SIZE,
                noItalic(Component.text("王国の爵位", NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        val filler = createFiller()
        for (slot in 0 until ProfileGuiState.LIST_SIZE) {
            inventory.setItem(slot, filler)
        }

        for ((index, rank) in ranks.take(9).withIndex()) {
            val isAchieved = rank.level <= currentRank.level
            val isCurrent = rank.level == currentRank.level
            val isNext = nextRank != null && rank.level == nextRank.level
            val mat =
                when {
                    isCurrent -> Material.GOLDEN_HELMET
                    isAchieved -> Material.LIME_DYE
                    isNext -> Material.GOLD_NUGGET
                    else -> Material.GRAY_DYE
                }
            val statusText =
                when {
                    isCurrent -> Component.text("状態: 現在の爵位", NamedTextColor.GOLD)
                    isAchieved -> Component.text("状態: 達成済み", NamedTextColor.GREEN)
                    isNext -> Component.text("状態: 次の昇格先", NamedTextColor.YELLOW)
                    else -> Component.text("状態: 未到達", NamedTextColor.DARK_GRAY)
                }
            val discountText = formatDiscountText(rank.reviveFeeDiscount)
            val item =
                createButton(
                    material = mat,
                    name = Component.text("[${rank.name}] (Lv.${rank.level})", rank.textColor),
                    lore =
                    listOf(
                        Component.text("昇格費用: ${rank.cost} G", NamedTextColor.YELLOW),
                        Component.text("蘇生代割引: $discountText", NamedTextColor.AQUA),
                        statusText,
                    ),
                )
            if (isCurrent) {
                item.editMeta { it.setEnchantmentGlintOverride(true) }
            }
            inventory.setItem(index, item)
        }

        inventory.setItem(
            ProfileGuiState.NOBILITY_SLOT_CURRENT,
            createButton(
                material = Material.BOOK,
                name = Component.text("現在の爵位: ${currentRank.name}", currentRank.textColor),
                lore =
                listOf(
                    Component.text("所持ゴールド: $balance G", NamedTextColor.YELLOW),
                    Component.text("蘇生代割引: ${formatDiscountText(currentRank.reviveFeeDiscount)}", NamedTextColor.AQUA),
                    Component.text("チャット・TAB表示: [${currentRank.name}]", currentRank.textColor),
                ),
            ),
        )

        val upgradeItem =
            when {
                nextRank == null ->
                    createButton(
                        material = Material.EMERALD_BLOCK,
                        name = Component.text("最高位到達済み", NamedTextColor.GREEN),
                        lore = listOf(Component.text("これ以上の昇格はありません。", NamedTextColor.GRAY)),
                    )

                balance < nextRank.cost ->
                    createButton(
                        material = Material.RED_STAINED_GLASS_PANE,
                        name = Component.text("昇格不可: ゴールド不足", NamedTextColor.RED),
                        lore =
                        listOf(
                            Component.text("必要: ${nextRank.cost} G / 所持: $balance G", NamedTextColor.YELLOW),
                            Component.text("あと ${nextRank.cost - balance} G 必要です。", NamedTextColor.GRAY),
                        ),
                    )

                confirmUpgrade ->
                    createButton(
                        material = Material.LIME_CONCRETE,
                        name = Component.text("【確認】${nextRank.name} へ昇格する", NamedTextColor.GREEN),
                        lore =
                        listOf(
                            Component.text("${nextRank.cost} G を消費して昇格します。", NamedTextColor.YELLOW),
                            Component.text("昇格するとサーバー全体に公告されます。", NamedTextColor.GRAY),
                            Component.empty(),
                            Component.text("▶ 左クリック: 昇格を確定する", NamedTextColor.GREEN),
                            Component.text("▶ 他をクリック: キャンセル", NamedTextColor.GRAY),
                        ),
                    )

                else ->
                    createButton(
                        material = Material.GOLD_BLOCK,
                        name = Component.text("${nextRank.name} へ昇格 (${nextRank.cost} G)", NamedTextColor.GOLD),
                        lore =
                        listOf(
                            Component.text("所持ゴールド: $balance G", NamedTextColor.YELLOW),
                            Component.text(
                                "特典: 蘇生代割引 ${formatDiscountText(nextRank.reviveFeeDiscount)}",
                                NamedTextColor.AQUA,
                            ),
                            Component.empty(),
                            Component.text("▶ 左クリック: 確認画面へ進む", NamedTextColor.YELLOW),
                        ),
                    )
            }
        inventory.setItem(ProfileGuiState.NOBILITY_SLOT_UPGRADE, upgradeItem)

        inventory.setItem(
            ProfileGuiState.NOBILITY_SLOT_NEXT,
            if (nextRank != null) {
                createButton(
                    material = Material.NETHER_STAR,
                    name = Component.text("次の爵位: ${nextRank.name}", nextRank.textColor),
                    lore =
                    listOf(
                        Component.text("費用: ${nextRank.cost} G", NamedTextColor.YELLOW),
                        Component.text("蘇生代割引: ${formatDiscountText(nextRank.reviveFeeDiscount)}", NamedTextColor.AQUA),
                        Component.text("チャット・TAB表示: [${nextRank.name}]", nextRank.textColor),
                    ),
                )
            } else {
                createButton(
                    material = Material.NETHER_STAR,
                    name = Component.text("頂点に君臨", NamedTextColor.GOLD),
                    lore = listOf(Component.text("王国の最高爵位を保持しています。", NamedTextColor.GRAY)),
                )
            },
        )

        applySimpleBottomBar(
            inventory = inventory,
            infoItem =
            createButton(
                material = Material.PAPER,
                name = Component.text("爵位ルール", NamedTextColor.GOLD),
                lore =
                listOf(
                    Component.text("・1段階ずつ順番に G で昇格します。", NamedTextColor.GRAY),
                    Component.text("・昇格後の降格はありません。", NamedTextColor.GRAY),
                    Component.text("・効果は控えめな蘇生代割引のみです。", NamedTextColor.GRAY),
                ),
            ),
        )
        return inventory
    }

    private fun buildMedalsInventory(player: Player, requestedPage: Int, confirmingMedalId: String?): Inventory {
        val medals = service.getConfig().medals
        val owned = service.getOwnedMedals(player.uniqueId)
        val equippedId = service.getEquippedMedal(player.uniqueId)?.id
        val balance = service.getPoints(player.uniqueId)
        val totalPages = ProfileGuiState.totalPages(medals.size)
        val page = ProfileGuiState.clampPage(requestedPage, totalPages)

        val holder = ProfileGuiHolder(ProfileScreen.Medals(page, confirmingMedalId))
        val inventory =
            Bukkit.createInventory(
                holder,
                ProfileGuiState.LIST_SIZE,
                noItalic(Component.text("王室勲章 (${page + 1}/$totalPages)", NamedTextColor.YELLOW)),
            )
        holder.bind(inventory)

        if (medals.isEmpty()) {
            inventory.setItem(
                ProfileGuiState.LIST_EMPTY_SLOT,
                createButton(
                    material = Material.PAPER,
                    name = Component.text("購入できる勲章がありません", NamedTextColor.YELLOW),
                    lore = listOf(Component.text("config.yml の medals を確認してください。", NamedTextColor.GRAY)),
                ),
            )
        } else {
            val pageItems = ProfileGuiState.pageSlice(medals, page)
            for ((index, medal) in pageItems.withIndex()) {
                val isOwned = owned.contains(medal.id)
                val isEquipped = medal.id == equippedId
                val isConfirming = !isOwned && confirmingMedalId == medal.id
                val canAfford = balance >= medal.cost

                val displayMaterial = if (isConfirming) Material.LIME_CONCRETE else medal.icon
                val lore = mutableListOf(Component.text(medal.description, NamedTextColor.GRAY))
                when {
                    isEquipped -> {
                        lore.add(Component.text("状態: 装備中", NamedTextColor.GREEN))
                        lore.add(Component.empty())
                        lore.add(Component.text("▶ 左クリック: 装備を外す", NamedTextColor.YELLOW))
                    }

                    isOwned -> {
                        lore.add(Component.text("状態: 所持済み", NamedTextColor.AQUA))
                        lore.add(Component.empty())
                        lore.add(Component.text("▶ 左クリック: この勲章を装備する", NamedTextColor.YELLOW))
                    }

                    isConfirming -> {
                        lore.add(Component.text("価格: ${medal.cost} G (所持: $balance G)", NamedTextColor.YELLOW))
                        lore.add(Component.empty())
                        lore.add(Component.text("▶ もう一度左クリック: 購入を確定する", NamedTextColor.GREEN))
                    }

                    canAfford -> {
                        lore.add(Component.text("価格: ${medal.cost} G (所持: $balance G)", NamedTextColor.YELLOW))
                        lore.add(Component.empty())
                        lore.add(Component.text("▶ 左クリック: 購入確認へ進む", NamedTextColor.YELLOW))
                    }

                    else -> {
                        lore.add(
                            Component.text("価格: ${medal.cost} G (不足: ${medal.cost - balance} G)", NamedTextColor.RED),
                        )
                        lore.add(Component.text("ゴールドが不足しています。", NamedTextColor.GRAY))
                    }
                }
                val title =
                    if (isConfirming) {
                        Component.text("【購入確認】${medal.symbol} ${medal.name}", NamedTextColor.GREEN)
                    } else {
                        Component.text("${medal.symbol} ${medal.name}", medal.textColor)
                    }
                val item = createButton(displayMaterial, title, lore)
                if (isEquipped) {
                    item.editMeta { it.setEnchantmentGlintOverride(true) }
                }
                inventory.setItem(index, item)
            }
        }

        applyNavigationBar(
            inventory = inventory,
            page = page,
            totalPages = totalPages,
            infoItem =
            createButton(
                material = Material.BOOK,
                name = Component.text("勲章ルール", NamedTextColor.YELLOW),
                lore =
                listOf(
                    Component.text("所持数: ${owned.size} / ${medals.size}", NamedTextColor.YELLOW),
                    Component.text("・勲章は買い切りで1つ装備できます。", NamedTextColor.GRAY),
                    Component.text("・チャットとTABに記号が表示されます。", NamedTextColor.GRAY),
                    Component.text("・バフ効果はありません（名誉枠）。", NamedTextColor.GRAY),
                ),
            ),
        )

        inventory.setItem(
            ProfileGuiState.LIST_SLOT_UNEQUIP_MEDAL,
            if (equippedId != null) {
                createButton(
                    material = Material.MILK_BUCKET,
                    name = Component.text("勲章の装備を外す", NamedTextColor.YELLOW),
                    lore = listOf(Component.text("▶ 左クリック: 非表示にする", NamedTextColor.YELLOW)),
                )
            } else {
                createButton(
                    material = Material.GRAY_STAINED_GLASS_PANE,
                    name = Component.text("勲章は未装備です", NamedTextColor.DARK_GRAY),
                    lore = listOf(Component.text("所持済みの勲章を選んで装備できます。", NamedTextColor.GRAY)),
                )
            },
        )
        return inventory
    }

    private fun buildDonationInventory(player: Player, confirmAmount: Long?): Inventory {
        val config = service.getConfig()
        val fund = service.getKingdomFundStatus()
        val balance = service.getPoints(player.uniqueId)
        val selfTotal = service.getPlayerTotalDonated(player.uniqueId)
        val topDonors = service.getTopDonors(5)
        val bonusPct = (fund.deliveryBonusRate * 100.0).roundToInt()

        val holder = ProfileGuiHolder(ProfileScreen.Donation(confirmAmount))
        val inventory =
            Bukkit.createInventory(
                holder,
                ProfileGuiState.LIST_SIZE,
                noItalic(Component.text("王国への寄付", NamedTextColor.GREEN)),
            )
        holder.bind(inventory)

        val filler = createFiller()
        for (slot in 0 until ProfileGuiState.LIST_SIZE) {
            inventory.setItem(slot, filler)
        }

        val percent = ((fund.currentPool.toDouble() / fund.goalPoints.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        inventory.setItem(
            ProfileGuiState.DONATION_SLOT_FUND,
            createButton(
                material = Material.GOLD_BLOCK,
                name = Component.text("王室金庫ゲージ ($percent%)", NamedTextColor.GOLD),
                lore =
                listOf(
                    Component.text("現在: ${fund.currentPool} / ${fund.goalPoints} G", NamedTextColor.YELLOW),
                    Component.text("累計寄付総額: ${fund.lifetimeTotal} G", NamedTextColor.AQUA),
                    if (fund.isEventActive) {
                        val rem = WorldCoreService.formatRemainingDuration(fund.eventRemainingSeconds)
                        Component.text("開催中: ${fund.eventName} (残り $rem)", NamedTextColor.GREEN)
                    } else {
                        Component.text("目標達成で「${fund.eventName}」発動！", NamedTextColor.GRAY)
                    },
                ),
            ),
        )

        for ((index, slot) in ProfileGuiState.DONATION_PRESET_SLOTS.withIndex()) {
            val amount = config.donation.presetAmounts.getOrNull(index) ?: continue
            val isConfirming = confirmAmount == amount
            val canAfford = balance >= amount
            val item =
                when {
                    isConfirming ->
                        createButton(
                            material = Material.LIME_CONCRETE,
                            name = Component.text("【確認】$amount G を寄付する", NamedTextColor.GREEN),
                            lore =
                            listOf(
                                Component.text("所持ゴールド: $balance G", NamedTextColor.YELLOW),
                                Component.empty(),
                                Component.text("▶ もう一度左クリック: 寄付を確定", NamedTextColor.GREEN),
                                Component.text("▶ 他をクリック: キャンセル", NamedTextColor.GRAY),
                            ),
                        )

                    canAfford ->
                        createButton(
                            material = Material.EMERALD,
                            name = Component.text("$amount G を寄付", NamedTextColor.GREEN),
                            lore =
                            listOf(
                                Component.text("所持ゴールド: $balance G", NamedTextColor.YELLOW),
                                Component.empty(),
                                Component.text("▶ 左クリック: 寄付確認へ進む", NamedTextColor.YELLOW),
                            ),
                        )

                    else ->
                        createButton(
                            material = Material.RED_STAINED_GLASS_PANE,
                            name = Component.text("$amount G を寄付 (残高不足)", NamedTextColor.RED),
                            lore =
                            listOf(
                                Component.text("所持ゴールド: $balance G", NamedTextColor.YELLOW),
                                Component.text("あと ${amount - balance} G 必要です。", NamedTextColor.GRAY),
                            ),
                        )
                }
            inventory.setItem(slot, item)
        }

        inventory.setItem(
            ProfileGuiState.DONATION_SLOT_SELF,
            createButton(
                material = Material.PAPER,
                name = Component.text("あなたの寄付実績", NamedTextColor.AQUA),
                lore =
                listOf(
                    Component.text("累計寄付額: $selfTotal G", NamedTextColor.GREEN),
                    Component.text("所持ゴールド: $balance G", NamedTextColor.YELLOW),
                ),
            ),
        )

        val rankingLore =
            if (topDonors.isEmpty()) {
                listOf(Component.text("まだ寄付の記録がありません。", NamedTextColor.GRAY))
            } else {
                topDonors.mapIndexed { idx, entry ->
                    Component.text("${idx + 1}位 ${entry.playerName}: ${entry.totalDonated} G", NamedTextColor.YELLOW)
                }
            }
        inventory.setItem(
            ProfileGuiState.DONATION_SLOT_RANKING,
            createButton(
                material = Material.GOLDEN_APPLE,
                name = Component.text("寄付ランキング TOP5", NamedTextColor.GOLD),
                lore = rankingLore,
            ),
        )

        inventory.setItem(
            ProfileGuiState.DONATION_SLOT_EVENT,
            createButton(
                material = Material.BEACON,
                name = Component.text("イベント: ${fund.eventName}", NamedTextColor.LIGHT_PURPLE),
                lore =
                listOf(
                    Component.text("効果: 納品報酬 +$bonusPct%", NamedTextColor.GREEN),
                    Component.text("発動条件: 金庫ゲージが ${fund.goalPoints} G に到達", NamedTextColor.GRAY),
                    Component.text(
                        "時間: ${WorldCoreService.formatRemainingDuration(config.donation.eventDurationSeconds)}（超過分は延長）",
                        NamedTextColor.GRAY,
                    ),
                ),
            ),
        )

        applySimpleBottomBar(
            inventory = inventory,
            infoItem =
            createButton(
                material = Material.BOOK,
                name = Component.text("寄付ルール", NamedTextColor.GREEN),
                lore =
                listOf(
                    Component.text("・寄付した G は戻せません。", NamedTextColor.GRAY),
                    Component.text("・全体で目標額を達成するとイベント発動！", NamedTextColor.GRAY),
                    Component.text("・開催中に再度達成すると残り時間が延長されます。", NamedTextColor.GRAY),
                ),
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

    private fun applySimpleBottomBar(inventory: Inventory, infoItem: ItemStack) {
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
        inventory.setItem(
            ProfileGuiState.LIST_SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: メニューを閉じる", NamedTextColor.YELLOW)),
            ),
        )
        inventory.setItem(ProfileGuiState.LIST_SLOT_INFO, infoItem)
    }

    private fun applyNavigationBar(inventory: Inventory, page: Int, totalPages: Int, infoItem: ItemStack) {
        applySimpleBottomBar(inventory, infoItem)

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
    }

    private fun formatDiscountText(discountRate: Double): String = if (discountRate <= 0.0) {
        "なし"
    } else {
        "-${String.format(Locale.ROOT, "%.1f", discountRate * 100.0)}%"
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
