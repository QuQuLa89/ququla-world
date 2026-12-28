package com.ququla89.ququlaworld.mdch.service

import org.bukkit.Material
import java.util.ArrayDeque

data class BlockPos(val x: Int, val y: Int, val z: Int) {
    fun offset(delta: BlockPos): BlockPos = BlockPos(x + delta.x, y + delta.y, z + delta.z)
}

data class DropEntry(val material: Material, val amount: Int)

data class ReplantPlan(
    val shouldReplant: Boolean,
    val consumeFromInventory: Boolean,
    val remainingDrops: List<DropEntry>,
)

object VeinSearch {
    val NEIGHBORS_6: List<BlockPos> =
        listOf(
            BlockPos(1, 0, 0),
            BlockPos(-1, 0, 0),
            BlockPos(0, 1, 0),
            BlockPos(0, -1, 0),
            BlockPos(0, 0, 1),
            BlockPos(0, 0, -1),
        )

    val NEIGHBORS_26: List<BlockPos> =
        buildList {
            for (dx in -1..1) {
                for (dy in -1..1) {
                    for (dz in -1..1) {
                        if (dx != 0 || dy != 0 || dz != 0) {
                            add(BlockPos(dx, dy, dz))
                        }
                    }
                }
            }
        }

    val NEIGHBORS_26_UP_OR_LEVEL: List<BlockPos> = NEIGHBORS_26.filter { it.y >= 0 }

    fun findConnectedBlocks(
        origin: BlockPos,
        maxCount: Int,
        offsets: List<BlockPos>,
        matches: (BlockPos) -> Boolean,
    ): List<BlockPos> {
        if (maxCount <= 0) return emptyList()
        val visited = HashSet<BlockPos>()
        val queue = ArrayDeque<BlockPos>()
        val result = ArrayList<BlockPos>()

        visited.add(origin)
        queue.add(origin)

        while (queue.isNotEmpty() && result.size < maxCount) {
            val current = queue.removeFirst()
            for (offset in offsets) {
                val next = current.offset(offset)
                if (!visited.add(next)) continue
                if (!matches(next)) continue
                result.add(next)
                queue.add(next)
                if (result.size >= maxCount) {
                    return result
                }
            }
        }
        return result
    }

    fun sortDigOrder(positions: List<BlockPos>): List<BlockPos> =
        positions.sortedWith(compareByDescending<BlockPos> { it.y }.thenBy { it.x }.thenBy { it.z })

    fun findNaturalLeaves(
        logOrigins: Collection<BlockPos>,
        maxLeaves: Int,
        maxDistance: Int,
        isTargetLeaf: (BlockPos) -> Boolean,
    ): List<BlockPos> {
        if (maxLeaves <= 0 || maxDistance <= 0 || logOrigins.isEmpty()) return emptyList()
        val visited = HashSet<BlockPos>()
        val queue = ArrayDeque<Pair<BlockPos, Int>>()
        val result = ArrayList<BlockPos>()

        for (origin in logOrigins) {
            if (visited.add(origin)) {
                queue.add(origin to 0)
            }
        }

        while (queue.isNotEmpty() && result.size < maxLeaves) {
            val (current, dist) = queue.removeFirst()
            if (dist >= maxDistance) continue
            for (offset in NEIGHBORS_6) {
                val next = current.offset(offset)
                if (!visited.add(next)) continue
                if (!isTargetLeaf(next)) continue
                result.add(next)
                queue.add(next to (dist + 1))
                if (result.size >= maxLeaves) {
                    return result
                }
            }
        }
        return result
    }

    fun findBlocksInRadius(
        origin: BlockPos,
        horizontalRadius: Int,
        verticalRadius: Int,
        matches: (BlockPos) -> Boolean,
    ): List<BlockPos> {
        if (horizontalRadius < 0 || verticalRadius < 0) return emptyList()
        val result = ArrayList<BlockPos>()
        for (dy in -verticalRadius..verticalRadius) {
            for (dx in -horizontalRadius..horizontalRadius) {
                for (dz in -horizontalRadius..horizontalRadius) {
                    val candidate = BlockPos(origin.x + dx, origin.y + dy, origin.z + dz)
                    if (matches(candidate)) {
                        result.add(candidate)
                    }
                }
            }
        }
        return result
    }

    fun sortByDistanceFrom(origin: BlockPos, positions: List<BlockPos>): List<BlockPos> = positions.sortedWith(
        compareBy<BlockPos> { pos ->
            val dx = (pos.x - origin.x).toLong()
            val dy = (pos.y - origin.y).toLong()
            val dz = (pos.z - origin.z).toLong()
            dx * dx + dy * dy + dz * dz
        }.thenBy { it.y }.thenBy { it.x }.thenBy { it.z },
    )

    fun findHarvestableCrops(
        origin: BlockPos,
        horizontalRadius: Int,
        verticalRadius: Int,
        isMatureCrop: (BlockPos) -> Boolean,
    ): List<BlockPos> = findBlocksInRadius(origin, horizontalRadius, verticalRadius, isMatureCrop)
}

object CropDropPlanner {
    fun planReplant(drops: List<DropEntry>, seedMaterial: Material, hasInventorySeed: Boolean): ReplantPlan {
        val positiveDrops = drops.filter { it.amount > 0 }
        var seedConsumed = false
        val remaining = ArrayList<DropEntry>(positiveDrops.size)

        for (entry in positiveDrops) {
            if (!seedConsumed && entry.material == seedMaterial) {
                seedConsumed = true
                val left = entry.amount - 1
                if (left > 0) {
                    remaining.add(DropEntry(entry.material, left))
                }
            } else {
                remaining.add(entry)
            }
        }

        return when {
            seedConsumed -> ReplantPlan(shouldReplant = true, consumeFromInventory = false, remainingDrops = remaining)

            hasInventorySeed -> ReplantPlan(
                shouldReplant = true,
                consumeFromInventory = true,
                remainingDrops = remaining,
            )

            else -> ReplantPlan(shouldReplant = false, consumeFromInventory = false, remainingDrops = remaining)
        }
    }
}

object ToolDurabilityGuard {
    fun canBreakExtra(currentDamage: Int, maxDamage: Int, unbreakable: Boolean, preserveTool: Boolean): Boolean {
        if (!preserveTool || unbreakable || maxDamage <= 0) return true
        val remaining = maxDamage - currentDamage
        // 元ブロック自身の耐久消費 1 を見越し、追加破壊後に残耐久 1 を維持するため remaining <= 2 で停止する
        return remaining > 2
    }
}
