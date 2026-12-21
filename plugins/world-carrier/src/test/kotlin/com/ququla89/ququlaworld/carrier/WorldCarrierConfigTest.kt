package com.ququla89.ququlaworld.carrier

import com.ququla89.ququlaworld.carrier.config.WorldCarrierConfig
import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.EntityType
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorldCarrierConfigTest {
    @Test
    fun `bundled config parses cleanly with zero warnings and 30 catalog mobs`() {
        val resource = requireNotNull(javaClass.getResourceAsStream("/config.yml")) { "config.yml missing" }
        val yaml = InputStreamReader(resource, StandardCharsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }

        val warnings = mutableListOf<String>()
        val logger =
            Logger.getAnonymousLogger().apply {
                useParentHandlers = false
                addHandler(
                    object : Handler() {
                        override fun publish(record: LogRecord) {
                            if (record.level.intValue() >= Level.WARNING.intValue()) {
                                warnings.add(record.message)
                            }
                        }

                        override fun flush() = Unit

                        override fun close() = Unit
                    },
                )
            }

        val parsed = WorldCarrierConfig.from(yaml, logger)
        assertTrue(warnings.isEmpty(), "Unexpected config warnings: $warnings")
        assertEquals(30, parsed.mobCatalog.size)
        assertEquals(150L, parsed.resolvePoints(EntityType.VILLAGER))
        assertEquals("村人", parsed.resolveDisplayName(EntityType.VILLAGER))
        assertEquals(Material.EMERALD, parsed.resolveIcon(EntityType.VILLAGER))
        assertEquals(15L, parsed.defaultPoints)

        for ((entityType, entry) in parsed.mobCatalog) {
            val encoded = requireNotNull(entry.textureBase64) { "Missing textureBase64 for $entityType" }
            val decoded = String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8)
            assertTrue(
                decoded.contains("textures.minecraft.net/texture/"),
                "Unexpected decoded texture JSON for $entityType: $decoded",
            )
        }
    }

    @Test
    fun `texture falls back to built-in default supports none and encodes minecraft texture urls`() {
        val sampleUrl =
            "http://textures.minecraft.net/texture/" +
                "a562a37b871f964bfc3e1311ea672aaa03984a5dc472154a34dc25af157e382b"
        val yaml = YamlConfiguration()
        yaml.set("mobs.PIG.name", "ブタ")
        yaml.set("mobs.PIG.points", 18L)
        yaml.set("mobs.PIG.icon", "PORKCHOP")
        // texture omitted -> falls back to built-in default
        yaml.set("mobs.COW.name", "ウシ")
        yaml.set("mobs.COW.points", 20L)
        yaml.set("mobs.COW.icon", "BEEF")
        yaml.set("mobs.COW.texture", "none")
        yaml.set("mobs.VILLAGER.name", "村人")
        yaml.set("mobs.VILLAGER.points", 150L)
        yaml.set("mobs.VILLAGER.icon", "EMERALD")
        yaml.set("mobs.VILLAGER.texture", sampleUrl)

        val parsed = WorldCarrierConfig.from(yaml)
        assertEquals(WorldCarrierConfig.defaultTextureBase64(EntityType.PIG), parsed.resolveTexture(EntityType.PIG))
        assertEquals(null, parsed.resolveTexture(EntityType.COW))

        val encodedVillager = requireNotNull(parsed.resolveTexture(EntityType.VILLAGER))
        val decodedVillager = String(Base64.getDecoder().decode(encodedVillager), StandardCharsets.UTF_8)
        assertEquals("""{"textures":{"SKIN":{"url":"$sampleUrl"}}}""", decodedVillager)
        assertEquals(null, MobHeadItem.normalizeTextureValue("  "))
        assertEquals(null, MobHeadItem.normalizeTextureValue("NONE"))
    }

    @Test
    fun `isCapturable enforces non-mob player deny allow enemy and boss rules`() {
        val yaml = YamlConfiguration()
        yaml.set("capture.allow-types", listOf("ENDERMAN", "WARDEN"))
        yaml.set("capture.deny-types", listOf("WARDEN", "COW"))
        val config = WorldCarrierConfig.from(yaml)

        // Non-mob and Player always blocked
        assertFalse(config.isCapturable(EntityType.ARMOR_STAND, isMob = false, isEnemy = false, isBoss = false))
        assertFalse(config.isCapturable(EntityType.PLAYER, isMob = true, isEnemy = false, isBoss = false))

        // Deny list beats allow list and default neutral allowance
        assertFalse(config.isCapturable(EntityType.WARDEN, isMob = true, isEnemy = true, isBoss = false))
        assertFalse(config.isCapturable(EntityType.COW, isMob = true, isEnemy = false, isBoss = false))

        // Allow list overrides Enemy flag
        assertTrue(config.isCapturable(EntityType.ENDERMAN, isMob = true, isEnemy = true, isBoss = false))

        // Default rules for neutral/passive vs enemy/boss
        assertTrue(config.isCapturable(EntityType.VILLAGER, isMob = true, isEnemy = false, isBoss = false))
        assertFalse(config.isCapturable(EntityType.ZOMBIE, isMob = true, isEnemy = true, isBoss = false))
        assertFalse(config.isCapturable(EntityType.ENDER_DRAGON, isMob = true, isEnemy = false, isBoss = true))
    }

    @Test
    fun `config falls back on empty mobs and invalid entries`() {
        val yaml = YamlConfiguration()
        yaml.set("delivery.default-points", -10L)
        yaml.set("mobs.NOT_A_MOB.name", "Invalid")
        yaml.set("mobs.COW.name", "テストウシ")
        yaml.set("mobs.COW.points", 0L)
        yaml.set("mobs.COW.icon", "INVALID_MAT")

        val parsed = WorldCarrierConfig.from(yaml)
        assertEquals(WorldCarrierConfig.DEFAULT_POINTS, parsed.defaultPoints)
        assertEquals(1, parsed.mobCatalog.size)
        assertEquals("テストウシ", parsed.resolveDisplayName(EntityType.COW))
        assertEquals(WorldCarrierConfig.DEFAULT_POINTS, parsed.resolvePoints(EntityType.COW))
        assertEquals(Material.PLAYER_HEAD, parsed.resolveIcon(EntityType.COW))

        val emptyParsed = WorldCarrierConfig.from(YamlConfiguration())
        assertEquals(WorldCarrierConfig.defaultMobCatalog().size, emptyParsed.mobCatalog.size)
    }
}
