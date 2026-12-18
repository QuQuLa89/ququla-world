package com.ququla89.ququlaworld.core

import kotlin.test.Test
import kotlin.test.assertEquals

class WorldCorePluginTest {
    @Test
    fun `formatStartupBanner formats name and version`() {
        val banner = WorldCorePlugin.formatStartupBanner("WorldCore", "0.1.0")
        assertEquals("WorldCore v0.1.0 initialized for ququla-world.", banner)
    }
}
