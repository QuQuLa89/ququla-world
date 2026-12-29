package com.ququla89.ququlaworld.meat.listener

import com.ququla89.ququlaworld.core.service.WorldCoreService
import com.ququla89.ququlaworld.meat.config.MeatDefinition
import com.ququla89.ququlaworld.meat.config.WoodDefinition
import com.ququla89.ququlaworld.meat.item.SmokedMeatItem
import com.ququla89.ququlaworld.meat.service.CampfireKind
import com.ququla89.ququlaworld.meat.service.JobSyncStatus
import com.ququla89.ququlaworld.meat.service.SmokingCalculator
import com.ququla89.ququlaworld.meat.service.WorldMeatService
import com.ququla89.ququlaworld.meat.storage.BarrelPos
import com.ququla89.ququlaworld.meat.storage.SmokingJob
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Server
import org.bukkit.Sound
import org.bukkit.block.Barrel
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.data.type.Campfire
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryMoveItemEvent
import org.bukkit.event.inventory.InventoryOpenEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import java.util.UUID

internal enum class DueJobResolution {
    COMPLETED,
    RESET,
    CANCELLED,
}

private data class BarrelContentsScan(
    val meatCountsByMaterial: Map<Material, Int>,
    val woodCountsByMaterial: Map<Material, Int>,
    val woodCountsByDef: Map<WoodDefinition, Int>,
    val meatSlots: List<Pair<Int, MeatDefinition>>,
    val woodSlots: List<Int>,
    val totalMeatCount: Int,
    val totalWoodCount: Int,
)

class SmokerBarrelListener(
    private val service: WorldMeatService,
    private val smokedMeatItem: SmokedMeatItem,
    private val server: Server,
) : Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryOpen(event: InventoryOpenEvent) {
        val barrel = event.inventory.getHolder(false) as? Barrel ?: return
        if (event.inventory.viewers.any { it != event.player }) return
        val pos = barrel.block.toBarrelPos()
        val job = service.getJob(pos) ?: return
        val player = event.player as? Player
        val campfire = detectLitCampfire(barrel.block)
        val now = service.currentEpochSeconds()
        if (now >= job.readyAtEpochSec) {
            val scan = scanBarrel(barrel.inventory)
            val resolution =
                resolveDueJob(
                    service = service,
                    job = job,
                    actorId = player?.uniqueId ?: job.ownerId,
                    campfire = campfire,
                    meatCounts = scan.meatCountsByMaterial,
                    woodCounts = scan.woodCountsByMaterial,
                    allowReset = true,
                    onComplete = { executeCompletion(barrel, job, scan, notifyPlayer = player) },
                )
            when (resolution) {
                DueJobResolution.COMPLETED -> Unit

                DueJobResolution.RESET -> {
                    val updatedJob = service.getJob(pos)
                    val remaining = ((updatedJob?.readyAtEpochSec ?: now) - now).coerceAtLeast(0L)
                    val durationText = WorldCoreService.formatRemainingDuration(remaining)
                    player?.sendMessage(
                        Component.text(
                            "中身または火種が変更されていたため燻製タイマーをリセットしました！（完成まで: 約 $durationText）",
                            NamedTextColor.YELLOW,
                        ),
                    )
                }

                DueJobResolution.CANCELLED -> {
                    val reason =
                        if (campfire != job.campfireKind) {
                            "下の焚き火が消えたため、燻製が中断されました。"
                        } else {
                            "材料が不足したため、燻製が中断されました。"
                        }
                    player?.sendMessage(Component.text(reason, NamedTextColor.YELLOW))
                }
            }
        } else if (campfire != job.campfireKind) {
            service.cancelJob(pos)
            player?.sendMessage(
                Component.text("下の焚き火が消えたため、燻製が中断されました。", NamedTextColor.YELLOW),
            )
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    fun onInventoryClose(event: InventoryCloseEvent) {
        val player = event.player as? Player ?: return
        val barrel = event.inventory.getHolder(false) as? Barrel ?: return
        // Bukkit の InventoryCloseEvent 時点では閉じた本人がまだ viewers に含まれている
        if (event.inventory.viewers.count { it != player } > 0) return

        val block = barrel.block
        val pos = block.toBarrelPos()
        val existingJob = service.getJob(pos)
        val campfire = detectLitCampfire(block)
        val now = service.currentEpochSeconds()
        val scan = scanBarrel(barrel.inventory)

        if (existingJob != null && now >= existingJob.readyAtEpochSec) {
            if (completeSmoking(barrel, existingJob, notifyPlayer = player, campfire = campfire, scan = scan)) {
                return
            }
        }

        if (campfire == null || scan.totalMeatCount <= 0 || scan.totalWoodCount <= 0) {
            if (existingJob != null) {
                service.cancelJob(pos)
                player.sendMessage(
                    Component.text("材料または焚き火が不足したため、燻製を中断しました。", NamedTextColor.YELLOW),
                )
            }
            return
        }

        val fingerprint =
            SmokingCalculator.buildFingerprint(
                meatCounts = scan.meatCountsByMaterial,
                woodCounts = scan.woodCountsByMaterial,
                campfireKind = campfire,
            )
        val result = service.startOrKeepJob(pos, player.uniqueId, campfire, fingerprint)
        val remaining = (result.job.readyAtEpochSec - now).coerceAtLeast(0L)
        val durationText = WorldCoreService.formatRemainingDuration(remaining)

        when (result.status) {
            JobSyncStatus.STARTED -> {
                player.playSound(block.location.add(0.5, 0.5, 0.5), Sound.BLOCK_CAMPFIRE_CRACKLE, 0.9f, 1.0f)
                player.sendMessage(
                    Component.text(
                        "燻製を開始しました！（生肉 ${scan.totalMeatCount} 個 / 原木 ${scan.totalWoodCount} 本 / 火種: ${campfire.displayName} / 完成まで: 約 $durationText）",
                        NamedTextColor.GREEN,
                    ),
                )
            }

            JobSyncStatus.RESET -> {
                player.playSound(block.location.add(0.5, 0.5, 0.5), Sound.BLOCK_CAMPFIRE_CRACKLE, 0.8f, 1.1f)
                player.sendMessage(
                    Component.text(
                        "中身が変更されたため燻製タイマーをリセットしました！（完成まで: 約 $durationText）",
                        NamedTextColor.YELLOW,
                    ),
                )
            }

            JobSyncStatus.UNCHANGED -> {
                player.sendMessage(
                    Component.text(
                        "燻製を継続中です（完成まで: 約 $durationText）",
                        NamedTextColor.GRAY,
                    ),
                )
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockBreak(event: BlockBreakEvent) {
        val block = event.block
        if (block.type == Material.BARREL) {
            tryCompleteIfDueOrCancel(
                barrelBlock = block,
                notifyPlayer = event.player,
                cancelMessage = "樽が破壊されたため燻製を中断しました。",
            )
            return
        }

        if (block.type == Material.CAMPFIRE || block.type == Material.SOUL_CAMPFIRE) {
            tryCompleteIfDueOrCancel(
                barrelBlock = block.getRelative(BlockFace.UP),
                notifyPlayer = event.player,
                cancelMessage = "下の焚き火が壊されたため燻製を中断しました。",
            )
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityExplode(event: EntityExplodeEvent) {
        handleAffectedBlocks(event.blockList())
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockExplode(event: BlockExplodeEvent) {
        handleAffectedBlocks(event.blockList())
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityChangeBlock(event: EntityChangeBlockEvent) {
        cancelIfJobOrBelowJob(event.block)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onInventoryMoveItem(event: InventoryMoveItemEvent) {
        if (event.source.type != InventoryType.BARREL && event.destination.type != InventoryType.BARREL) return
        val sourceBarrel = event.source.getHolder(false) as? Barrel
        if (sourceBarrel != null && service.hasActiveJob(sourceBarrel.block.toBarrelPos())) {
            event.isCancelled = true
            return
        }
        val destBarrel = event.destination.getHolder(false) as? Barrel
        if (destBarrel != null && service.hasActiveJob(destBarrel.block.toBarrelPos())) {
            event.isCancelled = true
        }
    }

    fun tickActiveJobs() {
        val now = service.currentEpochSeconds()
        for (job in service.getAllJobs()) {
            val pos = job.pos
            val world = server.getWorld(pos.world) ?: continue
            if (!world.isChunkLoaded(pos.x shr 4, pos.z shr 4)) continue

            val block = world.getBlockAt(pos.x, pos.y, pos.z)
            if (block.type != Material.BARREL) {
                service.cancelJob(pos)
                continue
            }
            val barrel = block.state as? Barrel ?: continue
            val campfire = detectLitCampfire(block)
            if (campfire != job.campfireKind) {
                service.cancelJob(pos)
                server.getPlayer(job.ownerId)?.sendMessage(
                    Component.text("下の焚き火が消えたため、燻製が中断されました。", NamedTextColor.YELLOW),
                )
                continue
            }

            if (now >= job.readyAtEpochSec) {
                if (barrel.inventory.viewers.isEmpty()) {
                    val scan = scanBarrel(barrel.inventory)
                    resolveDueJob(
                        service = service,
                        job = job,
                        actorId = job.ownerId,
                        campfire = campfire,
                        meatCounts = scan.meatCountsByMaterial,
                        woodCounts = scan.woodCountsByMaterial,
                        allowReset = true,
                        onComplete = {
                            executeCompletion(barrel, job, scan, notifyPlayer = server.getPlayer(job.ownerId))
                        },
                    )
                } else {
                    // 閲覧中は完了を保留しつつ合図パーティクルのみ出す
                    spawnParticles(block, job.campfireKind, ready = true)
                }
            } else {
                spawnParticles(block, job.campfireKind, ready = false)
            }
        }
    }

    private fun completeSmoking(
        barrel: Barrel,
        job: SmokingJob,
        notifyPlayer: Player?,
        campfire: CampfireKind? = detectLitCampfire(barrel.block),
        scan: BarrelContentsScan = scanBarrel(barrel.inventory),
    ): Boolean {
        if (!matchesJob(job, campfire, scan.meatCountsByMaterial, scan.woodCountsByMaterial)) {
            return false
        }
        executeCompletion(barrel, job, scan, notifyPlayer)
        return true
    }

    private fun executeCompletion(barrel: Barrel, job: SmokingJob, scan: BarrelContentsScan, notifyPlayer: Player?) {
        val pos = barrel.block.toBarrelPos()
        if (scan.totalMeatCount <= 0 || scan.totalWoodCount <= 0) {
            service.cancelJob(pos)
            return
        }

        val outcome =
            SmokingCalculator.calculate(
                woodCounts = scan.woodCountsByDef,
                totalMeatCount = scan.totalMeatCount,
                campfireKind = job.campfireKind,
            )

        val producedByMeatId = linkedMapOf<String, Int>()
        for ((slot, meatDef) in scan.meatSlots) {
            val rawItem = barrel.inventory.getItem(slot) ?: continue
            val amount = rawItem.amount
            val smoked = smokedMeatItem.create(meatDef, amount, outcome)
            barrel.inventory.setItem(slot, smoked)
            producedByMeatId[meatDef.id] = (producedByMeatId[meatDef.id] ?: 0) + amount
        }
        for (woodSlot in scan.woodSlots) {
            barrel.inventory.setItem(woodSlot, null)
        }

        service.cancelJob(pos)
        service.recordSmokingCompleted(job.ownerId, producedByMeatId, outcome)

        val loc = barrel.block.location.add(0.5, 1.05, 0.5)
        spawnParticles(barrel.block, job.campfireKind, ready = true)
        loc.world?.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.2f)

        val message =
            Component.text(
                "燻製肉が ${scan.totalMeatCount} 個完成しました！ [${outcome.rank.displayName}]（香り: ${
                    SmokedMeatItem.formatScore(outcome.aroma)
                } / 旨味: ${SmokedMeatItem.formatScore(outcome.umami)}）",
                SmokedMeatItem.rankColor(outcome.rank),
            )
        val owner = server.getPlayer(job.ownerId)
        if (owner != null && owner.isOnline) {
            owner.sendMessage(message)
        }
        if (notifyPlayer != null && notifyPlayer.isOnline && notifyPlayer.uniqueId != job.ownerId) {
            notifyPlayer.sendMessage(message)
        }
    }

    private fun scanBarrel(inventory: Inventory): BarrelContentsScan {
        val config = service.getConfig()
        val meatCountsByMat = linkedMapOf<Material, Int>()
        val woodCountsByMat = linkedMapOf<Material, Int>()
        val woodCountsByDef = linkedMapOf<WoodDefinition, Int>()
        val meatSlots = mutableListOf<Pair<Int, MeatDefinition>>()
        val woodSlots = mutableListOf<Int>()
        var totalMeat = 0
        var totalWood = 0

        for (slot in 0 until inventory.size) {
            val item = inventory.getItem(slot) ?: continue
            if (item.amount <= 0 || WorldCoreService.isAirMaterial(item.type)) continue
            // WorldFisher のカスタム魚（COD/SALMON）や名付け品等を誤って燻製しないよう通常バニラ品を必須条件にする
            if (!item.persistentDataContainer.isEmpty || !WorldCoreService.isPlainVanillaItem(item)) continue

            val meatDef = config.meatsByRawMaterial[item.type]
            if (meatDef != null) {
                meatCountsByMat[item.type] = (meatCountsByMat[item.type] ?: 0) + item.amount
                meatSlots.add(slot to meatDef)
                totalMeat += item.amount
                continue
            }

            val woodDef = config.woodsByMaterial[item.type]
            if (woodDef != null) {
                woodCountsByMat[item.type] = (woodCountsByMat[item.type] ?: 0) + item.amount
                woodCountsByDef[woodDef] = (woodCountsByDef[woodDef] ?: 0) + item.amount
                woodSlots.add(slot)
                totalWood += item.amount
            }
        }

        return BarrelContentsScan(
            meatCountsByMaterial = meatCountsByMat,
            woodCountsByMaterial = woodCountsByMat,
            woodCountsByDef = woodCountsByDef,
            meatSlots = meatSlots,
            woodSlots = woodSlots,
            totalMeatCount = totalMeat,
            totalWoodCount = totalWood,
        )
    }

    private fun detectLitCampfire(barrelBlock: Block): CampfireKind? {
        val below = barrelBlock.getRelative(BlockFace.DOWN)
        val kind =
            when (below.type) {
                Material.CAMPFIRE -> CampfireKind.NORMAL
                Material.SOUL_CAMPFIRE -> CampfireKind.SOUL
                else -> return null
            }
        val data = below.blockData as? Campfire ?: return null
        return if (data.isLit) kind else null
    }

    private fun spawnParticles(barrelBlock: Block, campfireKind: CampfireKind, ready: Boolean) {
        val center = barrelBlock.location.add(0.5, 1.15, 0.5)
        val world = center.world ?: return
        if (ready) {
            world.spawnParticle(Particle.HAPPY_VILLAGER, center, 12, 0.35, 0.25, 0.35, 0.02)
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, center, 4, 0.2, 0.25, 0.2, 0.01)
        } else {
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, center, 2, 0.18, 0.15, 0.18, 0.01)
            if (campfireKind == CampfireKind.SOUL) {
                world.spawnParticle(Particle.SOUL_FIRE_FLAME, center, 3, 0.25, 0.15, 0.25, 0.01)
            }
        }
    }

    private fun handleAffectedBlocks(blocks: List<Block>) {
        for (block in blocks) {
            cancelIfJobOrBelowJob(block)
        }
    }

    private fun cancelIfJobOrBelowJob(block: Block) {
        if (block.type == Material.BARREL) {
            tryCompleteIfDueOrCancel(block, notifyPlayer = null, cancelMessage = null)
        }
        val above = block.getRelative(BlockFace.UP)
        if (above.type == Material.BARREL) {
            tryCompleteIfDueOrCancel(above, notifyPlayer = null, cancelMessage = null)
        }
    }

    private fun tryCompleteIfDueOrCancel(barrelBlock: Block, notifyPlayer: Player?, cancelMessage: String?) {
        val pos = barrelBlock.toBarrelPos()
        val job = service.getJob(pos) ?: return
        val barrel = barrelBlock.state as? Barrel
        if (barrel != null && service.currentEpochSeconds() >= job.readyAtEpochSec) {
            val campfire = detectLitCampfire(barrelBlock)
            val scan = scanBarrel(barrel.inventory)
            val resolution =
                resolveDueJob(
                    service = service,
                    job = job,
                    actorId = notifyPlayer?.uniqueId ?: job.ownerId,
                    campfire = campfire,
                    meatCounts = scan.meatCountsByMaterial,
                    woodCounts = scan.woodCountsByMaterial,
                    allowReset = false,
                    onComplete = { executeCompletion(barrel, job, scan, notifyPlayer = notifyPlayer) },
                )
            if (resolution == DueJobResolution.COMPLETED) {
                return
            }
        } else {
            service.cancelJob(pos)
        }
        if (cancelMessage != null) {
            notifyPlayer?.sendMessage(Component.text(cancelMessage, NamedTextColor.YELLOW))
        }
    }

    private fun Block.toBarrelPos(): BarrelPos = BarrelPos(world.name, x, y, z)

    companion object {
        internal fun matchesJob(
            job: SmokingJob,
            campfire: CampfireKind?,
            meatCounts: Map<Material, Int>,
            woodCounts: Map<Material, Int>,
        ): Boolean {
            if (campfire == null || campfire != job.campfireKind) return false
            val totalMeat = meatCounts.values.sumOf { it.coerceAtLeast(0) }
            val totalWood = woodCounts.values.sumOf { it.coerceAtLeast(0) }
            if (totalMeat <= 0 || totalWood <= 0) return false
            val currentFingerprint =
                SmokingCalculator.buildFingerprint(
                    meatCounts = meatCounts,
                    woodCounts = woodCounts,
                    campfireKind = campfire,
                )
            return currentFingerprint == job.fingerprint
        }

        internal fun resolveDueJob(
            service: WorldMeatService,
            job: SmokingJob,
            actorId: UUID,
            campfire: CampfireKind?,
            meatCounts: Map<Material, Int>,
            woodCounts: Map<Material, Int>,
            allowReset: Boolean = true,
            onComplete: () -> Unit,
        ): DueJobResolution {
            if (matchesJob(job, campfire, meatCounts, woodCounts)) {
                onComplete()
                return DueJobResolution.COMPLETED
            }
            val totalMeat = meatCounts.values.sumOf { it.coerceAtLeast(0) }
            val totalWood = woodCounts.values.sumOf { it.coerceAtLeast(0) }
            if (allowReset && campfire != null && totalMeat > 0 && totalWood > 0) {
                val fingerprint =
                    SmokingCalculator.buildFingerprint(
                        meatCounts = meatCounts,
                        woodCounts = woodCounts,
                        campfireKind = campfire,
                    )
                service.startOrKeepJob(job.pos, actorId, campfire, fingerprint)
                return DueJobResolution.RESET
            }
            service.cancelJob(job.pos)
            return DueJobResolution.CANCELLED
        }
    }
}
