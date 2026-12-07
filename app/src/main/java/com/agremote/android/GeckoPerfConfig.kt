package com.agremote.android

import android.content.Context
import android.util.Log
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object GeckoPerfConfig {
    private const val TAG = "GeckoPerfConfig"
    const val CONFIG_FILE_NAME = "geckoview-perf-config.yaml"

    /**
     * Generates a SnakeYAML config consumed by org.mozilla.gecko.util.DebugConfig.
     * Intentionally leaves IPv6 enabled (no network.dns.disableIPv6) for cellular/VPN dual-stack.
     */
    fun buildConfigYaml(): String =
        """
        prefs:
          network.http.http3.enabled: false
          dom.script_loader.bytecode_cache.enabled: true
          dom.script_loader.bytecode_cache.strategy: -1
          browser.cache.disk.enable: true
          browser.cache.disk.smart_size.enabled: false
          browser.cache.disk.capacity: 524288
          browser.cache.disk.max_entry_size: 131072
          browser.cache.disk.preload_chunk_count: 4
          browser.cache.memory.enable: true
          browser.cache.memory.capacity: 65536
          network.http.keep-alive.timeout: 300
          network.http.http2.default-concurrent: 100
          network.http.speculative-parallel-limit: 8
          network.http.rcwn.enabled: false
          nglayout.initialpaint.delay: 0
          nglayout.initialpaint.delay_in_oopif: 0
          fission.autostart: false
          dom.ipc.processPrelaunch.enabled: false
          dom.ipc.processCount: 1
          dom.ipc.processCount.webIsolated: 1
        """.trimIndent() + "\n"

    fun ensureConfigFile(context: Context): File? {
        return runCatching {
            val dir = context.filesDir ?: return null
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val target = File(dir, CONFIG_FILE_NAME)
            val content = buildConfigYaml()
            val existing = if (target.isFile) {
                runCatching { target.readText(Charsets.UTF_8) }.getOrNull()
            } else {
                null
            }
            if (existing == content) {
                return target
            }

            val tmp = File(dir, "$CONFIG_FILE_NAME.tmp")
            try {
                tmp.writeText(content, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    Files.move(
                        tmp.toPath(),
                        target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
            } finally {
                if (tmp.exists()) {
                    tmp.delete()
                }
            }
            target
        }.onFailure { throwable ->
            Log.w(TAG, "Failed to write GeckoView perf config YAML", throwable)
        }.getOrNull()
    }
}
