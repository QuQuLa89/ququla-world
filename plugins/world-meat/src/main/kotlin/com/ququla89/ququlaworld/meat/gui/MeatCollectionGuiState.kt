package com.ququla89.ququlaworld.meat.gui

enum class MeatGuiSound {
    CLICK,
    DENY,
}

sealed interface MeatCollectionAction {
    data class OpenPage(
        val page: Int,
        val sound: MeatGuiSound = MeatGuiSound.CLICK,
    ) : MeatCollectionAction

    data object BackToProfile : MeatCollectionAction

    data object Close : MeatCollectionAction

    data object Deny : MeatCollectionAction

    data object Ignore : MeatCollectionAction
}

object MeatCollectionGuiState {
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
    ): MeatCollectionAction {
        if (rawSlot !in 0 until LIST_SIZE) return MeatCollectionAction.Ignore
        val pages = totalPages(totalItems)
        val clamped = clampPage(page, pages)
        return when (rawSlot) {
            LIST_SLOT_BACK -> MeatCollectionAction.BackToProfile
            LIST_SLOT_CLOSE -> MeatCollectionAction.Close
            LIST_SLOT_PREV ->
                if (clamped > 0) {
                    MeatCollectionAction.OpenPage(clamped - 1)
                } else {
                    MeatCollectionAction.Deny
                }
            LIST_SLOT_NEXT ->
                if (clamped + 1 < pages) {
                    MeatCollectionAction.OpenPage(clamped + 1)
                } else {
                    MeatCollectionAction.Deny
                }
            else -> MeatCollectionAction.Ignore
        }
    }
}
