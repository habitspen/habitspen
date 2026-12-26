package com.habitspen.app

import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ANDROID = "http://schemas.android.com/apk/res/android"
private const val CONFIG = "res/xml/network_security_config.xml"

/** What the finished manifests of the debug, preview and release build say: permissions, https, doors (SY-06). */
public class MergedManifestTest {

    private val manifests: Map<String, Element> = listOf("debug", "preview", "release").associateWith { build ->
        read(File(checkNotNull(System.getProperty("habitspen.manifest.$build"))))
    }

    private fun read(file: File): Element =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(
            file,
        ).documentElement

    private fun Element.all(tag: String): List<Element> {
        val found = getElementsByTagName(tag)
        return List(found.length) { found.item(it) as Element }
    }

    private fun Element.android(name: String): String = getAttributeNS(ANDROID, name)

    private fun hostsWithoutHttps(config: File): List<String> {
        val root = read(config)
        assertEquals(
            expected = "false",
            actual = root.all("base-config").single().getAttribute("cleartextTrafficPermitted"),
        )
        return root.all("domain").map { it.textContent }
    }

    @Test
    public fun `the app asks for the permissions of the network, reminders and the lock, and no more`() {
        for ((build, manifest) in manifests) {
            val asked = manifest.all("uses-permission").map { it.android("name") }
                .filter { it.startsWith("android.permission.") }
                .map { it.removePrefix("android.permission.") }

            assertEquals(
                expected = setOf(
                    "INTERNET",
                    "POST_NOTIFICATIONS",
                    "RECEIVE_BOOT_COMPLETED",
                    "SCHEDULE_EXACT_ALARM",
                    "VIBRATE",
                    // These two come with Android's own fingerprint library.
                    "USE_BIOMETRIC",
                    "USE_FINGERPRINT",
                ),
                actual = asked.toSet(),
                message = build,
            )
        }
    }

    @Test
    public fun `every build says where https may be left out, and only debug has such places`() {
        for ((build, manifest) in manifests) {
            val app = manifest.all("application").single()
            assertEquals(
                expected = "@xml/network_security_config",
                actual = app.android("networkSecurityConfig"),
                message = build,
            )
            assertEquals(expected = "", actual = app.android("usesCleartextTraffic"), message = build)
        }
        assertEquals(expected = emptyList(), actual = hostsWithoutHttps(File("src/main/$CONFIG")))
        assertEquals(
            expected = listOf("localhost", "127.0.0.1", "10.0.2.2"),
            actual = hostsWithoutHttps(File("src/debug/$CONFIG")),
        )
        assertTrue(!File("src/preview/$CONFIG").exists() && !File("src/release/$CONFIG").exists())
    }

    @Test
    public fun `no build has the temporary test log-in`() {
        val having = manifests.filterValues { manifest ->
            manifest.all("activity").any { it.android("name").endsWith("TestLogInActivity") }
        }

        assertTrue(having.isEmpty())
        assertTrue(File("src").walkTopDown().none { it.name == "TestLogInActivity.kt" })
    }

    @Test
    public fun `only the app's own screen can be opened from outside in the preview and the release build`() {
        for (build in listOf("preview", "release")) {
            val manifest = manifests.getValue(build)
            val open = listOf("activity", "activity-alias", "service", "receiver", "provider")
                .flatMap { manifest.all(it) }
                .filter { it.android("exported") == "true" }
                .associate { it.android("name") to it.android("permission") }

            assertEquals(
                expected = mapOf(
                    "com.habitspen.app.MainActivity" to "",
                    // Installs the start-up profile. DUMP is a permission that only Android and adb hold.
                    "androidx.profileinstaller.ProfileInstallReceiver" to "android.permission.DUMP",
                ),
                actual = open,
                message = build,
            )
        }
    }

    @Test
    public fun `the release build is the app people have, and the preview build stands beside it`() {
        val names = manifests.mapValues { (_, manifest) -> manifest.getAttribute("package") }
        assertEquals(expected = "com.habitspen.app", actual = names["release"])
        assertEquals(expected = "com.habitspen.app.next", actual = names["preview"])
        for (build in listOf("preview", "release")) {
            val app = manifests.getValue(build).all("application").single()
            assertEquals(expected = "", actual = app.android("debuggable"), message = build)
            assertEquals(expected = "false", actual = app.android("allowBackup"), message = build)
        }
        // Only the test build may be measured from outside.
        assertTrue(manifests.getValue("release").all("profileable").isEmpty())
    }
}
