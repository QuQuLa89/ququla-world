package com.ququla89.ququlaworld.beer.gui

import com.ququla89.ququlaworld.beer.item.CraftedBeerItem
import com.ququla89.ququlaworld.beer.listener.BrewingStillListener
import com.ququla89.ququlaworld.beer.service.AddBottleResult
import com.ququla89.ququlaworld.beer.service.AddIngredientResult
import com.ququla89.ququlaworld.beer.service.BrewingCalculator
import com.ququla89.ququlaworld.beer.service.StartBrewResult
import com.ququla89.ququlaworld.beer.service.WorldBeerService
import com.ququla89.ququlaworld.beer.storage.StillBatch
import com.ququla89.ququlaworld.beer.storage.StillBatchStatus
import com.ququla89.ququlaworld.beer.storage.StillPos
import com.ququla89.ququlaworld.core.service.WorldCoreService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.block.BrewingStand
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.PotionMeta
import org.bukkit.plugin.Plugin
import org.bukkit.potion.PotionType
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class StillGui(
    private val plugin: Plugin,
    private val service: WorldBeerService,
    private val craftedBeerItem: CraftedBeerItem,
    private val collectionGui: BeerCollectionGui,
    private val onReadyClaimed: (StillPos) -> Unit = {},
    private val inventoryProvider: ((StillPos, Boolean) -> Inventory)? = null,
    private val denySoundPlayer: (Player) -> Unit = { player ->
        player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f)
    },
) : Listener {
    private val activeViewers = ConcurrentHashMap<StillPos, UUID>()
    private val switchingView = ConcurrentHashMap.newKeySet<UUID>()

    fun open(player: Player, block: Block, confirmDiscard: Boolean = false) {
        val pos = StillPos(block.world.name, block.x, block.y, block.z)
        openByPos(player, pos, confirmDiscard)
    }

    fun openByPos(player: Player, pos: StillPos, confirmDiscard: Boolean = false) {
        val batch = service.getStill(pos)
        if (batch != null && !BrewingStillListener.canAccessStill(batch, player)) {
            denySoundPlayer(player)
            player.sendMessage(
                Component.text("他のプレイヤーが使用中の蒸留台は操作できません。", NamedTextColor.RED),
            )
            return
        }
        if (batch == null) {
            val block = plugin.server.getWorld(pos.world)?.getBlockAt(pos.x, pos.y, pos.z)
            if (block != null && hasVanillaContents(block)) {
                denySoundPlayer(player)
                player.sendMessage(
                    Component.text(
                        "通常の醸造台にアイテムが入っています。スニーク＋右クリックで中身を取り出してから造酒に使ってください。",
                        NamedTextColor.RED,
                    ),
                )
                return
            }
        }

        val occupant = activeViewers[pos]
        if (occupant != null && occupant != player.uniqueId) {
            val occupantOnline = plugin.server.getPlayer(occupant)?.isOnline == true
            if (occupantOnline) {
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f)
                player.sendMessage(
                    Component.text("他のプレイヤーがこの蒸留台を使用中です。", NamedTextColor.RED),
                )
                return
            }
            activeViewers.remove(pos, occupant)
        }

        activeViewers[pos] = player.uniqueId
        val inventory = inventoryProvider?.invoke(pos, confirmDiscard) ?: buildInventory(pos, confirmDiscard)
        switchingView.add(player.uniqueId)
        try {
            player.openInventory(inventory)
        } finally {
            switchingView.remove(player.uniqueId)
        }
    }

    fun releaseViewer(playerId: UUID) {
        activeViewers.entries.removeIf { it.value == playerId }
        switchingView.remove(playerId)
    }

    fun clearAllViewersForPos(pos: StillPos) {
        val viewerId = activeViewers.remove(pos) ?: return
        val viewer = plugin.server.getPlayer(viewerId) ?: return
        if (!viewer.isOnline) return
        val holder = viewer.openInventory.topInventory.holder as? StillGuiHolder ?: return
        if (holder.pos == pos) {
            viewer.closeInventory()
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? StillGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val pos = holder.pos
        val world = plugin.server.getWorld(pos.world)
        val block = world?.getBlockAt(pos.x, pos.y, pos.z)
        if (block == null || block.type != Material.BREWING_STAND) {
            activeViewers.remove(pos, player.uniqueId)
            player.closeInventory()
            return
        }
        val batch = service.getStill(pos)
        val now = service.currentEpochSeconds()
        val isReady = batch != null && service.isReady(batch, now)
        val mode =
            StillGuiState.resolveViewMode(
                hasBatch = batch != null,
                isBrewing = batch?.status == StillBatchStatus.BREWING,
                isReady = isReady,
            )

        val action =
            StillGuiState.resolveClick(
                mode = mode,
                rawSlot = event.rawSlot,
                isRightClick = event.isRightClick,
                hasBottles = (batch?.bottleCount ?: 0) > 0,
                hasIngredients = batch?.ingredients?.isNotEmpty() == true,
                confirmDiscard = holder.confirmDiscard,
            )

        when (action) {
            StillGuiAction.PlayerInventoryClick -> handlePlayerInventoryClick(player, pos, event)

            StillGuiAction.RemoveBottles -> {
                val removed = service.removeAllWaterBottles(pos)
                if (removed > 0) {
                    giveItemsOrDrop(player, createVanillaWaterBottle(), removed)
                    playSound(player, BeerGuiSound.CLICK)
                    player.sendMessage(Component.text("水入りビンを $removed 本取り出しました。", NamedTextColor.YELLOW))
                    reopen(player, pos)
                }
            }

            StillGuiAction.StartBrewing ->
                when (val result = service.startBrewing(pos, player.uniqueId)) {
                    is StartBrewResult.Started -> {
                        playSound(player, BeerGuiSound.SUCCESS)
                        val duration = WorldCoreService.formatRemainingDuration(service.getConfig().durationSeconds)
                        player.sendMessage(
                            Component.text(
                                "蒸留を開始しました！（熟成時間: 約 $duration / 途中での追い足し可能）",
                                NamedTextColor.GREEN,
                            ),
                        )
                        reopen(player, pos)
                    }

                    is StartBrewResult.Rejected -> {
                        playSound(player, BeerGuiSound.DENY)
                        player.sendMessage(Component.text(result.reason, NamedTextColor.RED))
                    }
                }

            StillGuiAction.ClaimBeer -> {
                val claimed = service.claimCompleted(pos, player.uniqueId)
                if (claimed == null) {
                    playSound(player, BeerGuiSound.DENY)
                    reopen(player, pos)
                    return
                }
                onReadyClaimed(pos)
                val beerPrototype = craftedBeerItem.create(claimed.outcome.recipe, 1, claimed.outcome)
                giveItemsOrDrop(player, beerPrototype, claimed.bottleCount)
                playSound(player, BeerGuiSound.SUCCESS)
                val outcome = claimed.outcome
                val rankColor = CraftedBeerItem.rankColor(outcome.rank)
                player.sendMessage(
                    Component.text(
                        "お酒が ${claimed.bottleCount} 本完成しました！ " +
                            "[${outcome.rank.displayName}] ${outcome.recipe.displayName}" +
                            "（度数 ${CraftedBeerItem.formatParam(outcome.params.abv)}" +
                            " / コク ${CraftedBeerItem.formatParam(outcome.params.body)}" +
                            " / 甘さ ${CraftedBeerItem.formatParam(outcome.params.sweet)}）",
                        rankColor,
                    ),
                )
                reopen(player, pos)
            }

            StillGuiAction.CancelPreparing -> {
                val removed = service.cancelOrDiscard(pos)
                if (removed != null) {
                    if (removed.bottleCount > 0) {
                        giveItemsOrDrop(player, createVanillaWaterBottle(), removed.bottleCount)
                    }
                    for ((material, count) in removed.ingredients) {
                        if (count > 0) {
                            giveItemsOrDrop(player, ItemStack(material, 1), count)
                        }
                    }
                    playSound(player, BeerGuiSound.CLICK)
                    player.sendMessage(Component.text("仕込みを取り消し、投入アイテムを返却しました。", NamedTextColor.YELLOW))
                }
                reopen(player, pos)
            }

            StillGuiAction.RequestDiscardConfirm -> {
                playSound(player, BeerGuiSound.CLICK)
                reopen(player, pos, confirmDiscard = true)
            }

            StillGuiAction.ConfirmDiscard -> {
                service.cancelOrDiscard(pos)
                onReadyClaimed(pos)
                playSound(player, BeerGuiSound.CLICK)
                player.sendMessage(Component.text("熟成中のバッチを破棄しました。", NamedTextColor.RED))
                reopen(player, pos)
            }

            StillGuiAction.OpenCollection -> {
                playSound(player, BeerGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is StillGuiHolder) {
                            collectionGui.open(player, 0)
                        }
                    },
                )
            }

            StillGuiAction.Close -> {
                playSound(player, BeerGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline && player.openInventory.topInventory.holder is StillGuiHolder) {
                            player.closeInventory()
                        }
                    },
                )
            }

            is StillGuiAction.Deny -> {
                playSound(player, BeerGuiSound.DENY)
                action.reason?.let { player.sendMessage(Component.text(it, NamedTextColor.RED)) }
            }

            StillGuiAction.Ignore -> Unit
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is StillGuiHolder) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    fun onInventoryClose(event: InventoryCloseEvent) {
        val holder = event.inventory.holder as? StillGuiHolder ?: return
        val playerId = event.player.uniqueId
        if (!switchingView.contains(playerId)) {
            activeViewers.remove(holder.pos, playerId)
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    fun onPlayerQuit(event: PlayerQuitEvent) {
        releaseViewer(event.player.uniqueId)
    }

    private fun handlePlayerInventoryClick(player: Player, pos: StillPos, event: InventoryClickEvent) {
        if (event.click !in ALLOWED_BOTTOM_CLICKS) return
        val clicked = event.currentItem ?: return
        if (clicked.type.isAir || clicked.amount <= 0) return

        // 1) バニラ水入りビンの投入
        if (CraftedBeerItem.isVanillaWaterBottle(clicked)) {
            val want =
                if (event.isShiftClick) {
                    countMatchingWaterBottles(player)
                } else {
                    1
                }
            when (val result = service.addWaterBottles(pos, player.uniqueId, want)) {
                is AddBottleResult.Added -> {
                    consumeWaterBottles(
                        player,
                        event.clickedInventory,
                        event.slot,
                        result.addedCount,
                        event.isShiftClick,
                    )
                    playSound(player, BeerGuiSound.CLICK)
                    player.sendMessage(
                        Component.text(
                            "水入りビンを ${result.addedCount} 本追加しました（合計 ${result.totalBottles} / ${service.getConfig().maxBottlesPerBatch} 本）。",
                            NamedTextColor.AQUA,
                        ),
                    )
                    reopen(player, pos)
                }

                is AddBottleResult.Rejected -> {
                    playSound(player, BeerGuiSound.DENY)
                    player.sendMessage(Component.text(result.reason, NamedTextColor.RED))
                }
            }
            return
        }

        // 2) カスタムアイテム・特殊メタ付きアイテムは除外
        val meta = clicked.itemMeta
        if (meta != null &&
            (!meta.persistentDataContainer.isEmpty || meta.hasDisplayName() || meta.hasLore() || meta.hasEnchants())
        ) {
            playSound(player, BeerGuiSound.DENY)
            player.sendMessage(Component.text("特殊アイテムやカスタム品は造酒素材として投入できません。", NamedTextColor.RED))
            return
        }

        // 3) 対応造酒素材の投入（準備中・熟成中とも追い足し可）
        val ingredientDef = service.getIngredientDef(clicked.type)
        if (ingredientDef == null) {
            playSound(player, BeerGuiSound.DENY)
            player.sendMessage(
                Component.text(
                    "このアイテムは造酒素材に対応していません（/wb ingredients で確認できます）。",
                    NamedTextColor.RED,
                ),
            )
            return
        }

        val amountToAdd =
            when {
                event.isShiftClick -> countMatchingPlainIngredients(player, clicked.type)
                event.isRightClick -> clicked.amount
                else -> 1
            }

        when (val result = service.addIngredients(pos, player.uniqueId, clicked.type, amountToAdd)) {
            is AddIngredientResult.Added -> {
                consumePlainIngredients(
                    player,
                    event.clickedInventory,
                    event.slot,
                    clicked.type,
                    result.addedCount,
                    event.isShiftClick,
                )
                playSound(player, BeerGuiSound.CLICK)
                val extendSuffix = if (result.extended) "（熟成時間を少し延長しました）" else ""
                player.sendMessage(
                    Component.text(
                        "${ingredientDef.displayName}を ${result.addedCount} 個投入しました。$extendSuffix",
                        NamedTextColor.GREEN,
                    ),
                )
                reopen(player, pos)
            }

            is AddIngredientResult.Rejected -> {
                playSound(player, BeerGuiSound.DENY)
                player.sendMessage(Component.text(result.reason, NamedTextColor.RED))
            }
        }
    }

    private fun reopen(player: Player, pos: StillPos, confirmDiscard: Boolean = false) {
        plugin.server.scheduler.runTask(
            plugin,
            Runnable {
                if (player.isOnline && player.openInventory.topInventory.holder is StillGuiHolder) {
                    openByPos(player, pos, confirmDiscard)
                }
            },
        )
    }

    private fun buildInventory(pos: StillPos, confirmDiscard: Boolean): Inventory {
        val batch = service.getStill(pos)
        val now = service.currentEpochSeconds()
        val isReady = batch != null && service.isReady(batch, now)
        val mode =
            StillGuiState.resolveViewMode(
                hasBatch = batch != null,
                isBrewing = batch?.status == StillBatchStatus.BREWING,
                isReady = isReady,
            )

        val holder = StillGuiHolder(pos, confirmDiscard)
        val title =
            when (mode) {
                StillViewMode.EMPTY -> "蒸留台 — 仕込み準備"
                StillViewMode.PREPARING -> "蒸留台 — 仕込み準備中"
                StillViewMode.BREWING -> "蒸留台 — 熟成中"
                StillViewMode.READY -> "蒸留台 — 完成！"
            }
        val inventory =
            Bukkit.createInventory(
                holder,
                StillGuiState.SIZE,
                noItalic(Component.text(title, NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        val filler = createFiller()
        for (slot in 0 until StillGuiState.SIZE) {
            inventory.setItem(slot, filler)
        }

        val maxBottles = service.getConfig().maxBottlesPerBatch
        val bottleCount = batch?.bottleCount ?: 0
        inventory.setItem(
            StillGuiState.SLOT_BOTTLES,
            createButton(
                material = if (bottleCount > 0) Material.POTION else Material.GLASS_BOTTLE,
                name = Component.text("水入りビン: $bottleCount / $maxBottles 本", NamedTextColor.AQUA),
                lore =
                buildList {
                    if (mode == StillViewMode.PREPARING || mode == StillViewMode.EMPTY) {
                        add(Component.text("下の所持品から水入りビンをクリックして追加します。", NamedTextColor.GRAY))
                        add(Component.text("▶ 左クリック(所持品): 1本追加", NamedTextColor.YELLOW))
                        add(Component.text("▶ Shift+クリック(所持品): まとめて追加", NamedTextColor.YELLOW))
                        if (bottleCount > 0) {
                            add(Component.text("▶ 右クリック(ここ): 全本取り出す", NamedTextColor.YELLOW))
                        }
                    } else {
                        add(Component.text("熟成開始後は水入りビンを変更できません。", NamedTextColor.DARK_GRAY))
                    }
                },
            ),
        )

        inventory.setItem(StillGuiState.SLOT_STATUS, buildStatusItem(batch, mode, now))

        val totalIngredients = batch?.ingredients?.values?.sum() ?: 0
        inventory.setItem(
            StillGuiState.SLOT_INGREDIENT_INFO,
            createButton(
                material = Material.OAK_LEAVES,
                name = Component.text("投入素材: 合計 $totalIngredients 個", NamedTextColor.GREEN),
                lore =
                listOf(
                    Component.text("花・葉っぱ・果実・穀物などを何度でも投入できます。", NamedTextColor.GRAY),
                    Component.text("※熟成中の「追い足し」も可能です。", NamedTextColor.GRAY),
                    Component.empty(),
                    Component.text("▶ 左クリック(所持品): 1個投入", NamedTextColor.YELLOW),
                    Component.text("▶ 右クリック(所持品): 1スタック投入", NamedTextColor.YELLOW),
                    Component.text("▶ Shift+クリック(所持品): 同種を全量投入", NamedTextColor.YELLOW),
                ),
            ),
        )

        renderIngredientPreviews(inventory, batch)

        inventory.setItem(
            StillGuiState.SLOT_COLLECTION,
            createButton(
                material = Material.BOOK,
                name = Component.text("造酒コレクション", NamedTextColor.GOLD),
                lore =
                listOf(
                    Component.text("発見済みの酒種やヒントを確認できます。", NamedTextColor.GRAY),
                    Component.empty(),
                    Component.text("▶ 左クリック: 図鑑を開く", NamedTextColor.YELLOW),
                ),
            ),
        )

        when (mode) {
            StillViewMode.PREPARING ->
                inventory.setItem(
                    StillGuiState.SLOT_CANCEL_OR_DISCARD,
                    createButton(
                        material = Material.CHEST_MINECART,
                        name = Component.text("仕込みを取り消す", NamedTextColor.YELLOW),
                        lore =
                        listOf(
                            Component.text("投入した水入りビンと素材を返却します。", NamedTextColor.GRAY),
                            Component.empty(),
                            Component.text("▶ 左クリック: すべて取り出す", NamedTextColor.YELLOW),
                        ),
                    ),
                )

            StillViewMode.BREWING ->
                inventory.setItem(
                    StillGuiState.SLOT_CANCEL_OR_DISCARD,
                    if (confirmDiscard) {
                        createButton(
                            material = Material.RED_CONCRETE,
                            name = Component.text("本当に破棄しますか？（確認）", NamedTextColor.RED),
                            lore =
                            listOf(
                                Component.text("もう一度クリックすると中身を破棄します。", NamedTextColor.RED),
                                Component.text("閉じるだけで確認状態は解除されます。", NamedTextColor.GRAY),
                                Component.empty(),
                                Component.text("▶ 左クリック: 破棄を実行", NamedTextColor.YELLOW),
                            ),
                        )
                    } else {
                        createButton(
                            material = Material.LAVA_BUCKET,
                            name = Component.text("熟成中のバッチを破棄", NamedTextColor.RED),
                            lore =
                            listOf(
                                Component.text("熟成途中のため素材は戻りません。", NamedTextColor.GRAY),
                                Component.empty(),
                                Component.text("▶ 左クリック: 確認画面へ進む", NamedTextColor.YELLOW),
                            ),
                        )
                    },
                )

            StillViewMode.EMPTY, StillViewMode.READY -> Unit
        }

        inventory.setItem(StillGuiState.SLOT_PRIMARY_ACTION, buildPrimaryActionItem(batch, mode, now))

        inventory.setItem(
            StillGuiState.SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: メニューを閉じる", NamedTextColor.YELLOW)),
            ),
        )

        return inventory
    }

    private fun buildStatusItem(batch: StillBatch?, mode: StillViewMode, now: Long): ItemStack {
        val preview = batch?.let { service.previewParameters(it) }
        val lore = mutableListOf<Component>()

        when (mode) {
            StillViewMode.EMPTY -> {
                lore.add(Component.text("状態: 空（仕込み待ち）", NamedTextColor.GRAY))
                lore.add(Component.text("水入りビンと花・葉・果実などを入れてください。", NamedTextColor.GRAY))
            }

            StillViewMode.PREPARING -> {
                lore.add(Component.text("状態: 仕込み準備中", NamedTextColor.YELLOW))
                if (preview != null) {
                    lore.add(Component.empty())
                    for (hint in BrewingCalculator.describeTastingHints(preview)) {
                        lore.add(Component.text(hint, NamedTextColor.AQUA))
                    }
                    lore.add(Component.text("※正確な数値は完成時に判明します。", NamedTextColor.DARK_GRAY))
                } else {
                    lore.add(Component.text("素材を投入すると風味の気配が見えます。", NamedTextColor.GRAY))
                }
            }

            StillViewMode.BREWING -> {
                val remain = if (batch != null) service.remainingSeconds(batch, now) else 0L
                val remainText = WorldCoreService.formatRemainingDuration(remain)
                lore.add(Component.text("状態: 熟成中（残り 約 $remainText）", NamedTextColor.YELLOW))
                if (preview != null) {
                    lore.add(Component.empty())
                    for (hint in BrewingCalculator.describeTastingHints(preview)) {
                        lore.add(Component.text(hint, NamedTextColor.AQUA))
                    }
                }
                lore.add(Component.empty())
                lore.add(Component.text("熟成中でも素材を追い足しできます。", NamedTextColor.GRAY))
            }

            StillViewMode.READY -> {
                lore.add(Component.text("状態: 醸造完了！", NamedTextColor.GREEN))
                lore.add(Component.text("下段の受取ボタンからお酒を取り出せます。", NamedTextColor.GRAY))
                if (preview != null) {
                    lore.add(Component.empty())
                    for (hint in BrewingCalculator.describeTastingHints(preview)) {
                        lore.add(Component.text(hint, NamedTextColor.AQUA))
                    }
                }
            }
        }

        val icon =
            when (mode) {
                StillViewMode.READY -> Material.EXPERIENCE_BOTTLE
                StillViewMode.BREWING -> Material.CLOCK
                else -> Material.BREWING_STAND
            }
        return createButton(
            material = icon,
            name = Component.text("蒸留台の状態・香りヒント", NamedTextColor.GOLD),
            lore = lore,
        )
    }

    private fun buildPrimaryActionItem(batch: StillBatch?, mode: StillViewMode, now: Long): ItemStack = when (mode) {
        StillViewMode.EMPTY ->
            createButton(
                material = Material.GRAY_DYE,
                name = Component.text("仕込み開始（材料不足）", NamedTextColor.DARK_GRAY),
                lore = listOf(Component.text("水入りビンと素材を両方入れてください。", NamedTextColor.GRAY)),
            )

        StillViewMode.PREPARING -> {
            val hasBottles = (batch?.bottleCount ?: 0) > 0
            val hasIngredients = batch?.ingredients?.isNotEmpty() == true
            if (hasBottles && hasIngredients) {
                val duration = WorldCoreService.formatRemainingDuration(service.getConfig().durationSeconds)
                createButton(
                    material = Material.BLAZE_POWDER,
                    name = Component.text("仕込みを開始する", NamedTextColor.GREEN),
                    lore =
                    listOf(
                        Component.text("熟成時間: 約 $duration", NamedTextColor.YELLOW),
                        Component.text("開始後も素材の追い足しが可能です。", NamedTextColor.GRAY),
                        Component.empty(),
                        Component.text("▶ 左クリック: 蒸留スタート", NamedTextColor.YELLOW),
                    ),
                )
            } else {
                createButton(
                    material = Material.GRAY_DYE,
                    name = Component.text("仕込み開始（材料不足）", NamedTextColor.DARK_GRAY),
                    lore =
                    listOf(
                        Component.text(
                            if (!hasBottles) "水入りビンを1本以上入れてください。" else "造酒素材を1つ以上入れてください。",
                            NamedTextColor.GRAY,
                        ),
                    ),
                )
            }
        }

        StillViewMode.BREWING -> {
            val remain = if (batch != null) service.remainingSeconds(batch, now) else 0L
            createButton(
                material = Material.CLOCK,
                name = Component.text("熟成中…", NamedTextColor.YELLOW),
                lore =
                listOf(
                    Component.text("完成まで: 約 ${WorldCoreService.formatRemainingDuration(remain)}", NamedTextColor.AQUA),
                    Component.text("閉じていても熟成は進行します。", NamedTextColor.GRAY),
                ),
            )
        }

        StillViewMode.READY -> {
            val item =
                createButton(
                    material = Material.HONEY_BOTTLE,
                    name = Component.text("完成したお酒を受け取る！", NamedTextColor.GOLD),
                    lore =
                    listOf(
                        Component.text("本数: ${batch?.bottleCount ?: 0} 本", NamedTextColor.GREEN),
                        Component.empty(),
                        Component.text("▶ 左クリック: 受け取る", NamedTextColor.YELLOW),
                    ),
                )
            val meta = item.itemMeta
            meta.setEnchantmentGlintOverride(true)
            item.itemMeta = meta
            item
        }
    }

    private fun renderIngredientPreviews(inventory: Inventory, batch: StillBatch?) {
        val entries =
            batch?.ingredients?.entries?.sortedByDescending { it.value } ?: emptyList()
        if (entries.isEmpty()) return

        val hasOverflow = entries.size > StillGuiState.PREVIEW_CAPACITY
        val displayCount = if (hasOverflow) StillGuiState.PREVIEW_CAPACITY - 1 else entries.size
        for (i in 0 until displayCount) {
            val (material, count) = entries[i]
            val def = service.getIngredientDef(material)
            val name = def?.displayName ?: material.name
            val traits = def?.let { BrewingCalculator.describeIngredientTraits(it) } ?: ""
            inventory.setItem(
                StillGuiState.PREVIEW_START + i,
                createButton(
                    material = material,
                    name = Component.text("$name ×$count", NamedTextColor.WHITE),
                    lore = if (traits.isNotEmpty()) {
                        listOf(
                            Component.text(traits, NamedTextColor.GRAY),
                        )
                    } else {
                        emptyList()
                    },
                ).also { it.amount = count.coerceIn(1, material.maxStackSize) },
            )
        }

        if (hasOverflow) {
            val restEntries = entries.drop(displayCount)
            inventory.setItem(
                StillGuiState.PREVIEW_END,
                createButton(
                    material = Material.PAPER,
                    name = Component.text("ほか ${restEntries.size} 種", NamedTextColor.YELLOW),
                    lore =
                    restEntries.take(10).map { (mat, count) ->
                        val defName = service.getIngredientDef(mat)?.displayName ?: mat.name
                        Component.text("・$defName ×$count", NamedTextColor.GRAY)
                    },
                ),
            )
        }
    }

    private fun countMatchingWaterBottles(player: Player): Int {
        var total = 0
        for (item in player.inventory.storageContents) {
            if (CraftedBeerItem.isVanillaWaterBottle(item)) {
                total += item?.amount ?: 0
            }
        }
        return total
    }

    private fun consumeWaterBottles(
        player: Player,
        clickedInv: Inventory?,
        clickedSlot: Int,
        amountToConsume: Int,
        shiftClick: Boolean,
    ) {
        var remaining = amountToConsume
        if (!shiftClick && clickedInv != null && clickedSlot in 0 until clickedInv.size) {
            val item = clickedInv.getItem(clickedSlot)
            if (CraftedBeerItem.isVanillaWaterBottle(item) && item != null) {
                val take = minOf(item.amount, remaining)
                item.amount -= take
                if (item.amount <= 0) clickedInv.setItem(clickedSlot, null)
                remaining -= take
            }
        }
        if (remaining <= 0) return
        val inv = player.inventory
        for (slot in 0 until inv.size) {
            if (remaining <= 0) break
            val item = inv.getItem(slot) ?: continue
            if (!CraftedBeerItem.isVanillaWaterBottle(item)) continue
            val take = minOf(item.amount, remaining)
            item.amount -= take
            if (item.amount <= 0) inv.setItem(slot, null)
            remaining -= take
        }
    }

    private fun countMatchingPlainIngredients(player: Player, material: Material): Int {
        var total = 0
        for (item in player.inventory.storageContents) {
            if (isPlainIngredient(item, material)) {
                total += item?.amount ?: 0
            }
        }
        return total
    }

    private fun consumePlainIngredients(
        player: Player,
        clickedInv: Inventory?,
        clickedSlot: Int,
        material: Material,
        amountToConsume: Int,
        shiftClick: Boolean,
    ) {
        var remaining = amountToConsume
        if (!shiftClick && clickedInv != null && clickedSlot in 0 until clickedInv.size) {
            val item = clickedInv.getItem(clickedSlot)
            if (isPlainIngredient(item, material) && item != null) {
                val take = minOf(item.amount, remaining)
                item.amount -= take
                if (item.amount <= 0) clickedInv.setItem(clickedSlot, null)
                remaining -= take
            }
        }
        if (remaining <= 0) return
        val inv = player.inventory
        for (slot in 0 until inv.size) {
            if (remaining <= 0) break
            val item = inv.getItem(slot) ?: continue
            if (!isPlainIngredient(item, material)) continue
            val take = minOf(item.amount, remaining)
            item.amount -= take
            if (item.amount <= 0) inv.setItem(slot, null)
            remaining -= take
        }
    }

    private fun isPlainIngredient(item: ItemStack?, material: Material): Boolean {
        if (item == null || item.type != material || item.amount <= 0) return false
        val meta = item.itemMeta ?: return true
        return meta.persistentDataContainer.isEmpty &&
            !meta.hasDisplayName() &&
            !meta.hasLore() &&
            !meta.hasEnchants()
    }

    private fun createVanillaWaterBottle(): ItemStack {
        val item = ItemStack(Material.POTION, 1)
        val meta = item.itemMeta as PotionMeta
        meta.basePotionType = PotionType.WATER
        item.itemMeta = meta
        return item
    }

    private fun giveItemsOrDrop(player: Player, prototype: ItemStack, count: Int) {
        var remaining = count
        val maxStack = prototype.maxStackSize.coerceAtLeast(1)
        while (remaining > 0) {
            val batch = minOf(remaining, maxStack)
            val stack = prototype.clone().also { it.amount = batch }
            giveItemStackOrDrop(player, stack)
            remaining -= batch
        }
    }

    private fun giveItemStackOrDrop(player: Player, item: ItemStack) {
        val leftovers = player.inventory.addItem(item)
        for (leftover in leftovers.values) {
            player.world.dropItemNaturally(player.location, leftover)
        }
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
        val (bukkitSound, pitch) =
            when (sound) {
                BeerGuiSound.CLICK -> Sound.UI_BUTTON_CLICK to 1.0f
                BeerGuiSound.SUCCESS -> Sound.ENTITY_EXPERIENCE_ORB_PICKUP to 1.2f
                BeerGuiSound.DENY -> Sound.ENTITY_VILLAGER_NO to 1.0f
            }
        player.playSound(player.location, bukkitSound, 0.7f, pitch)
    }

    companion object {
        private val ALLOWED_BOTTOM_CLICKS =
            setOf(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT)

        internal fun hasVanillaContents(block: Block): Boolean {
            val stand = block.state as? BrewingStand ?: return false
            return stand.inventory.contents.any {
                it != null && !WorldCoreService.isAirMaterial(it.type) && it.amount > 0
            }
        }
    }
}
