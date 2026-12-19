package com.ququla89.ququlaworld.fisher.gui

enum class FisherGuiSound {
    CLICK,
    DENY,
}

sealed interface FishCollectionAction {
    data class OpenPage(
        val page: Int,
        val sound: FisherGuiSound = FisherGuiSound.CLICK,
    ) : FishCollectionAction

    data object BackToProfile : FishCollectionAction

    data object Close : FishCollectionAction

    data object Deny : FishCollectionAction

    data object Ignore : FishCollectionAction
}

object FishCollectionGuiState {
    const val LIST_SIZE = 36
    const val LIST_PAGE_SIZE = 27
    const val LIST_EMPTY_SLOT = 13
    const val LIST_SLOT_BACK = 27
    const val LIST_SLOT_PREV = 30
    const val LIST_SLOT_CLOSE = 31
    const val LIST_SLOT_NEXT = 32
    const val LIST_SLOT_INFO = 35

    fun totalPages(
        itemCount: Int,
        pageSize: Int = LIST_PAGE_SIZE,
    ): Int {
        require(pageSize > 0) { "pageSize must be positive: $pageSize" }
        if (itemCount <= 0) return 1
        return (itemCount + pageSize - 1) / pageSize
    }

    fun clampPage(
        page: Int,
        totalPages: Int,
    ): Int = page.coerceIn(0, (totalPages - 1).coerceAtLeast(0))

    fun <T> pageSlice(
        items: List<T>,
        page: Int,
        pageSize: Int = LIST_PAGE_SIZE,
    ): List<T> {
        if (items.isEmpty()) return emptyList()
        val pages = totalPages(items.size, pageSize)
        val clamped = clampPage(page, pages)
        val fromIndex = clamped * pageSize
        val toIndex = minOf(fromIndex + pageSize, items.size)
        return items.subList(fromIndex, toIndex)
    }

    fun resolveClick(
        page: Int,
        rawSlot: Int,
        totalItems: Int,
    ): FishCollectionAction {
        if (rawSlot !in 0 until LIST_SIZE) return FishCollectionAction.Ignore
        val pages = totalPages(totalItems)
        val clamped = clampPage(page, pages)
        return when (rawSlot) {
            LIST_SLOT_BACK -> FishCollectionAction.BackToProfile
            LIST_SLOT_CLOSE -> FishCollectionAction.Close
            LIST_SLOT_PREV ->
                if (clamped > 0) {
                    FishCollectionAction.OpenPage(clamped - 1)
                } else {
                    FishCollectionAction.Deny
                }
            LIST_SLOT_NEXT ->
                if (clamped + 1 < pages) {
                    FishCollectionAction.OpenPage(clamped + 1)
                } else {
                    FishCollectionAction.Deny
                }
            else -> FishCollectionAction.Ignore
        }
    }
}
