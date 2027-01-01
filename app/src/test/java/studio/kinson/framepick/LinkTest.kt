package studio.kinson.framepick

import org.junit.Assert.*
import org.junit.Test
import studio.kinson.framepick.data.*
import studio.kinson.framepick.engine.safeTitle

class LinkTest {
    @Test fun pastedDouyinMessage() {
        for (scheme in listOf("https://", "https\\://", "HTTPS\\://")) {
            val shared = "8.76 复制打开抖音，看看【🌈作者的作品】一条作品... " + scheme +
                "v.douyin.com/Abcd123X/ s@R.kp :9pm 09/17 RkP:/"
            val link = Links.findAll(shared).single()
            assertEquals("douyin", link.platform.key)
            assertEquals("https://v.douyin.com/Abcd123X/", link.url)
        }
        assertNull(Links.first("https://v.douyin.com\\@example.com/"))
    }
    @Test fun sharedMessages() {
        val map=mapOf("2.3 打开抖音，看看  https://v.douyin.com/abcXYZ/ 复制文案" to "douyin",
            "【来自 B 站】https://b23.tv/MYtEJv1！" to "bilibili",
            "点击 https://v.kuaishou.com/a_BC，打开快手" to "kuaishou",
            "youtu.be/abcdef12345" to "youtube",
            "https://www.youtube.com/shorts/abc" to "youtube",
            "https://vm.tiktok.com/abc/" to "tiktok",
            "BV11441157TK" to "bilibili",
            "https://example.org/clip.MP4?t=1" to "direct")
        map.forEach { (text,key) -> assertEquals(key,Links.first(text)?.platform?.key) }
    }
    @Test fun noSpoofing() {
        for (t in listOf("javascript:alert(1)","file:///hello.mp4","http://127.0.0.1/a.mp4",
            "https://a:b@example.com/","http://localhost/", "http://192.168.1.32/test")) assertNull(Links.first(t))
        assertEquals("web", Links.first("https://youtube.com.example.org/abc")?.platform?.key)
    }
    @Test fun multipleAndSigned() {
        val text="(https://example.com/c.mp4?a=x%2B&amp;b=1) https://b23.tv/abc"
        val result=Links.findAll(text)
        assertEquals(2,result.size)
        assertEquals("https://example.com/c.mp4?a=x%2B&b=1",result[0].url)
    }
    @Test fun catalog() {
        assertEquals(58,Platforms.sites.size)
        assertEquals(10,Platforms.favorites.distinct().size)
        Platforms.sites.forEach { p -> assertEquals(p.key, Links.first(p.home)?.platform?.key) }
    }
    @Test fun safeFilename() {
        assertFalse(safeTitle("../../../a/b.mov").contains("/"))
        assertEquals("视频",safeTitle("..."))
        assertTrue(safeTitle("花".repeat(155)).length <=54)
    }
}
