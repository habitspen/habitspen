package com.habitspen.buildlogic

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UploadPropertiesTest {
    @Test
    fun `only normal releases take the local signing settings`(@TempDir directory: File) {
        val settings = directory.resolve("example.properties")
        settings.writeText("keyAlias=example")
        assertEquals("example", uploadProperties(settings, unsigned = false, injected = false)["keyAlias"])
        assertTrue(uploadProperties(settings, unsigned = true, injected = false).isEmpty())
        assertTrue(uploadProperties(settings, unsigned = false, injected = true).isEmpty())
    }
}
