package studio.kinson.framepick

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import studio.kinson.framepick.data.*

class DiagnosticsTest {
    private val task = Task("1234abcd-f207-4c32-8754-71453be0e178",
        "https://www.youtube.com/watch?v=AbCDef-4567&si=SECRET", "youtube", "www.youtube.com",
        Quality.HD, Folder.MOVIES, title="SECRET title", caption="SECRET caption",
        stage=Stage.FAILED, error="yt_bot")

    @Test fun canonicalSingleVideo() {
        val url = "https://www.youtube.com/watch?v=AbCDef-4567"
        for (raw in listOf(task.source, "https://youtu.be/AbCDef-4567?t=28&si=xyz",
                "https://www.youtube.com/shorts/AbCDef-4567?feature=share",
                "https://m.youtube.com/watch?list=test&v=AbCDef-4567",
                "https://www.youtube-nocookie.com/embed/AbCDef-4567")) {
            assertEquals(url,Links.youtubeVideo(raw))
            assertEquals(url,Links.first(raw)?.url)
        }
        for (bad in listOf("http://youtube.com.example.com/watch?v=AbCDef-4567",
                "https://www.youtube.com/redirect?q=AbCDef-4567", "javascript:alert(1)",
                "https://example.org@youtube.com/watch?v=AbCDef-4567", "https://www.youtube.com/playlist?list=abc"))
            assertNull(Links.youtubeVideo(bad))
    }

    @Test fun noPrivateContentInLogs() {
        val event = LogEntry.from(task,Stage.RESOLVE)
        val json = event.encode().toString()
        assertFalse(json.contains("SECRET"))
        assertFalse(json.contains("www."))
        assertFalse(json.contains("AbCDef"))
        assertEquals("1234abcd",event.task)
        assertEquals("yt_bot",event.error)
        assertEquals(event,LogEntry.read(JSONObject(json)))
    }

    @Test fun unexpectedFieldsCannotBecomeLogText() {
        val event = LogEntry.from(task.copy(error="SECRET",id="SECRET",key="SECRET"))
        assertFalse(event.encode().toString().contains("SECRET"))
        assertEquals("unsupported",event.error)
        assertEquals("web",event.site)
        assertEquals("",event.task)
    }

    @Test fun separateLocalImportFromNetworkAndRepair() {
        val local = task.copy(source="content://provider/movie",method="import")
        assertTrue(local.localImport)
        assertFalse(local.youtubeHelp)
        assertFalse(local.localEdit)
        assertTrue(task.youtubeHelp)
        assertFalse(task.copy(method="import").localImport)
        assertEquals("local",LogEntry.from(local).site)
    }
}
