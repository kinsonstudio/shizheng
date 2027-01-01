package studio.kinson.framepick

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import studio.kinson.framepick.engine.ServerUpdates
import studio.kinson.framepick.engine.ServerUpdates.Failure
import studio.kinson.framepick.engine.ServerUpdates.Release
import java.util.Locale

class UpdateTest {
    private fun manifest(version: String = "2.10.0", code: Int = 7) = JSONObject()
        .put("packageName", "studio.kinson.framepick")
        .put("versionName", version).put("versionCode", code)
        .put("apkUrl", "https://kinsonstudio.xyz/shizheng/shizheng-v$version-arm64-v8a.apk")
        .put("size", 512L).put("sha256", "a".repeat(64)).put("notes", "Release")

    private fun parse(data: JSONObject) = ServerUpdates.parse(data, "2.2.1", 6L)

    @Test fun compareNumericComponents() {
        assertTrue((parse(manifest()) as Release).newer)
        assertFalse((parse(manifest("2.2.1", 6)) as Release).newer)
        assertFalse((parse(manifest("2.2.0", 5)) as Release).newer)
        assertTrue((parse(manifest("2.2.2")) as Release).newer)
        assertTrue((parse(manifest("3.0.0")) as Release).newer)
    }

    @Test fun rejectInvalidVersionsAndInconsistentCodes() {
        for (name in listOf("../a", "v2.2.1-beta", "bad", "2.3", "2.02.3", "1234567890123.0.0"))
            assertEquals(Failure.INVALID, parse(manifest(name)))
        for (code in listOf(0, 5, 6))
            assertEquals(Failure.INVALID, parse(manifest(code = code)))
        assertEquals(Failure.INVALID, parse(manifest("2.2.1", 7)))
        assertEquals(Failure.INVALID, parse(manifest("2.2.0", 7)))
    }

    @Test fun onlyOfficialHttpsFileIsAccepted() {
        assertEquals("https://kinsonstudio.xyz/shizheng/update.json", ServerUpdates.api)
        val url = manifest().getString("apkUrl")
        for (link in listOf(url.replace("kinsonstudio.xyz", "github.com"),
            url.replace("kinsonstudio.xyz", "kinsonstudio.xyz.example.org"),
            url.replace("/shizheng/", "/other/"), url.replace("2.10.0", "2.2.1"),
            url.replace("https:", "http:"), url + "?redirect=1", url.replace("arm64-v8a", "x86")))
            assertEquals(Failure.INVALID, parse(manifest().put("apkUrl", link)))
    }

    @Test fun rejectMissingOrMalformedMetadata() {
        for (key in listOf("size", "apkUrl", "versionName", "versionCode", "packageName", "sha256"))
            assertEquals(Failure.INVALID, parse(manifest().apply { remove(key) }))
        for (size in listOf(0, -1, 512L * 1024 * 1024 + 1, 5.5, "512"))
            assertEquals(Failure.INVALID, parse(manifest().put("size", size)))
        for (hash in listOf("abc", "g".repeat(64), "a".repeat(65)))
            assertEquals(Failure.INVALID, parse(manifest().put("sha256", hash)))
        assertEquals(Failure.INVALID, parse(manifest().put("packageName", "other")))
    }

    @Test fun pendingApkMetadataIsRevalidated() {
        val result = parse(manifest()) as Release
        assertEquals("a".repeat(64), result.digest)
        assertEquals(512L, result.bytes)
        assertEquals(result, parse(JSONObject(result.toJson().toString())))
        assertEquals(Failure.INVALID, parse(result.toJson().put("apkUrl", "file:///tmp/1.apk")))
        assertFalse((ServerUpdates.parse(result.toJson(), "2.10.0", 7) as Release).newer)
    }

    @Test fun localizedNotes() {
        val body = "## 简体中文\n更新\n## 繁體中文\n安裝\n## English\nUpdate\nSHA-256 123"
        assertEquals("Update", ServerUpdates.notesFor(body, "en"))
        assertEquals("安裝", ServerUpdates.notesFor(body, "zh-Hant"))
        assertEquals("更新", ServerUpdates.notesFor(body, "zh-Hans"))
        assertEquals("Plain notes", ServerUpdates.notesFor("Plain notes", "en"))
    }

    @Test fun systemLanguageFallback() {
        for (tag in listOf("zh-TW", "zh-Hant", "zh-HK", "zh-MO"))
            assertEquals("zh-Hant", AppLanguage.supported(Locale.forLanguageTag(tag)))
        for (tag in listOf("zh-Hans", "zh-CN", "zh-SG", "zh-Hans-HK", "fr-FR"))
            assertEquals("zh-Hans", AppLanguage.supported(Locale.forLanguageTag(tag)))
        assertEquals("en", AppLanguage.supported(Locale.US))
    }
}
