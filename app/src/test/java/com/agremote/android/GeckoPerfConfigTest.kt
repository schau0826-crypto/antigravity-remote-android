package com.agremote.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeckoPerfConfigTest {
    @Test
    fun `buildConfigYaml contains prefs header and all 20 performance prefs without disabling IPv6`() {
        val yaml = GeckoPerfConfig.buildConfigYaml()

        assertTrue("Expected prefs: root header", yaml.startsWith("prefs:\n"))
        assertFalse("Must NOT disable IPv6", yaml.contains("disableIPv6"))

        val expectedPrefs = listOf(
            "network.http.http3.enabled: false",
            "dom.script_loader.bytecode_cache.enabled: true",
            "dom.script_loader.bytecode_cache.strategy: -1",
            "browser.cache.disk.enable: true",
            "browser.cache.disk.smart_size.enabled: false",
            "browser.cache.disk.capacity: 524288",
            "browser.cache.disk.max_entry_size: 131072",
            "browser.cache.disk.preload_chunk_count: 4",
            "browser.cache.memory.enable: true",
            "browser.cache.memory.capacity: 65536",
            "network.http.keep-alive.timeout: 300",
            "network.http.http2.default-concurrent: 100",
            "network.http.speculative-parallel-limit: 8",
            "network.http.rcwn.enabled: false",
            "nglayout.initialpaint.delay: 0",
            "nglayout.initialpaint.delay_in_oopif: 0",
            "fission.autostart: false",
            "dom.ipc.processPrelaunch.enabled: false",
            "dom.ipc.processCount: 1",
            "dom.ipc.processCount.webIsolated: 1"
        )

        for (entry in expectedPrefs) {
            assertTrue("Missing pref entry: $entry", yaml.contains("  $entry\n"))
        }

        val prefLines = yaml.lines().drop(1).filter { it.isNotBlank() }
        assertEquals(20, prefLines.size)
        assertTrue(prefLines.all { it.startsWith("  ") && !it.startsWith("   ") })
    }
}
