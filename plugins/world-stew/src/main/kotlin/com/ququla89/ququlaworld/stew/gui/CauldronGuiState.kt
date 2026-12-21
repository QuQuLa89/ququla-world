package com.ququla89.ququlaworld.stew.gui

import com.ququla89.ququlaworld.stew.storage.CauldronBatchStatus

enum class CauldronGuiSound {
    CLICK,
    DENY,
}

sealed interface CauldronAction {
    data object OpenCollection : CauldronAction

    data object CancelOrDiscard : CauldronAction

    data object StartSimmering : CauldronAction

    data object ClaimStew : CauldronAction

    data object Close : CauldronAction

    data class Deny(val message: String? = null) : CauldronAction

    data object Ignore : CauldronAction
}

object CauldronGuiState {
    const val SIZE = 27
    const val SLOT_BOWLS = 2
    const val SLOT_STATUS = 4
    const val SLOT_WATER = 6
    const val SLOT_INGREDIENT_START = 10
    const val SLOT_INGREDIENT_END = 16
    const val SLOT_COLLECTION = 18
    const val SLOT_CANCEL = 21
    const val SLOT_ACTION = 22
    const val SLOT_CLOSE = 26

    fun resolveTopClick(
        rawSlot: Int,
        status: CauldronBatchStatus?,
        isReady: Boolean,
        bowlCount: Int,
        ingredientCount: Int,
        hasWaterSource: Boolean,
        hasLitFire: Boolean,
    ): CauldronAction {
        if (rawSlot !in 0 until SIZE) return CauldronAction.Ignore
        return when (rawSlot) {
            SLOT_COLLECTION -> CauldronAction.OpenCollection

            SLOT_CLOSE -> CauldronAction.Close

            SLOT_CANCEL ->
                if (status != null) {
                    CauldronAction.CancelOrDiscard
                } else {
                    CauldronAction.Ignore
                }

            SLOT_ACTION ->
                when {
                    status == CauldronBatchStatus.SIMMERING && isReady -> CauldronAction.ClaimStew

                    status == CauldronBatchStatus.SIMMERING ->
                        CauldronAction.Deny("まだ煮込み中です。湯気が落ち着くまでお待ちください。")

                    !hasLitFire ->
                        CauldronAction.Deny("大釜の下に点灯した焚き火（通常または魂）が必要です。")

                    bowlCount <= 0 ->
                        CauldronAction.Deny("インベントリのボウルをクリックして投入してください。")

                    ingredientCount <= 0 ->
                        CauldronAction.Deny("インベントリの具材をクリックして投入してください。")

                    !hasWaterSource ->
                        CauldronAction.Deny("水入りバケツを投入するか、水入り大釜を使用してください。")

                    else -> CauldronAction.StartSimmering
                }

            else -> CauldronAction.Ignore
        }
    }
}
