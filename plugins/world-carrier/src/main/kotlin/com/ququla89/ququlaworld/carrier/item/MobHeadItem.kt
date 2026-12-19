package com.ququla89.ququlaworld.carrier.item

import com.destroystokyo.paper.profile.ProfileProperty
import io.papermc.paper.datacomponent.DataComponentTypes
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.EntityType
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import java.util.UUID

data class CarriedMobHeadMeta(
    val carrierUid: String,
    val entityType: EntityType,
)

class MobHeadItem(
    plugin: Plugin,
) {
    private val keyUid = NamespacedKey(plugin, KEY_CARRIER_UID)
    private val keyEntityType = NamespacedKey(plugin, KEY_ENTITY_TYPE)

    fun create(
        uid: String,
        entityType: EntityType,
        mobDisplayName: String,
        customName: String?,
        currentHealth: Double,
        maxHealth: Double,
        tamedStatus: String?,
        deliveryPoints: Long,
        textureBase64: String?,
    ): ItemStack {
        val item = ItemStack(Material.PLAYER_HEAD, 1)
        val meta = item.itemMeta as SkullMeta
        meta.setMaxStackSize(1)
        applyTexture(meta, entityType, textureBase64)

        val titleText =
            if (!customName.isNullOrBlank()) {
                "${mobDisplayName}のヘッド ($customName)"
            } else {
                "${mobDisplayName}のヘッド"
            }
        meta.displayName(noItalic(Component.text(titleText, NamedTextColor.GOLD)))

        val lore = mutableListOf<Component>()
        lore.add(noItalic(Component.text("種別: $mobDisplayName", NamedTextColor.AQUA)))
        lore.add(
            noItalic(
                Component.text(
                    "体力: ${formatHealth(currentHealth)} / ${formatHealth(maxHealth)}",
                    NamedTextColor.GREEN,
                ),
            ),
        )
        if (!tamedStatus.isNullOrBlank()) {
            lore.add(noItalic(Component.text("状態: $tamedStatus", NamedTextColor.YELLOW)))
        }
        lore.add(noItalic(Component.text("王国納品価値: $deliveryPoints pt", NamedTextColor.GOLD)))
        lore.add(Component.empty())
        lore.add(noItalic(Component.text("設置すると元のMOBを召喚できます。", NamedTextColor.GRAY)))
        lore.add(noItalic(Component.text("王国納品用チェストに入れると納品できます。", NamedTextColor.GRAY)))
        lore.add(noItalic(Component.text("※頭への装備はできません。", NamedTextColor.DARK_GRAY)))
        meta.lore(lore)

        val pdc = meta.persistentDataContainer
        pdc.set(keyUid, PersistentDataType.STRING, uid)
        pdc.set(keyEntityType, PersistentDataType.STRING, entityType.name)
        item.itemMeta = meta

        try {
            item.unsetData(DataComponentTypes.EQUIPPABLE)
        } catch (_: Throwable) {
            // リスナー側の保護と二重防衛のため、API非対応環境では無視する
        }
        return item
    }

    fun isCarriedMobHead(item: ItemStack?): Boolean = readMetadata(item) != null

    fun readMetadata(item: ItemStack?): CarriedMobHeadMeta? {
        if (item == null || item.type != Material.PLAYER_HEAD) return null
        val meta = item.itemMeta ?: return null
        val pdc = meta.persistentDataContainer
        val uid = pdc.get(keyUid, PersistentDataType.STRING)?.takeIf { it.isNotBlank() } ?: return null
        val typeName = pdc.get(keyEntityType, PersistentDataType.STRING)?.takeIf { it.isNotBlank() } ?: return null
        val entityType =
            try {
                EntityType.valueOf(typeName)
            } catch (_: IllegalArgumentException) {
                return null
            }
        return CarriedMobHeadMeta(carrierUid = uid, entityType = entityType)
    }

    companion object {
        const val KEY_CARRIER_UID = "carrier_uid"
        const val KEY_ENTITY_TYPE = "entity_type"

        fun normalizeTextureValue(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty() || trimmed.equals("none", ignoreCase = true)) return null
            if (
                trimmed.startsWith("http://textures.minecraft.net/texture/") ||
                trimmed.startsWith("https://textures.minecraft.net/texture/")
            ) {
                val json = """{"textures":{"SKIN":{"url":"$trimmed"}}}"""
                return Base64.getEncoder().encodeToString(json.toByteArray(StandardCharsets.UTF_8))
            }
            return trimmed
        }

        fun applyTexture(
            meta: SkullMeta,
            entityType: EntityType,
            textureBase64: String?,
        ) {
            val normalized = normalizeTextureValue(textureBase64) ?: return
            val profileUuid = UUID.nameUUIDFromBytes("worldcarrier:${entityType.name}".toByteArray())
            val profile = Bukkit.createProfile(profileUuid)
            profile.setProperty(ProfileProperty("textures", normalized))
            meta.playerProfile = profile
        }

        fun formatHealth(value: Double): String = String.format(Locale.ROOT, "%.1f", value.coerceAtLeast(0.0))

        private fun noItalic(component: Component): Component = component.decoration(TextDecoration.ITALIC, false)
    }
}
