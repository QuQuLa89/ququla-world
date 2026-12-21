package com.ququla89.ququlaworld.workaholic

import com.ququla89.ququlaworld.workaholic.config.WorkaholicCatalogEntry
import com.ququla89.ququlaworld.workaholic.config.WorkaholicTier
import com.ququla89.ququlaworld.workaholic.gui.SortMode
import com.ququla89.ququlaworld.workaholic.gui.StatusFilter
import com.ququla89.ququlaworld.workaholic.gui.TierFilter
import com.ququla89.ququlaworld.workaholic.gui.WorkaholicGuiAction
import com.ququla89.ququlaworld.workaholic.gui.WorkaholicGuiState
import com.ququla89.ququlaworld.workaholic.gui.WorkaholicGuiViewState
import com.ququla89.ququlaworld.workaholic.storage.WorkaholicProgressRecord
import org.bukkit.Material
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class WorkaholicGuiStateTest {
    private val playerId = UUID.randomUUID()
    private val sampleCatalog =
        listOf(
            WorkaholicCatalogEntry(Material.COBBLESTONE, WorkaholicTier.COMMON, 1_000L, 1L, 500L),
            WorkaholicCatalogEntry(Material.WHITE_WOOL, WorkaholicTier.UNCOMMON, 256L, 1L, 800L),
            WorkaholicCatalogEntry(Material.DIAMOND, WorkaholicTier.EPIC, 16L, 5L, 2_500L),
        )
    private val sampleRecords =
        mapOf(
            "COBBLESTONE" to WorkaholicProgressRecord(playerId, "COBBLESTONE", 500L, false, null, 0L),
            "DIAMOND" to WorkaholicProgressRecord(playerId, "DIAMOND", 16L, true, 100L, 2_500L),
        )

    @Test
    fun `filterAndSort supports status filter tier filter and sort modes`() {
        val progressSorted =
            WorkaholicGuiState.filterAndSort(sampleCatalog, sampleRecords, WorkaholicGuiViewState())
        assertEquals(
            listOf(Material.DIAMOND, Material.COBBLESTONE, Material.WHITE_WOOL),
            progressSorted.map { it.material },
        )

        val completedOnly =
            WorkaholicGuiState.filterAndSort(
                sampleCatalog,
                sampleRecords,
                WorkaholicGuiViewState(statusFilter = StatusFilter.COMPLETED),
            )
        assertEquals(listOf(Material.DIAMOND), completedOnly.map { it.material })

        val incompleteCommon =
            WorkaholicGuiState.filterAndSort(
                sampleCatalog,
                sampleRecords,
                WorkaholicGuiViewState(statusFilter = StatusFilter.INCOMPLETE, tierFilter = TierFilter.COMMON),
            )
        assertEquals(listOf(Material.COBBLESTONE), incompleteCommon.map { it.material })

        val nameSorted =
            WorkaholicGuiState.filterAndSort(
                sampleCatalog,
                sampleRecords,
                WorkaholicGuiViewState(sortMode = SortMode.NAME),
            )
        assertEquals(
            listOf(Material.COBBLESTONE, Material.DIAMOND, Material.WHITE_WOOL),
            nameSorted.map { it.material },
        )

        val kingdomOnly =
            WorkaholicGuiState.filterAndSort(
                catalog = sampleCatalog,
                records = sampleRecords,
                state = WorkaholicGuiViewState(tierFilter = TierFilter.KINGDOM_DESIGNATED),
                kingdomDesignatedMaterials = setOf(Material.COBBLESTONE, Material.DIAMOND),
            )
        assertEquals(listOf(Material.DIAMOND, Material.COBBLESTONE), kingdomOnly.map { it.material })

        val priceSorted =
            WorkaholicGuiState.filterAndSort(
                catalog = sampleCatalog,
                records = sampleRecords,
                state = WorkaholicGuiViewState(sortMode = SortMode.PRICE),
                unitGoldProvider = { entry ->
                    when (entry.material) {
                        Material.DIAMOND -> 50L
                        Material.COBBLESTONE -> 10L
                        else -> entry.unitGold
                    }
                },
            )
        assertEquals(
            listOf(Material.DIAMOND, Material.COBBLESTONE, Material.WHITE_WOOL),
            priceSorted.map { it.material },
        )
    }

    @Test
    fun `resolveClick handles filters pagination bounds back and close`() {
        val base = WorkaholicGuiViewState(page = 0)
        assertIs<WorkaholicGuiAction.BackToProfile>(
            WorkaholicGuiState.resolveClick(base, WorkaholicGuiState.SLOT_BACK, 100, false),
        )
        assertIs<WorkaholicGuiAction.Close>(
            WorkaholicGuiState.resolveClick(base, WorkaholicGuiState.SLOT_CLOSE, 100, false),
        )
        assertIs<WorkaholicGuiAction.Deny>(
            WorkaholicGuiState.resolveClick(base, WorkaholicGuiState.SLOT_PREV, 100, false),
        )

        val next =
            assertIs<WorkaholicGuiAction.Refresh>(
                WorkaholicGuiState.resolveClick(base, WorkaholicGuiState.SLOT_NEXT, 100, false),
            )
        assertEquals(1, next.state.page)

        val lastPage = WorkaholicGuiViewState(page = 2)
        assertIs<WorkaholicGuiAction.Deny>(
            WorkaholicGuiState.resolveClick(lastPage, WorkaholicGuiState.SLOT_NEXT, 100, false),
        )

        val statusNext =
            assertIs<WorkaholicGuiAction.Refresh>(
                WorkaholicGuiState.resolveClick(
                    WorkaholicGuiViewState(page = 1),
                    WorkaholicGuiState.SLOT_STATUS_FILTER,
                    100,
                    false,
                ),
            )
        assertEquals(0, statusNext.state.page)
        assertEquals(StatusFilter.STARTED_OR_DONE, statusNext.state.statusFilter)

        assertEquals(TierFilter.KINGDOM_DESIGNATED, TierFilter.ALL.next())

        val tierPrev =
            assertIs<WorkaholicGuiAction.Refresh>(
                WorkaholicGuiState.resolveClick(base, WorkaholicGuiState.SLOT_TIER_FILTER, 100, true),
            )
        assertEquals(TierFilter.MYTHIC, tierPrev.state.tierFilter)

        val sortNext =
            assertIs<WorkaholicGuiAction.Refresh>(
                WorkaholicGuiState.resolveClick(base, WorkaholicGuiState.SLOT_SORT, 100, false),
            )
        assertEquals(SortMode.TIER, sortNext.state.sortMode)

        assertIs<WorkaholicGuiAction.Ignore>(
            WorkaholicGuiState.resolveClick(base, -1, 100, false),
        )
        assertIs<WorkaholicGuiAction.Ignore>(
            WorkaholicGuiState.resolveClick(base, 54, 100, false),
        )
    }

    @Test
    fun `pagination math handles empty and multi-page lists`() {
        assertEquals(1, WorkaholicGuiState.totalPages(0))
        assertEquals(emptyList(), WorkaholicGuiState.pageSlice(emptyList<Int>(), 0))
        assertEquals(3, WorkaholicGuiState.totalPages(100))
        assertEquals((45 until 90).toList(), WorkaholicGuiState.pageSlice((0 until 100).toList(), 1))
        assertEquals((90 until 100).toList(), WorkaholicGuiState.pageSlice((0 until 100).toList(), 5))
    }
}
