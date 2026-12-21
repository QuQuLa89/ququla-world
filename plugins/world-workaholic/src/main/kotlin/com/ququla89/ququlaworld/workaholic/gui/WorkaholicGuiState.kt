package com.ququla89.ququlaworld.workaholic.gui

import com.ququla89.ququlaworld.workaholic.config.WorkaholicCatalogEntry
import com.ququla89.ququlaworld.workaholic.config.WorkaholicTier
import com.ququla89.ququlaworld.workaholic.storage.WorkaholicProgressRecord
import org.bukkit.Material

enum class WorkaholicGuiSound {
    CLICK,
    DENY,
}

enum class StatusFilter(val displayName: String) {
    ALL("すべて"),
    STARTED_OR_DONE("進行中・達成済"),
    INCOMPLETE("未達成のみ"),
    COMPLETED("達成済みのみ"),
    ;

    fun next(): StatusFilter = entries[(ordinal + 1) % entries.size]

    fun previous(): StatusFilter = entries[(ordinal - 1 + entries.size) % entries.size]
}

enum class TierFilter(val displayName: String, val tier: WorkaholicTier?) {
    ALL("全品目", null),
    KINGDOM_DESIGNATED("王国指定(高単価)", null),
    COMMON("量産(T1)", WorkaholicTier.COMMON),
    UNCOMMON("一般(T2)", WorkaholicTier.UNCOMMON),
    RARE("中級(T3)", WorkaholicTier.RARE),
    EPIC("希少(T4)", WorkaholicTier.EPIC),
    MYTHIC("珍品(T5)", WorkaholicTier.MYTHIC),
    ;

    fun next(): TierFilter = entries[(ordinal + 1) % entries.size]

    fun previous(): TierFilter = entries[(ordinal - 1 + entries.size) % entries.size]
}

enum class SortMode(val displayName: String) {
    PROGRESS("進捗順"),
    TIER("難度順"),
    NAME("名前順"),
    PRICE("高単価順"),
    ;

    fun next(): SortMode = entries[(ordinal + 1) % entries.size]

    fun previous(): SortMode = entries[(ordinal - 1 + entries.size) % entries.size]
}

data class WorkaholicGuiViewState(
    val page: Int = 0,
    val statusFilter: StatusFilter = StatusFilter.ALL,
    val tierFilter: TierFilter = TierFilter.ALL,
    val sortMode: SortMode = SortMode.PROGRESS,
)

sealed interface WorkaholicGuiAction {
    data class Refresh(val state: WorkaholicGuiViewState, val sound: WorkaholicGuiSound = WorkaholicGuiSound.CLICK) :
        WorkaholicGuiAction

    data object BackToProfile : WorkaholicGuiAction

    data object Close : WorkaholicGuiAction

    data object Deny : WorkaholicGuiAction

    data object Ignore : WorkaholicGuiAction
}

object WorkaholicGuiState {
    const val SIZE = 54
    const val PAGE_SIZE = 45
    const val EMPTY_SLOT = 22

    const val SLOT_BACK = 45
    const val SLOT_STATUS_FILTER = 46
    const val SLOT_TIER_FILTER = 47
    const val SLOT_PREV = 48
    const val SLOT_CLOSE = 49
    const val SLOT_NEXT = 50
    const val SLOT_FILLER = 51
    const val SLOT_SORT = 52
    const val SLOT_INFO = 53

    fun totalPages(itemCount: Int, pageSize: Int = PAGE_SIZE): Int {
        require(pageSize > 0) { "pageSize must be positive: $pageSize" }
        if (itemCount <= 0) return 1
        return (itemCount + pageSize - 1) / pageSize
    }

    fun clampPage(page: Int, totalPages: Int): Int = page.coerceIn(0, (totalPages - 1).coerceAtLeast(0))

    fun <T> pageSlice(items: List<T>, page: Int, pageSize: Int = PAGE_SIZE): List<T> {
        if (items.isEmpty()) return emptyList()
        val pages = totalPages(items.size, pageSize)
        val clamped = clampPage(page, pages)
        val fromIndex = clamped * pageSize
        val toIndex = minOf(fromIndex + pageSize, items.size)
        return items.subList(fromIndex, toIndex)
    }

    fun filterAndSort(
        catalog: List<WorkaholicCatalogEntry>,
        records: Map<String, WorkaholicProgressRecord>,
        state: WorkaholicGuiViewState,
        kingdomDesignatedMaterials: Set<Material> = emptySet(),
        unitGoldProvider: (WorkaholicCatalogEntry) -> Long = { it.unitGold },
    ): List<WorkaholicCatalogEntry> {
        val filtered =
            catalog.filter { entry ->
                val tierMatch =
                    when (state.tierFilter) {
                        TierFilter.ALL -> true
                        TierFilter.KINGDOM_DESIGNATED -> entry.material in kingdomDesignatedMaterials
                        else -> entry.tier == state.tierFilter.tier
                    }
                if (!tierMatch) return@filter false
                val record = records[entry.material.name]
                when (state.statusFilter) {
                    StatusFilter.ALL -> true
                    StatusFilter.STARTED_OR_DONE -> (record?.deliveredCount ?: 0L) > 0L
                    StatusFilter.INCOMPLETE -> record == null || !record.completed
                    StatusFilter.COMPLETED -> record?.completed == true
                }
            }

        return when (state.sortMode) {
            SortMode.PROGRESS ->
                filtered.sortedWith(
                    compareByDescending<WorkaholicCatalogEntry> { entry ->
                        val record = records[entry.material.name]
                        when {
                            record?.completed == true -> 2
                            (record?.deliveredCount ?: 0L) > 0L -> 1
                            else -> 0
                        }
                    }.thenByDescending { entry ->
                        val count = records[entry.material.name]?.deliveredCount ?: 0L
                        (count.toDouble() / entry.targetCount.coerceAtLeast(1L).toDouble()).coerceIn(0.0, 1.0)
                    }.thenBy { it.tier.level }
                        .thenBy { it.material.name },
                )

            SortMode.TIER ->
                filtered.sortedWith(
                    compareBy<WorkaholicCatalogEntry> { it.tier.level }.thenBy { it.material.name },
                )

            SortMode.NAME -> filtered.sortedBy { it.material.name }

            SortMode.PRICE ->
                filtered.sortedWith(
                    compareByDescending<WorkaholicCatalogEntry> { unitGoldProvider(it) }
                        .thenByDescending { it.bonusGold }
                        .thenBy { it.material.name },
                )
        }
    }

    fun resolveClick(
        state: WorkaholicGuiViewState,
        rawSlot: Int,
        totalItems: Int,
        isRightClick: Boolean,
    ): WorkaholicGuiAction {
        if (rawSlot !in 0 until SIZE) return WorkaholicGuiAction.Ignore
        val pages = totalPages(totalItems)
        val clamped = clampPage(state.page, pages)
        return when (rawSlot) {
            SLOT_BACK -> WorkaholicGuiAction.BackToProfile

            SLOT_STATUS_FILTER ->
                WorkaholicGuiAction.Refresh(
                    state.copy(
                        page = 0,
                        statusFilter = if (isRightClick) state.statusFilter.previous() else state.statusFilter.next(),
                    ),
                )

            SLOT_TIER_FILTER ->
                WorkaholicGuiAction.Refresh(
                    state.copy(
                        page = 0,
                        tierFilter = if (isRightClick) state.tierFilter.previous() else state.tierFilter.next(),
                    ),
                )

            SLOT_PREV ->
                if (clamped > 0) {
                    WorkaholicGuiAction.Refresh(state.copy(page = clamped - 1))
                } else {
                    WorkaholicGuiAction.Deny
                }

            SLOT_CLOSE -> WorkaholicGuiAction.Close

            SLOT_NEXT ->
                if (clamped + 1 < pages) {
                    WorkaholicGuiAction.Refresh(state.copy(page = clamped + 1))
                } else {
                    WorkaholicGuiAction.Deny
                }

            SLOT_SORT ->
                WorkaholicGuiAction.Refresh(
                    state.copy(
                        page = 0,
                        sortMode = if (isRightClick) state.sortMode.previous() else state.sortMode.next(),
                    ),
                )

            else -> WorkaholicGuiAction.Ignore
        }
    }
}
