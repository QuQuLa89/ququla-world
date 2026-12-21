package com.ququla89.ququlaworld.stew.service

import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import com.ququla89.ququlaworld.stew.item.CraftedStewItem
import org.bukkit.inventory.ItemStack
import java.util.UUID

class WorldStewAppraiser(private val service: WorldStewService, private val craftedStewItem: CraftedStewItem) :
    DeliveryAppraiser {
    override val id: String = WorldStewService.APPRAISER_ID

    override fun appraise(playerId: UUID, item: ItemStack): DeliveryAppraisal? {
        val meta = craftedStewItem.readMetadata(item) ?: return null
        val recipe = service.getConfig().recipeById[meta.recipeId] ?: service.getConfig().fallbackRecipe
        val unitGold = StewRecipeCalculator.calculateUnitGold(recipe.baseGold, meta.rank)
        val achievements = buildSet {
            add(WorldStewService.ACHIEVEMENT_FIRST_DELIVERY)
            if (meta.rank == StewRank.EXQUISITE) {
                add(WorldStewService.ACHIEVEMENT_EXQUISITE_DELIVERY)
            }
        }
        return DeliveryAppraisal(
            points = unitGold * item.amount.toLong(),
            itemCount = item.amount,
            categoryKey = "stew:${recipe.id}:${meta.rank.name}",
            achievementsToUnlock = achievements,
        )
    }

    override fun onDelivered(playerId: UUID, item: ItemStack, appraisal: DeliveryAppraisal) {
        val meta = craftedStewItem.readMetadata(item) ?: return
        service.recordDelivery(playerId, meta.recipeId, item.amount, meta.rank)
    }
}
