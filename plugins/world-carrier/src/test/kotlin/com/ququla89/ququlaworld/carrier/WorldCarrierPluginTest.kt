package com.ququla89.ququlaworld.carrier

import kotlin.test.Test
import kotlin.test.assertEquals

class WorldCarrierPluginTest {
    @Test
    fun `formatStartupBanner includes plugin name version and catalog size`() {
        assertEquals(
            "WorldCarrier v0.1.0 initialized (30 catalog mobs loaded).",
            WorldCarrierPlugin.formatStartupBanner("WorldCarrier", "0.1.0", 30),
        )
    }
}
