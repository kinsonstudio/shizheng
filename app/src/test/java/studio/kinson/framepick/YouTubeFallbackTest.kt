package studio.kinson.framepick

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import studio.kinson.framepick.data.*
import studio.kinson.framepick.engine.TransferError
import studio.kinson.framepick.engine.YouTubeFallback

class YouTubeFallbackTest {
    private val watch = "https://www.youtube.com/watch?v=AbCDef-4567"
    private val task = Task("1234abcd","https://youtu.be/AbCDef-4567?si=SECRET","youtube",
        "youtu.be",Quality.HD,Folder.MOVIES,stage=Stage.RESOLVE)
    @Test fun successSkipsSecondary() = runBlocking {
        assertEquals("primary",YouTubeFallback.resolve({ task },{ "primary" },{ _,_ -> error("duplicate") }))
    }
    @Test fun fallbackOnceWithCleanUrl() = runBlocking {
        for (reason in listOf("yt_format","yt_runtime","no_video","unsupported")) {
            var count = 0
            val result = YouTubeFallback.resolve({ task }, { throw TransferError(reason) }) { url, code ->
                assertEquals(reason,code)
                assertEquals(watch,url)
                ++count
            }
            assertEquals(1,result)
        }
    }
    @Test fun blocksAccessAndOtherFailures() {
        for (reason in listOf("yt_bot","yt_login","yt_age","yt_private","yt_unavailable","rate","verify",
            "geo","denied","live","playlist","restricted","network","tls","private_net","storage","wifi",
            "interrupted","timeout","expired","merge","yt_secondary","offline")) {
            assertNull(reason, YouTubeFallback.target(task,reason))
        }
    }
    @Test fun cannotReenterOrSwitchOtherPlatforms() {
        for (t in listOf(task.copy(key="bilibili"),task.copy(stage=Stage.ALTERNATE),
            task.copy(stage=Stage.TRANSFER),task.copy(stage=Stage.CANCELED),
            task.copy(method="import",source="content://provider/item"),
            task.copy(source="https://youtube.com/playlist?list=abc"),
            task.copy(source="https://youtube.com.fake.org/watch?v=AbCDef-4567"))) {
            assertNull(YouTubeFallback.target(t,"yt_format"))
        }
    }
    @Test fun secondaryFailureAndCancellationDoNotRestart() = runBlocking {
        for (t in listOf(task,task.copy(stage=Stage.CANCELED))) {
            var switched = 0
            val error = runCatching {
                YouTubeFallback.resolve<Unit>({t},{throw TransferError("yt_format")}) { _,_ ->
                    switched++
                    throw TransferError("yt_bot")
                }
            }.exceptionOrNull() as TransferError
            assertEquals(if (t.active) "yt_bot" else "yt_format",error.code)
            assertEquals(if (t.active) 1 else 0,switched)
        }
    }
    @Test fun diagnosticsContainOnlyCodes() {
        val e = LogEntry.from(task.copy(stage=Stage.ALTERNATE,error="yt_runtime"), Stage.RESOLVE)
        val s = e.encode().toString()
        assertTrue(s.contains("yt_runtime") && !s.contains("SECRET") && !s.contains("youtu.be"))
        assertEquals(e,LogEntry.read(JSONObject(s)))
        assertFalse(e.failure)
    }
    @Test fun validatesResponseIdentityAndSanitizesErrors() {
        val ok = """{"id":"AbCDef-4567","formats":[{}]}"""
        assertEquals("AbCDef-4567",YouTubeFallback.parse(ok,watch).getString("id"))
        for ((text,code) in listOf(ok.replace("AbC","AbD") to "yt_format",
            """{"error":"yt_bot"}""" to "yt_bot", """{"error":"SECRET"}""" to "unsupported",
            "not json" to "yt_secondary")) {
            val failure = runCatching { YouTubeFallback.parse(text,watch) }.exceptionOrNull()
            assertEquals(code,(failure as TransferError).code)
        }
    }
}
