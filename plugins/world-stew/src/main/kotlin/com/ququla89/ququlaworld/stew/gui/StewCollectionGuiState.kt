package com.ququla89.ququlaworld.stew.gui

enum class StewCollectionSound {
    CLICK,
    DENY,
}

sealed interface StewCollectionAction {
    data class OpenPage(val page: Int) : StewCollectionAction

    data object BackToProfile : StewCollectionAction

    data object Close : StewCollectionAction

    data object Deny : StewCollectionAction

    data object Ignore : StewCollectionAction
}

object StewCollectionGuiState {
    const val SIZE = 36
    const val PAGE_SIZE = 27
    const val SLOT_BACK = 27
    const val SLOT_PREV = 30
    const val SLOT_CLOSE = 31
    const val SLOT_NEXT = 32
    const val SLOT_INFO = 35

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

    fun resolveClick(rawSlot: Int, page: Int, totalItems: Int): StewCollectionAction {
        if (rawSlot !in 0 until SIZE) return StewCollectionAction.Ignore
        val pages = totalPages(totalItems)
        val clamped = clampPage(page, pages)
        return when (rawSlot) {
            SLOT_BACK -> StewCollectionAction.BackToProfile

            SLOT_CLOSE -> StewCollectionAction.Close

            SLOT_PREV ->
                if (clamped > 0) {
                    StewCollectionAction.OpenPage(clamped - 1)
                } else {
                    StewCollectionAction.Deny
                }

            SLOT_NEXT ->
                if (clamped + 1 < pages) {
                    StewCollectionAction.OpenPage(clamped + 1)
                } else {
                    StewCollectionAction.Deny
                }

            else -> StewCollectionAction.Ignore
        }
    }
}
