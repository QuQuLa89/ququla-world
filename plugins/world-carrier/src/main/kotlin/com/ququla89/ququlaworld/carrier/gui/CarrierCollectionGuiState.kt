package com.ququla89.ququlaworld.carrier.gui

enum class CarrierGuiSound {
    CLICK,
    DENY,
}

sealed interface CarrierCollectionAction {
    data class OpenPage(
        val page: Int,
        val sound: CarrierGuiSound = CarrierGuiSound.CLICK,
    ) : CarrierCollectionAction

    data object BackToProfile : CarrierCollectionAction

    data object Close : CarrierCollectionAction

    data object Deny : CarrierCollectionAction

    data object Ignore : CarrierCollectionAction
}

object CarrierCollectionGuiState {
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
    ): CarrierCollectionAction {
        if (rawSlot !in 0 until LIST_SIZE) return CarrierCollectionAction.Ignore
        val pages = totalPages(totalItems)
        val clamped = clampPage(page, pages)
        return when (rawSlot) {
            LIST_SLOT_BACK -> CarrierCollectionAction.BackToProfile
            LIST_SLOT_CLOSE -> CarrierCollectionAction.Close
            LIST_SLOT_PREV ->
                if (clamped > 0) {
                    CarrierCollectionAction.OpenPage(clamped - 1)
                } else {
                    CarrierCollectionAction.Deny
                }
            LIST_SLOT_NEXT ->
                if (clamped + 1 < pages) {
                    CarrierCollectionAction.OpenPage(clamped + 1)
                } else {
                    CarrierCollectionAction.Deny
                }
            else -> CarrierCollectionAction.Ignore
        }
    }
}
