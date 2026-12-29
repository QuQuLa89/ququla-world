package com.ququla89.ququlaworld.seed.gui

import com.ququla89.ququlaworld.seed.item.CraftedSeedItem
import com.ququla89.ququlaworld.seed.listener.SieveListener
import com.ququla89.ququlaworld.seed.service.SeedRank
import com.ququla89.ququlaworld.seed.service.WorldSeedService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.util.Locale

class SieveGui(
    private val plugin: Plugin,
    private val service: WorldSeedService,
    private val craftedSeedItem: CraftedSeedItem,
    private val collectionGui: SeedCollectionGui,
) : Listener {
    fun open(player: Player, block: Block, stagedSeeds: LinkedHashMap<Material, Int> = linkedMapOf()) {
        val pos = TowerPos(block.world.name, block.x, block.y, block.z)
        val inventory = buildInventory(pos, stagedSeeds)
        player.openInventory(inventory)
    }

    fun returnAllStagedSeedsOnDisable() {
        flushOnlinePlayersOnDisable(
            players = plugin.server.onlinePlayers,
            holderOf = { player -> player.openInventory.topInventory.holder as? SieveGuiHolder },
            refund = { player, holder -> refundAll(player, holder) },
            closeInventory = { player -> player.closeInventory() },
            onError = { player, error ->
                plugin.logger.warning(
                    "Failed to return staged sieve seeds for ${player.name} on disable: ${error.message}",
                )
            },
        )
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClose(event: InventoryCloseEvent) {
        val holder = event.view.topInventory.holder as? SieveGuiHolder ?: return
        val player = event.player as? Player ?: return
        refundAll(player, holder)
    }

    @EventHandler
    fun onPlayerQuit(event: PlayerQuitEvent) {
        val holder = event.player.openInventory.topInventory.holder as? SieveGuiHolder ?: return
        refundAll(event.player, holder)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onPlayerDeath(event: PlayerDeathEvent) {
        val holder = event.player.openInventory.topInventory.holder as? SieveGuiHolder ?: return
        if (event.keepInventory) {
            refundAll(event.player, holder)
        } else {
            drainStagedSeedsToDrops(holder, event.drops)
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder is SieveGuiHolder) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? SieveGuiHolder ?: return
        event.isCancelled = true

        val player = event.whoClicked as? Player ?: return
        val world = plugin.server.getWorld(holder.pos.world)
        val topBlock = world?.getBlockAt(holder.pos.x, holder.pos.y, holder.pos.z)
        if (topBlock == null ||
            !SieveListener.isSieveTower(
                topBlock.type,
                topBlock.getRelative(0, -1, 0).type,
                topBlock.getRelative(0, -2, 0).type,
            )
        ) {
            refundAll(player, holder)
            player.closeInventory()
            player.sendMessage(
                Component.text("選別機が壊れていたため操作を中断し、投入中の種を返却しました。", NamedTextColor.RED),
            )
            return
        }
        val topSize = event.view.topInventory.size
        if (event.rawSlot >= topSize) {
            handleBottomClick(player, holder, event)
            return
        }

        val totalStaged = holder.stagedSeeds.values.sum()
        when (val action = SieveGuiState.resolveTopClick(event.rawSlot, totalStaged)) {
            SieveAction.OpenCollection -> {
                playSound(player, SieveGuiSound.CLICK)
                refundAll(player, holder)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline) {
                            collectionGui.open(player)
                        }
                    },
                )
            }

            SieveAction.Close -> {
                playSound(player, SieveGuiSound.CLICK)
                refundAll(player, holder)
                plugin.server.scheduler.runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline) {
                            player.closeInventory()
                        }
                    },
                )
            }

            SieveAction.RefundStaged -> {
                playSound(player, SieveGuiSound.CLICK)
                refundAll(player, holder)
                player.sendMessage(Component.text("投入していた種を返却しました。", NamedTextColor.YELLOW))
                refreshInPlace(holder)
            }

            SieveAction.ExecuteSieve -> executeSieve(player, holder)

            is SieveAction.Deny -> {
                playSound(player, SieveGuiSound.DENY)
                if (!action.message.isNullOrBlank()) {
                    player.sendMessage(Component.text(action.message, NamedTextColor.RED))
                }
            }

            SieveAction.Ignore -> Unit
        }
    }

    private fun handleBottomClick(player: Player, holder: SieveGuiHolder, event: InventoryClickEvent) {
        if (event.click !in ALLOWED_BOTTOM_CLICKS) return
        val clickedItem = event.currentItem ?: return
        if (clickedItem.type.isAir || clickedItem.amount <= 0) return

        if (!CraftedSeedItem.isVanillaSeed(clickedItem, service.getConfig())) {
            playSound(player, SieveGuiSound.DENY)
            player.sendMessage(Component.text("バニラの対応種のみ投入できます。", NamedTextColor.YELLOW))
            return
        }

        val currentTotal = holder.stagedSeeds.values.sum()
        val remainingSpace = (service.getConfig().maxBatchSeeds - currentTotal).coerceAtLeast(0)
        if (remainingSpace <= 0) {
            playSound(player, SieveGuiSound.DENY)
            player.sendMessage(
                Component.text("1回に投入できる種は最大 ${service.getConfig().maxBatchSeeds} 個までです。", NamedTextColor.RED),
            )
            return
        }

        val requestAmount = if (event.isShiftClick) clickedItem.amount else 1
        val toAdd = minOf(requestAmount, remainingSpace)
        val remainingInSlot = clickedItem.amount - toAdd
        if (remainingInSlot <= 0) {
            player.inventory.setItem(event.slot, null)
        } else {
            player.inventory.setItem(event.slot, clickedItem.clone().also { it.amount = remainingInSlot })
        }

        holder.stagedSeeds[clickedItem.type] = (holder.stagedSeeds[clickedItem.type] ?: 0) + toAdd
        playSound(player, SieveGuiSound.CLICK)
        refreshInPlace(holder)
    }

    private fun executeSieve(player: Player, holder: SieveGuiHolder) {
        val snapshot = LinkedHashMap(holder.stagedSeeds)
        holder.stagedSeeds.clear()
        if (snapshot.isEmpty()) {
            playSound(player, SieveGuiSound.DENY)
            return
        }

        val summary = service.sieveAll(player.uniqueId, snapshot)
        for (result in summary.results) {
            for ((rank, count) in result.selectedByRank) {
                if (count <= 0) continue
                giveOrDropStack(player, craftedSeedItem.create(result.seed, rank, 1), count)
            }
        }
        if (summary.totalBoneMeal > 0) {
            giveOrDropMaterial(player, Material.BONE_MEAL, summary.totalBoneMeal)
        }

        val world = plugin.server.getWorld(holder.pos.world)
        if (world != null && world.isChunkLoaded(holder.pos.x shr 4, holder.pos.z shr 4)) {
            val loc =
                org.bukkit.Location(
                    world,
                    holder.pos.x + 0.5,
                    holder.pos.y + 1.0,
                    holder.pos.z + 0.5,
                )
            world.spawnParticle(
                if (summary.totalSelected > 0) Particle.HAPPY_VILLAGER else Particle.SMOKE,
                loc,
                10,
                0.25,
                0.2,
                0.25,
                0.02,
            )
            if (summary.results.any { it.selectedByRank.containsKey(SeedRank.EXQUISITE) }) {
                world.spawnParticle(Particle.END_ROD, loc, 8, 0.25, 0.3, 0.25, 0.04)
            }
        }

        if (summary.totalSelected > 0) {
            player.playSound(player.location, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f)
            player.sendMessage(
                Component.text(
                    "選別完了！ ${summary.totalInput} 個中、厳選の種を ${summary.totalSelected} 粒発見しました！（骨粉 +${summary.totalBoneMeal}）",
                    NamedTextColor.GOLD,
                ),
            )
            for (result in summary.results) {
                for (rank in SeedRank.entries.reversed()) {
                    val count = result.selectedByRank[rank] ?: continue
                    if (count <= 0) continue
                    player.sendMessage(
                        Component.text(
                            "・[${rank.displayName}] ${result.seed.displayName} x$count",
                            CraftedSeedItem.rankColor(rank),
                        ),
                    )
                }
            }
        } else {
            player.playSound(player.location, Sound.BLOCK_COMPOSTER_FILL, 0.9f, 0.9f)
            player.sendMessage(
                Component.text(
                    "選別完了: ${summary.totalInput} 個をふるいましたが今回は不発でした（副産物の骨粉 +${summary.totalBoneMeal}）。",
                    NamedTextColor.GRAY,
                ),
            )
        }

        refreshInPlace(holder)
    }

    private fun refundAll(player: Player, holder: SieveGuiHolder) {
        drainStagedSeeds(holder) { material, count ->
            giveOrDropMaterial(player, material, count)
        }
    }

    private fun buildInventory(pos: TowerPos, stagedSeeds: LinkedHashMap<Material, Int>): Inventory {
        val holder = SieveGuiHolder(pos, stagedSeeds)
        val inventory =
            Bukkit.createInventory(
                holder,
                SieveGuiState.SIZE,
                noItalic(Component.text("種ふるい選別機", NamedTextColor.GOLD)),
            )
        holder.bind(inventory)
        populateInventory(inventory, holder)
        return inventory
    }

    private fun refreshInPlace(holder: SieveGuiHolder) {
        populateInventory(holder.inventory, holder)
    }

    private fun populateInventory(inventory: Inventory, holder: SieveGuiHolder) {
        val filler = createFiller()
        for (slot in 0 until SieveGuiState.SIZE) {
            inventory.setItem(slot, filler)
        }

        val totalStaged = holder.stagedSeeds.values.sum()
        val maxBatch = service.getConfig().maxBatchSeeds

        inventory.setItem(
            SieveGuiState.SLOT_STATUS,
            createButton(
                material = Material.COMPOSTER,
                name = Component.text("投入中の種: $totalStaged / $maxBatch", NamedTextColor.YELLOW),
                lore =
                listOf(
                    Component.text("下の所持品からバニラの種をクリックで投入します。", NamedTextColor.GRAY),
                    Component.text("Shift+クリックでスタックまとめて投入できます。", NamedTextColor.AQUA),
                ),
            ),
        )

        val entries = holder.stagedSeeds.entries.toList()
        for (offset in 0..(SieveGuiState.SLOT_SEED_END - SieveGuiState.SLOT_SEED_START)) {
            val slot = SieveGuiState.SLOT_SEED_START + offset
            val entry = entries.getOrNull(offset)
            if (entry != null) {
                val seed = service.getConfig().getSeed(entry.key)
                val name = seed?.displayName ?: entry.key.name
                val chancePct =
                    if (seed != null) String.format(Locale.ROOT, "%.1f", seed.selectChance * 100.0) else "?"
                inventory.setItem(
                    slot,
                    createButton(
                        material = entry.key,
                        name = Component.text("$name x${entry.value}", NamedTextColor.GREEN),
                        lore =
                        listOf(
                            Component.text("厳選当選率: 約 $chancePct% / 粒", NamedTextColor.GOLD),
                            Component.text("※外れた種も一定確率で骨粉になります。", NamedTextColor.GRAY),
                        ),
                        amount = entry.value.coerceIn(1, 64),
                    ),
                )
            } else {
                inventory.setItem(
                    slot,
                    createButton(
                        material = Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        name = Component.text("種スロット", NamedTextColor.GRAY),
                        lore = listOf(Component.text("下の所持品から対応種をクリックで投入", NamedTextColor.DARK_GRAY)),
                    ),
                )
            }
        }

        val w = service.getConfig().rankWeights
        val totalW = w.total.coerceAtLeast(1.0)
        inventory.setItem(
            SieveGuiState.SLOT_ODDS_INFO,
            createButton(
                material = Material.PAPER,
                name = Component.text("当選ランク比率", NamedTextColor.AQUA),
                lore =
                listOf(
                    Component.text(
                        "選りすぐり: ${formatPct(w.common / totalW)}%",
                        NamedTextColor.WHITE,
                    ),
                    Component.text("特選: ${formatPct(w.fine / totalW)}%", NamedTextColor.GREEN),
                    Component.text("極選: ${formatPct(w.prime / totalW)}%", NamedTextColor.AQUA),
                    Component.text("幻の一粒: ${formatPct(w.exquisite / totalW)}%", NamedTextColor.GOLD),
                ),
            ),
        )

        inventory.setItem(
            SieveGuiState.SLOT_COLLECTION,
            createButton(
                material = Material.BOOK,
                name = Component.text("厳選の種図鑑", NamedTextColor.LIGHT_PURPLE),
                lore = listOf(Component.text("▶ 左クリック: 図鑑を開く（投入種は返却）", NamedTextColor.YELLOW)),
            ),
        )

        if (totalStaged > 0) {
            inventory.setItem(
                SieveGuiState.SLOT_REFUND,
                createButton(
                    material = Material.ORANGE_DYE,
                    name = Component.text("投入種を取り出す", NamedTextColor.YELLOW),
                    lore = listOf(Component.text("▶ 左クリック: 投入中の種を返却", NamedTextColor.YELLOW)),
                ),
            )
        }

        inventory.setItem(
            SieveGuiState.SLOT_EXECUTE,
            createButton(
                material = if (totalStaged > 0) Material.EMERALD else Material.GRAY_DYE,
                name =
                Component.text(
                    if (totalStaged > 0) "選別を実行する！ ($totalStaged 個)" else "種を投入してください",
                    if (totalStaged > 0) NamedTextColor.GREEN else NamedTextColor.RED,
                ),
                lore =
                listOf(
                    Component.text("一括でふるいにかけ、当選品と骨粉を受け取ります。", NamedTextColor.GRAY),
                    Component.text("▶ 左クリック: 選別スタート", NamedTextColor.YELLOW),
                ),
            ),
        )

        inventory.setItem(
            SieveGuiState.SLOT_CLOSE,
            createButton(
                material = Material.BARRIER,
                name = Component.text("閉じる", NamedTextColor.RED),
                lore = listOf(Component.text("▶ 左クリック: 画面を閉じる", NamedTextColor.YELLOW)),
            ),
        )
    }

    private fun giveOrDropMaterial(player: Player, material: Material, totalAmount: Int) {
        giveOrDropStack(player, ItemStack(material, 1), totalAmount)
    }

    private fun giveOrDropStack(player: Player, prototype: ItemStack, totalAmount: Int) {
        var remaining = totalAmount
        val maxStack = prototype.maxStackSize.coerceAtLeast(1)
        val dropDirectly = player.isDead || !player.isOnline
        while (remaining > 0) {
            val take = minOf(remaining, maxStack)
            val stack = prototype.clone().also { it.amount = take }
            if (dropDirectly) {
                player.world.dropItemNaturally(player.location, stack)
            } else {
                val leftovers = player.inventory.addItem(stack)
                for (leftover in leftovers.values) {
                    player.world.dropItemNaturally(player.location, leftover)
                }
            }
            remaining -= take
        }
    }

    private fun formatPct(ratio: Double): String = String.format(Locale.ROOT, "%.1f", ratio * 100.0)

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

    private fun playSound(player: Player, sound: SieveGuiSound) {
        val bukkitSound =
            when (sound) {
                SieveGuiSound.CLICK -> Sound.UI_BUTTON_CLICK
                SieveGuiSound.DENY -> Sound.ENTITY_VILLAGER_NO
            }
        player.playSound(player.location, bukkitSound, 0.7f, 1.0f)
    }

    companion object {
        private val ALLOWED_BOTTOM_CLICKS =
            setOf(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT)

        internal fun drainStagedSeeds(
            holder: SieveGuiHolder,
            giveMaterial: (Material, Int) -> Unit,
        ): Map<Material, Int> {
            if (holder.stagedSeeds.isEmpty()) return emptyMap()
            val snapshot = LinkedHashMap(holder.stagedSeeds)
            holder.stagedSeeds.clear()
            for ((material, count) in snapshot) {
                if (count > 0) {
                    giveMaterial(material, count)
                }
            }
            return snapshot
        }

        internal fun drainStagedSeedsToDrops(
            holder: SieveGuiHolder,
            drops: MutableList<ItemStack>,
            maxStackSizeProvider: (Material) -> Int = { it.maxStackSize.coerceAtLeast(1) },
            itemFactory: (Material, Int) -> ItemStack = { mat, amt -> ItemStack(mat, amt) },
        ): Map<Material, Int> = drainStagedSeeds(holder) { material, count ->
            var remaining = count
            val maxStack = maxStackSizeProvider(material).coerceAtLeast(1)
            while (remaining > 0) {
                val take = minOf(remaining, maxStack)
                drops.add(itemFactory(material, take))
                remaining -= take
            }
        }

        internal fun <P> flushOnlinePlayersOnDisable(
            players: Iterable<P>,
            holderOf: (P) -> SieveGuiHolder?,
            refund: (P, SieveGuiHolder) -> Unit,
            closeInventory: (P) -> Unit,
            onError: (P, Throwable) -> Unit = { _, _ -> },
        ): Int {
            var flushedCount = 0
            for (player in players) {
                runCatching {
                    val holder = holderOf(player) ?: return@runCatching
                    refund(player, holder)
                    closeInventory(player)
                    flushedCount++
                }.onFailure { error ->
                    onError(player, error)
                }
            }
            return flushedCount
        }
    }
}
