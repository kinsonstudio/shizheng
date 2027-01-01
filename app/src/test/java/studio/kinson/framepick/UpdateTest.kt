package studio.kinson.framepick

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import studio.kinson.framepick.engine.GitHubUpdates
import studio.kinson.framepick.engine.GitHubUpdates.Failure
import studio.kinson.framepick.engine.GitHubUpdates.Release
import java.util.Locale

class UpdateTest {
    private val tag = "v2.10.0"
    private val base = "https://github.com/kinsonstudio/shizheng/releases/download/$tag/"
    private fun asset(abi: String = "arm64-v8a"): JSONObject {
        val name = "shizheng-$tag-$abi.apk"
        return JSONObject().put("name", name).put("state", "uploaded")
            .put("browser_download_url", base + name).put("size", 512L)
            .put("digest", "sha256:" + "a".repeat(64))
    }

    private fun release(vararg assets: JSONObject) =
        JSONObject().put("tag_name", tag).put("assets", JSONArray(assets.toList()))

    private fun parse(vararg assets: JSONObject) =
        GitHubUpdates.parse(release(*assets), "2.2.0") as Release

    @Test fun compareNumericComponents() {
        assertTrue(parse().newer)
        assertFalse(GitHubUpdates.release("v2.2.0", "2.2.0")!!.newer)
        assertFalse(GitHubUpdates.release("2.1.99", "2.2.0")!!.newer)
        assertTrue(GitHubUpdates.release("2.2.1", "2.2.0")!!.newer)
        assertTrue(GitHubUpdates.release("V3.0.0", "2.9.9")!!.newer)
    }

    @Test fun rejectDraftPrereleaseAndInvalidTags() {
        for (flag in listOf("draft", "prerelease")) {
            assertEquals(Failure.NO_RELEASE, GitHubUpdates.parse(release().put(flag, true), "2.2.0"))
        }
        for (name in listOf("../a", "v2.2.1-beta", "bad", "2.3", "v1234567890123.0.0")) {
            assertNull(GitHubUpdates.release(name, "2.2.0"))
        }
    }

    @Test fun preferArm64AndReadMetadata() {
        val result = parse(asset("universal"), asset("x86_64"), asset())
        assertEquals(base + "shizheng-$tag-arm64-v8a.apk", result.apk)
        assertEquals("a".repeat(64), result.digest)
        assertEquals(512L, result.bytes)
        assertEquals("2.10.0", result.version)
        assertTrue(parse(asset("universal")).apk!!.endsWith("-universal.apk"))
    }

    @Test fun rejectOtherSourcesAndIncompleteUploads() {
        assertNull(parse().apk)
        assertNull(parse(asset("x86_64")).apk)
        assertNull(parse(asset().put("state", "starter")).apk)
        assertNull(parse(asset().put("size", 0)).apk)
        for (link in listOf(base.replace("github.com", "example.org"), base.replace("shizheng", "other"),
            base.replace(tag, "v2.3.1"), base.replace("https:", "http:"))) {
            val apk = asset()
            assertNull(parse(apk.put("browser_download_url", link + apk.getString("name"))).apk)
        }
    }

    @Test fun rejectMalformedDigest() {
        val invalid = release(asset().put("digest", "sha256:abcd"))
        assertEquals(Failure.INVALID, GitHubUpdates.parse(invalid, "2.2.0"))
    }

    @Test fun localizedNotes() {
        val body = "## 简体中文\n更新\n## 繁體中文\n安裝\n## English\nUpdate\nSHA-256 123"
        assertEquals("Update", GitHubUpdates.notesFor(body, "en"))
        assertEquals("安裝", GitHubUpdates.notesFor(body, "zh-Hant"))
        assertEquals("更新", GitHubUpdates.notesFor(body, "zh-Hans"))
        assertEquals("Plain notes", GitHubUpdates.notesFor("Plain notes", "en"))
    }

    @Test fun systemLanguageFallback() {
        for (tag in listOf("zh-TW", "zh-Hant", "zh-HK", "zh-MO"))
            assertEquals("zh-Hant", AppLanguage.supported(Locale.forLanguageTag(tag)))
        for (tag in listOf("zh-Hans", "zh-CN", "zh-SG", "zh-Hans-HK", "fr-FR"))
            assertEquals("zh-Hans", AppLanguage.supported(Locale.forLanguageTag(tag)))
        assertEquals("en", AppLanguage.supported(Locale.US))
    }
}
