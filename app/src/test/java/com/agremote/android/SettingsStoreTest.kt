package com.agremote.android

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStoreTest {
    @Test
    fun `parses valid custom dictionary json objects`() {
        val empty = SettingsStore.parseCustomDictJson("")
        assertTrue(empty.isValid)
        assertTrue(empty.entries.isEmpty())
        assertEquals("{}", empty.normalizedJson)

        val valid = SettingsStore.parseCustomDictJson(
            """
            {
              "Remote Control": "远程控制",
              "New \"Task\"\nLine": "新建任务\\分支"
            }
            """.trimIndent()
        )
        assertTrue(valid.isValid)
        assertEquals(2, valid.entries.size)
        assertEquals("远程控制", valid.entries["Remote Control"])
        assertEquals("新建任务\\分支", valid.entries["New \"Task\"\nLine"])
    }

    @Test
    fun `rejects non-object json, non-string values, empty keys, and malformed syntax`() {
        val cases = listOf(
            "[\"Remote Control\"]",
            "\"hello\"",
            "{\"Remote Control\": 123}",
            "{\"Remote Control\": true}",
            "{\"Remote Control\": {\"nested\": \"x\"}}",
            "{\"   \": \"空键\"}",
            "{\"Remote Control\": \"远程控制\",}",
            "{\"Remote Control\": \"远程控制\" extra}",
            "{unquoted: \"val\"}"
        )

        for (raw in cases) {
            val result = SettingsStore.parseCustomDictJson(raw)
            assertFalse("Expected invalid result for: $raw", result.isValid)
            assertNotNull("Expected errorMessage for: $raw", result.errorMessage)
        }
    }

    @Test
    fun `round trips unicode escapes and special characters`() {
        val original = mapOf(
            "Unicode \\u4e2d" to "中文测试",
            "Quote \"A\"" to "引号 \"A\""
        )
        val json = CustomDictJsonParser.serialize(original, pretty = true)
        val reparsed = SettingsStore.parseCustomDictJson(json)
        assertTrue(reparsed.isValid)
        assertEquals(original, reparsed.entries)

        val escaped = SettingsStore.parseCustomDictJson("""{"Key": "\u4e2d\u6587"}""")
        assertTrue(escaped.isValid)
        assertEquals("中文", escaped.entries["Key"])
    }

    @Test
    fun `resolves startup url based on rememberLastRemote flag`() {
        val remoteUrl = "https://antigravity.google.com/r/example-machine-v2"
        val withRemember = AppSettings(
            homeUrl = "https://antigravity.google.com/",
            rememberLastRemote = true,
            lastRemoteUrl = remoteUrl
        )
        assertEquals(remoteUrl, SettingsStore.resolveStartupUrl(withRemember))

        val withoutRemember = withRemember.copy(rememberLastRemote = false)
        assertEquals("https://antigravity.google.com/", SettingsStore.resolveStartupUrl(withoutRemember))

        val withInvalidLast = withRemember.copy(lastRemoteUrl = "https://accounts.google.com/ServiceLogin")
        assertEquals("https://antigravity.google.com/", SettingsStore.resolveStartupUrl(withInvalidLast))
    }

    @Test
    fun `backgroundKeepAlive defaults to true and round trips via setBackgroundKeepAlive and save`() {
        assertTrue(AppSettings().backgroundKeepAlive)

        val store = SettingsStore(InMemorySharedPreferences())
        assertTrue(store.load().backgroundKeepAlive)

        val disabled = store.setBackgroundKeepAlive(false)
        assertFalse(disabled.backgroundKeepAlive)
        assertFalse(store.load().backgroundKeepAlive)

        val reEnabled = store.save(disabled.copy(backgroundKeepAlive = true))
        assertTrue(reEnabled.backgroundKeepAlive)
        assertTrue(store.load().backgroundKeepAlive)
    }

    @Test
    fun `cacheSchemaVersion defaults to 0 and persists updates`() {
        val store = SettingsStore(InMemorySharedPreferences())
        assertEquals(0, store.getCacheSchemaVersion())

        store.setCacheSchemaVersion(3)
        assertEquals(3, store.getCacheSchemaVersion())
    }

    @Test
    fun `cachedSnapshotJson persists valid payloads and enforces 32KB guard`() {
        val store = SettingsStore(InMemorySharedPreferences())
        assertNull(store.loadCachedSnapshotJson())

        store.saveCachedSnapshotJson("   ")
        assertNull(store.loadCachedSnapshotJson())

        val validJson = """{"type":"SESSION_SNAPSHOT","recentConversations":[{"cascadeId":"c1","title":"Demo"}]}"""
        store.saveCachedSnapshotJson("  $validJson  ")
        assertEquals(validJson, store.loadCachedSnapshotJson())

        val oversized = "{\"data\":\"" + "a".repeat(32_769) + "\"}"
        store.saveCachedSnapshotJson(oversized)
        assertEquals(validJson, store.loadCachedSnapshotJson())

        store.saveCachedSnapshotJson(null)
        assertEquals(validJson, store.loadCachedSnapshotJson())
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)

        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int =
            (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = Editor(data)

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private class Editor(private val target: MutableMap<String, Any?>) : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearRequested = true
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearRequested) {
                    target.clear()
                    clearRequested = false
                }
                for ((k, v) in pending) {
                    if (v == null) target.remove(k) else target[k] = v
                }
                pending.clear()
            }
        }
    }
}
