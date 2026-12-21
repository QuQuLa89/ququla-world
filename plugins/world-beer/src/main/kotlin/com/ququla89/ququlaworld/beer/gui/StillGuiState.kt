package com.ququla89.ququlaworld.beer.gui

enum class BeerGuiSound {
    CLICK,
    SUCCESS,
    DENY,
}

enum class StillViewMode {
    EMPTY,
    PREPARING,
    BREWING,
    READY,
}

sealed interface StillGuiAction {
    data object RemoveBottles : StillGuiAction

    data object StartBrewing : StillGuiAction

    data object ClaimBeer : StillGuiAction

    data object CancelPreparing : StillGuiAction

    data object RequestDiscardConfirm : StillGuiAction

    data object ConfirmDiscard : StillGuiAction

    data object OpenCollection : StillGuiAction

    data object Close : StillGuiAction

    data object PlayerInventoryClick : StillGuiAction

    data class Deny(val reason: String? = null) : StillGuiAction

    data object Ignore : StillGuiAction
}

object StillGuiState {
    const val SIZE = 27

    const val SLOT_BOTTLES = 2
    const val SLOT_STATUS = 4
    const val SLOT_INGREDIENT_INFO = 6
    const val PREVIEW_START = 10
    const val PREVIEW_END = 16
    const val PREVIEW_CAPACITY = PREVIEW_END - PREVIEW_START + 1

    const val SLOT_COLLECTION = 18
    const val SLOT_CANCEL_OR_DISCARD = 21
    const val SLOT_PRIMARY_ACTION = 22
    const val SLOT_CLOSE = 26

    fun resolveViewMode(hasBatch: Boolean, isBrewing: Boolean, isReady: Boolean): StillViewMode = when {
        !hasBatch -> StillViewMode.EMPTY
        isReady -> StillViewMode.READY
        isBrewing -> StillViewMode.BREWING
        else -> StillViewMode.PREPARING
    }

    fun resolveClick(
        mode: StillViewMode,
        rawSlot: Int,
        isRightClick: Boolean,
        hasBottles: Boolean,
        hasIngredients: Boolean,
        confirmDiscard: Boolean,
    ): StillGuiAction {
        if (rawSlot < 0) return StillGuiAction.Ignore
        if (rawSlot >= SIZE) return StillGuiAction.PlayerInventoryClick

        return when (rawSlot) {
            SLOT_CLOSE -> StillGuiAction.Close

            SLOT_COLLECTION -> StillGuiAction.OpenCollection

            SLOT_BOTTLES ->
                if (mode == StillViewMode.PREPARING && hasBottles && isRightClick) {
                    StillGuiAction.RemoveBottles
                } else {
                    StillGuiAction.Ignore
                }

            SLOT_PRIMARY_ACTION ->
                when (mode) {
                    StillViewMode.EMPTY -> StillGuiAction.Deny("水入りビンと造酒素材を入れてください。")

                    StillViewMode.PREPARING ->
                        when {
                            !hasBottles -> StillGuiAction.Deny("水入りビンを1本以上入れてください。")
                            !hasIngredients -> StillGuiAction.Deny("造酒素材を1つ以上入れてください。")
                            else -> StillGuiAction.StartBrewing
                        }

                    StillViewMode.BREWING -> StillGuiAction.Deny("まだ熟成中です。追い足しや待機をしてください。")

                    StillViewMode.READY -> StillGuiAction.ClaimBeer
                }

            SLOT_CANCEL_OR_DISCARD ->
                when (mode) {
                    StillViewMode.PREPARING -> StillGuiAction.CancelPreparing

                    StillViewMode.BREWING ->
                        if (confirmDiscard) {
                            StillGuiAction.ConfirmDiscard
                        } else {
                            StillGuiAction.RequestDiscardConfirm
                        }

                    StillViewMode.EMPTY, StillViewMode.READY -> StillGuiAction.Ignore
                }

            else -> StillGuiAction.Ignore
        }
    }
}
