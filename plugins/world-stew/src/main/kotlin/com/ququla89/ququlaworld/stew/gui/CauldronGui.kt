package com.ququla89.ququlaworld.stew.gui

import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.item.CraftedStewItem
import com.ququla89.ququlaworld.stew.listener.CauldronListener
import com.ququla89.ququlaworld.stew.service.AddBowlResult
import com.ququla89.ququlaworld.stew.service.AddStewIngredientResult
import com.ququla89.ququlaworld.stew.service.StewRecipeCalculator
import com.ququla89.ququlaworld.stew.service.WorldStewService
import com.ququla89.ququlaworld.stew.storage.CauldronBatchStatus
import com.ququla89.ququlaworld.stew.storage.CauldronPos
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.block.data.Levelled
import org.bukkit.block.data.Lightable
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
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class CauldronGui(
    private val plugin: Plugin,
    private val service: WorldStewService,
    private val craftedStewItem: CraftedStewItem,
    private val collectionGui: StewCollectionGui,
    private val onBatchCleared: (CauldronPos) -> Unit = {},
    private val inventoryProvider: ((Block, Boolean) -> Inventory)? = null,
    private val denySoundPlayer: (Player) -> Unit = { player ->
        player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f)
    },
) : Listener {
    private val activeViewers = ConcurrentHashMap<CauldronPos, UUID>()
    private val switchingView = ConcurrentHashMap.newKeySet<UUID>()

    fun open(player: Player, block: Block, discardArmed: Boolean = false) {
        val pos = block.toCauldronPos()
        val batch = service.getCauldron(pos)
        if (batch != null && !CauldronListener.canAccessCauldron(batch, player)) {
            denySoundPlayer(player)
            player.sendMessage(
                Component.text("他のプレイヤーが使用中の大釜は操作できません。", NamedTextColor.RED),
            )
            return
        }
        val currentViewer = activeViewers[pos]
        if (currentViewer != null && currentViewer != player.uniqueId) {
            val viewerPlayer = plugin.server.getPlayer(currentViewer)
            if (viewerPlayer != null && viewerPlayer.isOnline) {
                player.sendMessage(
                    Component.text("他のプレイヤーがこの大釜を操作中です。", NamedTextColor.RED),
                )
                return
            }
            activeViewers.remove(pos, currentViewer)
        }
        activeViewers[pos] = player.uniqueId
        val inventory = inventoryProvider?.invoke(block, discardArmed) ?: buildInventory(block, discardArmed)
        switchingView.add(player.uniqueId)
        try {
            player.openInventory(inventory)
        } finally {
            switchingView.remove(player.uniqueId)
        }
    }

    fun clearAllViewersForPos(pos: CauldronPos) {
        val viewerId = activeViewers.remove(pos) ?: return
        val viewer = plugin.server.getPlayer(viewerId) ?: return
        val holder = viewer.openInventory.topInventory.holder as? CauldronGuiHolder ?: return
        if (holder.pos == pos) {
            viewer.closeInventory()
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClose(event: InventoryCloseEvent) {
        val holder = event.view.topInventory.holder as? CauldronGuiHolder ?: return
        val playerId = event.player.uniqueId
        if (!switchingView.contains(playerId)) {
            activeViewers.remove(holder.pos, playerId)
        }
    }

    @EventHandler
    fun onPlayerQuit(event: PlayerQuitEvent) {
        val playerId = event.player.uniqueId
        activeViewers.entries.removeIf { it.value == playerId }
        switchingView.remove(playerId)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is CauldronGuiHolder) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? CauldronGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val world = plugin.server.getWorld(holder.pos.world) ?: return
        val block = world.getBlockAt(holder.pos.x, holder.pos.y, holder.pos.z)
        if (!isCauldronBlock(block.type)) {
            player.closeInventory()
            return
        }

        val topSize = event.view.topInventory.size
        if (event.rawSlot >= topSize) {
            handleBottomInventoryClick(player, block, event)
            return
        }

        val batch = service.getCauldron(holder.pos)
        val fireType = detectLitFireBelow(block)
        val hasCauldronWater = getCauldronWaterLevel(block) >= 1
        val hasWaterSource = batch?.hasWaterBucket == true || hasCauldronWater
        val isReady = batch != null && service.isReady(batch)

        val action =
            CauldronGuiState.resolveTopClick(
                rawSlot = event.rawSlot,
                status = batch?.status,
                isReady = isReady,
                bowlCount = batch?.bowlCount ?: 0,
                ingredientCount = batch?.ingredients?.size ?: 0,
                hasWaterSource = hasWaterSource,
                hasLitFire = fireType != null,
            )

        when (action) {
            CauldronAction.OpenCollection -> {
                playSound(player, CauldronGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline) {
                            collectionGui.open(player)
                        }
                    },
                )
            }

            CauldronAction.Close -> {
                playSound(player, CauldronGuiSound.CLICK)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline) {
                            player.closeInventory()
                        }
                    },
                )
            }

            CauldronAction.CancelOrDiscard -> handleCancelOrDiscard(player, block, holder)

            CauldronAction.StartSimmering -> handleStartSimmering(player, block, fireType)

            CauldronAction.ClaimStew -> handleClaimStew(player, block)

            is CauldronAction.Deny -> {
                playSound(player, CauldronGuiSound.DENY)
                if (!action.message.isNullOrBlank()) {
                    player.sendMessage(Component.text(action.message, NamedTextColor.RED))
                }
            }

            CauldronAction.Ignore -> Unit
        }
    }

    private fun handleBottomInventoryClick(player: Player, block: Block, event: InventoryClickEvent) {
        if (event.click !in ALLOWED_BOTTOM_CLICKS) return
        val clickedItem = event.currentItem ?: return
        if (clickedItem.type.isAir || clickedItem.amount <= 0) return

        val pos = block.toCauldronPos()
        val batch = service.getCauldron(pos)
        if (batch != null && batch.status != CauldronBatchStatus.PREPARING) {
            playSound(player, CauldronGuiSound.DENY)
            player.sendMessage(Component.text("煮込み中は素材を追加できません。", NamedTextColor.RED))
            return
        }

        val fireType = detectLitFireBelow(block) ?: StewFireType.CAMPFIRE
        val insertAmount = if (event.isShiftClick) clickedItem.amount else 1

        when {
            CraftedStewItem.isVanillaBowl(clickedItem) -> {
                when (val result = service.addBowls(pos, player.uniqueId, fireType, insertAmount)) {
                    is AddBowlResult.Added -> {
                        consumeFromPlayerItem(player, event.slot, clickedItem, result.addedCount)
                        playSound(player, CauldronGuiSound.CLICK)
                        reopen(player, block)
                    }

                    is AddBowlResult.Rejected -> {
                        playSound(player, CauldronGuiSound.DENY)
                        player.sendMessage(Component.text(result.reason, NamedTextColor.RED))
                    }
                }
            }

            CraftedStewItem.isVanillaWaterBucket(clickedItem) -> {
                if (service.setWaterBucket(pos, player.uniqueId, fireType)) {
                    consumeFromPlayerItem(player, event.slot, clickedItem, 1)
                    playSound(player, CauldronGuiSound.CLICK)
                    player.sendMessage(
                        Component.text("水入りバケツを投入しました（煮込み開始時に空バケツが戻ります）。", NamedTextColor.AQUA),
                    )
                    reopen(player, block)
                } else {
                    playSound(player, CauldronGuiSound.DENY)
                    player.sendMessage(Component.text("すでに水入りバケツが投入されています。", NamedTextColor.RED))
                }
            }

            CraftedStewItem.isVanillaIngredient(clickedItem, service.getConfig()) -> {
                when (
                    val result = service.addIngredient(
                        pos,
                        player.uniqueId,
                        fireType,
                        clickedItem.type,
                        insertAmount,
                    )
                ) {
                    is AddStewIngredientResult.Added -> {
                        consumeFromPlayerItem(player, event.slot, clickedItem, result.addedCount)
                        playSound(player, CauldronGuiSound.CLICK)
                        reopen(player, block)
                    }

                    is AddStewIngredientResult.Rejected -> {
                        playSound(player, CauldronGuiSound.DENY)
                        player.sendMessage(Component.text(result.reason, NamedTextColor.RED))
                    }
                }
            }

            else -> {
                playSound(player, CauldronGuiSound.DENY)
                player.sendMessage(
                    Component.text("バニラのボウル・水入りバケツ・対応具材をクリックしてください。", NamedTextColor.YELLOW),
                )
            }
        }
    }

    private fun handleStartSimmering(player: Player, block: Block, fireType: StewFireType?) {
        if (fireType == null) {
            playSound(player, CauldronGuiSound.DENY)
            player.sendMessage(Component.text("大釜の下に点灯した焚き火が必要です。", NamedTextColor.RED))
            return
        }
        val pos = block.toCauldronPos()
        val batch = service.getCauldron(pos) ?: return
        val usedBucket = batch.hasWaterBucket
        if (!usedBucket) {
            if (!consumeCauldronWaterLevel(block)) {
                playSound(player, CauldronGuiSound.DENY)
                player.sendMessage(
                    Component.text("水入りバケツを投入するか、水入り大釜を使用してください。", NamedTextColor.RED),
                )
                return
            }
        }

        val started = service.startSimmering(pos, player.uniqueId, fireType)
        if (started == null) {
            playSound(player, CauldronGuiSound.DENY)
            return
        }
        if (usedBucket) {
            giveOrDrop(player, ItemStack(Material.BUCKET, 1))
        }
        player.playSound(player.location, Sound.BLOCK_BREWING_STAND_BREW, 0.9f, 1.0f)
        player.sendMessage(
            Component.text(
                "大釜でシチューを煮込み始めました！（完了まで約 ${service.getConfig().durationSeconds} 秒 / ${fireType.shortName}）",
                NamedTextColor.GOLD,
            ),
        )
        reopen(player, block)
    }

    private fun handleClaimStew(player: Player, block: Block) {
        val pos = block.toCauldronPos()
        val claimed = service.claimCompleted(pos, player.uniqueId) ?: return
        onBatchCleared(pos)
        val stewItem = craftedStewItem.create(claimed.outcome.recipe, claimed.bowlCount, claimed.outcome)
        giveOrDrop(player, stewItem)
        player.playSound(player.location, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f)
        player.sendMessage(
            Component.text(
                "「[${claimed.outcome.rank.displayName}] ${claimed.outcome.recipe.displayName}」を ${claimed.bowlCount} 皿受け取りました！",
                NamedTextColor.GOLD,
            ),
        )
        reopen(player, block)
    }

    private fun handleCancelOrDiscard(player: Player, block: Block, holder: CauldronGuiHolder) {
        val pos = block.toCauldronPos()
        val batch = service.getCauldron(pos) ?: return
        if (batch.status == CauldronBatchStatus.PREPARING) {
            val removed = service.cancelOrDiscard(pos) ?: return
            onBatchCleared(pos)
            refundPreparingBatch(player, removed)
            playSound(player, CauldronGuiSound.CLICK)
            player.sendMessage(Component.text("仕込みを取りやめ、投入アイテムを返却しました。", NamedTextColor.YELLOW))
            reopen(player, block)
            return
        }

        if (!holder.discardArmed) {
            playSound(player, CauldronGuiSound.DENY)
            player.sendMessage(
                Component.text("もう一度クリックすると煮込み中のシチューを破棄します（素材は戻りません）。", NamedTextColor.RED),
            )
            reopen(player, block, discardArmed = true)
            return
        }

        service.cancelOrDiscard(pos)
        onBatchCleared(pos)
        playSound(player, CauldronGuiSound.CLICK)
        player.sendMessage(Component.text("煮込み中のシチューを破棄しました。", NamedTextColor.GRAY))
        reopen(player, block)
    }

    private fun refundPreparingBatch(player: Player, batch: com.ququla89.ququlaworld.stew.storage.CauldronBatch) {
        if (batch.bowlCount > 0) {
            giveOrDropStack(player, Material.BOWL, batch.bowlCount)
        }
        if (batch.hasWaterBucket) {
            giveOrDrop(player, ItemStack(Material.WATER_BUCKET, 1))
        }
        for ((material, count) in batch.ingredients) {
            if (count > 0) {
                giveOrDropStack(player, material, count)
            }
        }
    }

    private fun buildInventory(block: Block, discardArmed: Boolean): Inventory {
        val pos = block.toCauldronPos()
        val batch = service.getCauldron(pos)
        val fireType = detectLitFireBelow(block)
        val cauldronWaterLevel = getCauldronWaterLevel(block)
        val hasWaterBucket = batch?.hasWaterBucket == true
        val now = service.currentEpochSeconds()
        val isReady = batch != null && service.isReady(batch, now)

        val holder = CauldronGuiHolder(pos, discardArmed)
        val titleText =
            when {
                batch == null || batch.status == CauldronBatchStatus.PREPARING -> "大釜シチュー仕込み台"
                isReady -> "大釜シチュー（完成！）"
                else -> "大釜シチュー（煮込み中）"
            }
        val inventory =
            Bukkit.createInventory(
                holder,
                CauldronGuiState.SIZE,
                noItalic(Component.text(titleText, NamedTextColor.GOLD)),
            )
        holder.bind(inventory)

        val filler = createFiller()
        for (slot in 0 until CauldronGuiState.SIZE) {
            inventory.setItem(slot, filler)
        }

        val bowlCount = batch?.bowlCount ?: 0
        inventory.setItem(
            CauldronGuiState.SLOT_BOWLS,
            createButton(
                material = Material.BOWL,
                name = Component.text("ボウル: $bowlCount / ${service.getConfig().maxBowls}", NamedTextColor.YELLOW),
                lore =
                listOf(
                    Component.text("完成するシチューの皿数です。", NamedTextColor.GRAY),
                    Component.text("下の所持品からボウルをクリックで投入できます。", NamedTextColor.AQUA),
                ),
            ),
        )

        val aromaHints =
            StewRecipeCalculator.describeAromaHints(
                ingredients = batch?.ingredients.orEmpty(),
                bowlCount = bowlCount,
                fireType = if (batch?.status == CauldronBatchStatus.SIMMERING) batch.fireType else fireType,
                config = service.getConfig(),
            )
        val statusLore = mutableListOf<Component>()
        for (line in aromaHints) {
            statusLore.add(Component.text(line, NamedTextColor.YELLOW))
        }
        if (batch?.status == CauldronBatchStatus.SIMMERING && !isReady && batch.readyAtEpochSec != null) {
            val remaining = (batch.readyAtEpochSec - now).coerceAtLeast(0L)
            statusLore.add(Component.empty())
            statusLore.add(Component.text("残り時間: 約 $remaining 秒", NamedTextColor.AQUA))
        }
        inventory.setItem(
            CauldronGuiState.SLOT_STATUS,
            createButton(
                material = Material.CAULDRON,
                name = Component.text("鍋の様子", NamedTextColor.GOLD),
                lore = statusLore,
            ),
        )

        val waterMaterial = if (hasWaterBucket || cauldronWaterLevel >= 1) Material.WATER_BUCKET else Material.BUCKET
        val waterText =
            when {
                hasWaterBucket -> "水源: 水入りバケツ投入済み"
                cauldronWaterLevel >= 1 -> "水源: 大釜の水を使用（残量 $cauldronWaterLevel/3）"
                else -> "水源: 未準備"
            }
        val waterColor = if (hasWaterBucket || cauldronWaterLevel >= 1) NamedTextColor.AQUA else NamedTextColor.RED
        inventory.setItem(
            CauldronGuiState.SLOT_WATER,
            createButton(
                material = waterMaterial,
                name = Component.text(waterText, waterColor),
                lore =
                listOf(
                    Component.text("水入りバケツをクリックで投入するか、", NamedTextColor.GRAY),
                    Component.text("水入り大釜を使用してください。", NamedTextColor.GRAY),
                    Component.text("※バケツ投入時は煮込み開始時に空バケツ返却", NamedTextColor.DARK_GRAY),
                ),
            ),
        )

        val ingredientEntries = batch?.ingredients.orEmpty().entries.toList()
        for (slotOffset in 0..(CauldronGuiState.SLOT_INGREDIENT_END - CauldronGuiState.SLOT_INGREDIENT_START)) {
            val slot = CauldronGuiState.SLOT_INGREDIENT_START + slotOffset
            val entry = ingredientEntries.getOrNull(slotOffset)
            if (entry != null) {
                val profile = service.getConfig().getIngredientProfile(entry.key)
                val name = profile?.displayName ?: entry.key.name
                val categoryName = profile?.category?.displayName ?: "素材"
                inventory.setItem(
                    slot,
                    createButton(
                        material = entry.key,
                        name = Component.text("$name x${entry.value}", NamedTextColor.GREEN),
                        lore = listOf(Component.text("分類: $categoryName", NamedTextColor.GRAY)),
                        amount = entry.value.coerceIn(1, 64),
                    ),
                )
            } else {
                inventory.setItem(
                    slot,
                    createButton(
                        material = Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        name = Component.text("具材スロット", NamedTextColor.GRAY),
                        lore = listOf(Component.text("下の所持品から対応具材をクリックで投入", NamedTextColor.DARK_GRAY)),
                    ),
                )
            }
        }

        inventory.setItem(
            CauldronGuiState.SLOT_COLLECTION,
            createButton(
                material = Material.BOOK,
                name = Component.text("大釜シチュー図鑑", NamedTextColor.LIGHT_PURPLE),
                lore = listOf(Component.text("▶ 左クリック: 図鑑を開く", NamedTextColor.YELLOW)),
            ),
        )

        if (batch != null) {
            if (batch.status == CauldronBatchStatus.PREPARING) {
                inventory.setItem(
                    CauldronGuiState.SLOT_CANCEL,
                    createButton(
                        material = Material.ORANGE_DYE,
                        name = Component.text("仕込みを取りやめる", NamedTextColor.YELLOW),
                        lore = listOf(Component.text("▶ 左クリック: 投入素材をすべて返却", NamedTextColor.YELLOW)),
                    ),
                )
            } else if (!isReady) {
                inventory.setItem(
                    CauldronGuiState.SLOT_CANCEL,
                    createButton(
                        material = if (discardArmed) Material.TNT else Material.RED_DYE,
                        name =
                        Component.text(
                            if (discardArmed) "本当に破棄する（最終確認）" else "煮込みを破棄する",
                            NamedTextColor.RED,
                        ),
                        lore =
                        listOf(
                            Component.text("煮込み途中の素材は戻りません。", NamedTextColor.GRAY),
                            Component.text(
                                if (discardArmed) "▶ もう一度クリックで破棄" else "▶ 左クリック: 確認へ",
                                NamedTextColor.YELLOW,
                            ),
                        ),
                    ),
                )
            }
        }

        val actionButton =
            when {
                batch?.status == CauldronBatchStatus.SIMMERING && isReady ->
                    createButton(
                        material = Material.SUSPICIOUS_STEW,
                        name = Component.text("シチューを受け取る！", NamedTextColor.GOLD),
                        lore = listOf(
                            Component.text("▶ 左クリック: 完成品 (${batch.bowlCount} 皿) を受け取る", NamedTextColor.YELLOW),
                        ),
                    )

                batch?.status == CauldronBatchStatus.SIMMERING ->
                    createButton(
                        material = Material.CLOCK,
                        name = Component.text("煮込み中...", NamedTextColor.AQUA),
                        lore = listOf(Component.text("完成すると湯気と光でお知らせします。", NamedTextColor.GRAY)),
                    )

                else -> {
                    val canStart =
                        fireType != null &&
                            bowlCount > 0 &&
                            ingredientEntries.isNotEmpty() &&
                            (hasWaterBucket || cauldronWaterLevel >= 1)
                    createButton(
                        material = if (canStart) Material.BLAZE_POWDER else Material.GRAY_DYE,
                        name =
                        Component.text(
                            if (canStart) "煮込みを開始する" else "まだ開始できません",
                            if (canStart) NamedTextColor.GREEN else NamedTextColor.RED,
                        ),
                        lore =
                        listOf(
                            Component.text("必要条件: 点灯焚き火 + ボウル + 水源 + 具材", NamedTextColor.GRAY),
                            Component.text("煮込み時間: 約 ${service.getConfig().durationSeconds} 秒", NamedTextColor.YELLOW),
                        ),
                    )
                }
            }
        inventory.setItem(CauldronGuiState.SLOT_ACTION, actionButton)

        inventory.setItem(
            CauldronGuiState.SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: 画面を閉じる", NamedTextColor.YELLOW)),
            ),
        )

        return inventory
    }

    private fun reopen(player: Player, block: Block, discardArmed: Boolean = false) {
        plugin.server.scheduler.runTask(
            plugin,
            Runnable {
                if (player.isOnline && player.openInventory.topInventory.holder is CauldronGuiHolder) {
                    open(player, block, discardArmed)
                }
            },
        )
    }

    private fun consumeFromPlayerItem(player: Player, slot: Int, item: ItemStack, amount: Int) {
        val remaining = item.amount - amount
        if (remaining <= 0) {
            player.inventory.setItem(slot, null)
        } else {
            val copy = item.clone()
            copy.amount = remaining
            player.inventory.setItem(slot, copy)
        }
    }

    private fun giveOrDrop(player: Player, item: ItemStack) {
        val leftovers = player.inventory.addItem(item)
        for (leftover in leftovers.values) {
            player.world.dropItemNaturally(player.location, leftover)
        }
    }

    private fun giveOrDropStack(player: Player, material: Material, totalAmount: Int) {
        var remaining = totalAmount
        val maxStack = material.maxStackSize.coerceAtLeast(1)
        while (remaining > 0) {
            val take = minOf(remaining, maxStack)
            giveOrDrop(player, ItemStack(material, take))
            remaining -= take
        }
    }

    private fun createButton(material: Material, name: Component, lore: List<Component>, amount: Int = 1): ItemStack {
        val item = ItemStack(material, amount)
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

    private fun playSound(player: Player, sound: CauldronGuiSound) {
        val bukkitSound =
            when (sound) {
                CauldronGuiSound.CLICK -> Sound.UI_BUTTON_CLICK
                CauldronGuiSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }

    companion object {
        private val ALLOWED_BOTTOM_CLICKS =
            setOf(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT)

        fun isCauldronBlock(type: Material): Boolean = type == Material.CAULDRON || type == Material.WATER_CAULDRON

        fun detectLitFireBelow(cauldronBlock: Block): StewFireType? {
            val below = cauldronBlock.getRelative(0, -1, 0)
            val fireType =
                when (below.type) {
                    Material.CAMPFIRE -> StewFireType.CAMPFIRE
                    Material.SOUL_CAMPFIRE -> StewFireType.SOUL_CAMPFIRE
                    else -> return null
                }
            val lightable = below.blockData as? Lightable ?: return fireType
            return if (lightable.isLit) fireType else null
        }

        fun getCauldronWaterLevel(cauldronBlock: Block): Int {
            if (cauldronBlock.type != Material.WATER_CAULDRON) return 0
            val levelled = cauldronBlock.blockData as? Levelled ?: return 0
            return levelled.level
        }

        fun consumeCauldronWaterLevel(cauldronBlock: Block): Boolean {
            if (cauldronBlock.type != Material.WATER_CAULDRON) return false
            val levelled = cauldronBlock.blockData as? Levelled ?: return false
            if (levelled.level <= 0) return false
            if (levelled.level == 1) {
                cauldronBlock.type = Material.CAULDRON
            } else {
                levelled.level -= 1
                cauldronBlock.blockData = levelled
            }
            return true
        }

        fun Block.toCauldronPos(): CauldronPos = CauldronPos(world.name, x, y, z)
    }
}
