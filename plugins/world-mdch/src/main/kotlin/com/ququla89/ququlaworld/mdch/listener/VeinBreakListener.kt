package com.ququla89.ququlaworld.mdch.listener

import com.ququla89.ququlaworld.mdch.config.MdchMode
import com.ququla89.ququlaworld.mdch.config.WorldMdchConfig
import com.ququla89.ququlaworld.mdch.service.BlockPos
import com.ququla89.ququlaworld.mdch.service.ToolDurabilityGuard
import com.ququla89.ququlaworld.mdch.service.VeinSearch
import com.ququla89.ququlaworld.mdch.service.WorldMdchService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.block.data.type.Leaves
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.Damageable
import java.util.UUID

class VeinBreakListener(
    private val service: WorldMdchService,
    private val callBlockBreakEvent: (BlockBreakEvent) -> Unit = { event ->
        event.player.server.pluginManager.callEvent(event)
    },
) : Listener {
    private val activeBreakers = HashSet<UUID>()

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onBlockBreak(event: BlockBreakEvent) {
        val player = event.player
        if (!activeBreakers.add(player.uniqueId)) return
        try {
            handleVeinBreak(event)
        } finally {
            activeBreakers.remove(player.uniqueId)
        }
    }

    private fun handleVeinBreak(event: BlockBreakEvent) {
        val player = event.player
        if (player.gameMode != GameMode.SURVIVAL) return
        if (!player.isSneaking) return

        val initialTool = player.inventory.itemInMainHand
        val initialToolType = initialTool.type
        val originBlock = event.block
        val originMaterial = originBlock.type
        val config = service.config

        val mode = resolveMode(originBlock, initialTool, config) ?: return
        if (!service.getSettings(player.uniqueId).isEnabled(mode)) return

        val world = originBlock.world
        val originPos = BlockPos(originBlock.x, originBlock.y, originBlock.z)

        val candidates =
            when (mode) {
                MdchMode.MINE -> {
                    val targetGroup = WorldMdchConfig.oreGroupKey(originMaterial)
                    VeinSearch.findConnectedBlocks(
                        origin = originPos,
                        maxCount = config.mineMaxBlocks,
                        offsets = VeinSearch.NEIGHBORS_26,
                    ) { pos ->
                        val type = world.getBlockAt(pos.x, pos.y, pos.z).type
                        type in config.mineBlocks && WorldMdchConfig.oreGroupKey(type) == targetGroup
                    }
                }

                MdchMode.DIG -> {
                    val found =
                        VeinSearch.findConnectedBlocks(
                            origin = originPos,
                            maxCount = config.digMaxBlocks,
                            offsets = VeinSearch.NEIGHBORS_6,
                        ) { pos ->
                            world.getBlockAt(pos.x, pos.y, pos.z).type == originMaterial
                        }
                    VeinSearch.sortDigOrder(found)
                }

                MdchMode.CUT ->
                    VeinSearch.findConnectedBlocks(
                        origin = originPos,
                        maxCount = config.cutMaxLogs,
                        offsets = VeinSearch.NEIGHBORS_26_UP_OR_LEVEL,
                    ) { pos ->
                        world.getBlockAt(pos.x, pos.y, pos.z).type == originMaterial
                    }

                MdchMode.MELON ->
                    VeinSearch.findConnectedBlocks(
                        origin = originPos,
                        maxCount = config.melonMaxBlocks,
                        offsets = VeinSearch.NEIGHBORS_26,
                    ) { pos ->
                        world.getBlockAt(pos.x, pos.y, pos.z).type == originMaterial
                    }

                MdchMode.CROP -> return
            }

        var stoppedByDurability = false
        val brokenPositions = ArrayList<BlockPos>(candidates.size)

        for (pos in candidates) {
            val currentTool = player.inventory.itemInMainHand
            if (currentTool.type != initialToolType) break
            if (!canContinueWithTool(currentTool, config.preserveToolDurability)) {
                stoppedByDurability = true
                break
            }

            val targetBlock = world.getBlockAt(pos.x, pos.y, pos.z)
            if (!stillMatchesTarget(targetBlock, currentTool, mode, originMaterial, config)) continue

            if (player.breakBlock(targetBlock)) {
                brokenPositions.add(pos)
            }
        }

        val brokenLogsOrBlocks = brokenPositions.size
        if (brokenLogsOrBlocks > 0) {
            service.recordAction(player.uniqueId, mode, brokenLogsOrBlocks)
        }

        var foliageLabel = "自然葉"
        var brokenFoliage = 0
        if (mode == MdchMode.CUT && (config.breakLeaves || config.breakNetherWarts)) {
            val allLogPositions = listOf(originPos) + brokenPositions
            val foliage = breakSurroundingFoliage(player, world, originMaterial, allLogPositions, config)
            brokenFoliage = foliage.first
            foliageLabel = foliage.second
        }

        if (stoppedByDurability) {
            player.sendActionBar(
                Component.text(
                    "ツールの耐久値が残少のため一括破壊を停止しました（追加破壊: ${brokenLogsOrBlocks}個）",
                    NamedTextColor.YELLOW,
                ),
            )
        } else if (brokenFoliage > 0) {
            player.sendActionBar(
                Component.text(
                    "原木 ${brokenLogsOrBlocks + 1} 本と$foliageLabel $brokenFoliage 個を伐採しました",
                    NamedTextColor.GREEN,
                ),
            )
        }
    }

    private fun resolveMode(originBlock: Block, tool: ItemStack, config: WorldMdchConfig): MdchMode? {
        val blockType = originBlock.type
        val toolType = tool.type
        return when {
            blockType in config.mineBlocks &&
                toolType in WorldMdchConfig.PICKAXES &&
                originBlock.isPreferredTool(tool) -> MdchMode.MINE

            blockType in config.digBlocks && toolType in WorldMdchConfig.SHOVELS -> MdchMode.DIG

            blockType in config.cutLogs && toolType in WorldMdchConfig.AXES -> MdchMode.CUT

            blockType in config.melonBlocks && toolType in WorldMdchConfig.AXES -> MdchMode.MELON

            else -> null
        }
    }

    private fun stillMatchesTarget(
        block: Block,
        tool: ItemStack,
        mode: MdchMode,
        originMaterial: Material,
        config: WorldMdchConfig,
    ): Boolean {
        val type = block.type
        return when (mode) {
            MdchMode.MINE ->
                type in config.mineBlocks &&
                    WorldMdchConfig.oreGroupKey(type) == WorldMdchConfig.oreGroupKey(originMaterial) &&
                    block.isPreferredTool(tool)

            MdchMode.DIG -> type in config.digBlocks && type == originMaterial

            MdchMode.CUT -> type in config.cutLogs && type == originMaterial

            MdchMode.MELON -> type in config.melonBlocks && type == originMaterial

            MdchMode.CROP -> false
        }
    }

    internal fun breakSurroundingFoliage(
        player: Player,
        world: org.bukkit.World,
        originLog: Material,
        allLogPositions: List<BlockPos>,
        config: WorldMdchConfig,
    ): Pair<Int, String> {
        val naturalLeafTypes = WorldMdchConfig.leavesForLog(originLog)
        if (naturalLeafTypes.isNotEmpty()) {
            if (!config.breakLeaves) return 0 to "自然葉"
            val leafPositions =
                VeinSearch.findNaturalLeaves(
                    logOrigins = allLogPositions,
                    maxLeaves = config.maxLeaves,
                    maxDistance = config.leafSearchRadius,
                ) { pos ->
                    val block = world.getBlockAt(pos.x, pos.y, pos.z)
                    if (block.type !in naturalLeafTypes) return@findNaturalLeaves false
                    val leavesData = block.blockData as? Leaves ?: return@findNaturalLeaves false
                    !leavesData.isPersistent
                }
            var count = 0
            for (pos in leafPositions) {
                val leafBlock = world.getBlockAt(pos.x, pos.y, pos.z)
                if (leafBlock.type !in naturalLeafTypes) continue
                val leavesData = leafBlock.blockData as? Leaves ?: continue
                if (leavesData.isPersistent) continue
                if (!canBreakSurroundingBlock(leafBlock, player)) continue
                if (leafBlock.breakNaturally()) {
                    count++
                }
            }
            return count to "自然葉"
        }

        if (!config.breakNetherWarts) return 0 to "ワートブロック"
        val wartType = WorldMdchConfig.netherWartForStem(originLog) ?: return 0 to "ワートブロック"
        val wartPositions =
            VeinSearch.findNaturalLeaves(
                logOrigins = allLogPositions,
                maxLeaves = config.maxLeaves,
                maxDistance = minOf(config.leafSearchRadius, NETHER_WART_MAX_RADIUS),
            ) { pos ->
                world.getBlockAt(pos.x, pos.y, pos.z).type == wartType
            }
        var count = 0
        for (pos in wartPositions) {
            val wartBlock = world.getBlockAt(pos.x, pos.y, pos.z)
            if (wartBlock.type != wartType) continue
            if (!canBreakSurroundingBlock(wartBlock, player)) continue
            if (wartBlock.breakNaturally()) {
                count++
            }
        }
        return count to "ワートブロック"
    }

    private fun canBreakSurroundingBlock(block: Block, player: Player): Boolean {
        val added = activeBreakers.add(player.uniqueId)
        try {
            val breakEvent = BlockBreakEvent(block, player)
            callBlockBreakEvent(breakEvent)
            return !breakEvent.isCancelled
        } finally {
            if (added) {
                activeBreakers.remove(player.uniqueId)
            }
        }
    }

    private fun canContinueWithTool(tool: ItemStack, preserveTool: Boolean): Boolean {
        val meta = tool.itemMeta ?: return true
        if (meta.isUnbreakable) return true
        val damageable = meta as? Damageable ?: return true
        val maxDamage = if (damageable.hasMaxDamage()) damageable.maxDamage else tool.type.maxDurability.toInt()
        val currentDamage = if (damageable.hasDamage()) damageable.damage else 0
        return ToolDurabilityGuard.canBreakExtra(
            currentDamage = currentDamage,
            maxDamage = maxDamage,
            unbreakable = false,
            preserveTool = preserveTool,
        )
    }

    companion object {
        private const val NETHER_WART_MAX_RADIUS = 3
    }
}
