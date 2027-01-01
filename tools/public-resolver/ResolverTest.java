// SPDX-License-Identifier: GPL-3.0-or-later
package xyz.kinsonstudio.resolver;

import java.util.*;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonObject;
import org.schabi.newpipe.extractor.downloader.*;

public class ResolverTest {
    private static final String URL="https://www.youtube.com/watch?v=AbCDef-4567";
    private static final String DATA="""
        {"responseContext":{"visitorData":"offline-fixture"},
        "playabilityStatus":{"status":"OK"},
        "videoDetails":{"videoId":"AbCDef-4567","title":"Offline fixture","lengthSeconds":"2","isLiveContent":false},
        "streamingData":{"formats":[
          {"itag":18,"url":"https://test.googlevideo.com/videoplayback?itag=18","width":640,"height":360,"fps":24,"bitrate":380000,"mimeType":"video/mp4"},
          {"itag":22,"url":"https://localhost/videoplayback?itag=22","width":1280,"height":720,"fps":24,"bitrate":380000,"mimeType":"video/mp4"}],
        "adaptiveFormats":[
          {"itag":137,"url":"https://test.googlevideo.com/videoplayback?itag=137","width":1920,"height":1080,"fps":24,"bitrate":820000,"mimeType":"video/mp4"},
          {"itag":140,"url":"https://test.googlevideo.com/videoplayback?itag=140","bitrate":128000,"mimeType":"audio/mp4","audioSampleRate":"44100"}]},
        "contents":{}}
        """;
    static class Fixture extends Downloader {
        String response;
        int calls;
        Fixture(String data) { response=data; }
        @Override public Response execute(Request q) {
            calls++;
            if (calls>10) throw new AssertionError("too many requests");
            String body=q.url().endsWith("/sw.js_data") ? "[[0,0,[[["+ "0,".repeat(16) + "\"fixture\"]]]]]" : response;
            return new Response(200,"OK",Collections.singletonMap("Content-Type",
                    Collections.singletonList("application/json")),body,q.url());
        }
    }
    public static void main(String[] args) throws Exception {
        Fixture fake=new Fixture(DATA);
        String output=PublicResolver.resolve(URL,fake);
        JsonObject value=JsonParser.object().from(output);
        if (value.getArray("formats").size()!=3 || output.contains("localhost") || fake.calls==0)
            throw new AssertionError(output);
        String restricted=DATA.replace("\"status\":\"OK\"","\"status\":\"LOGIN_REQUIRED\",\"reason\":\"Sign in to confirm you are not a bot\"");
        if (!PublicResolver.resolve(URL,new Fixture(restricted)).contains("yt_bot"))
            throw new AssertionError("verification");
        Fixture bad=new Fixture(DATA);
        if (!PublicResolver.resolve(URL.replace("youtube.com","youtube.com.invalid"),bad).contains("unsupported") || bad.calls!=0)
            throw new AssertionError("foreign link");
        System.out.println(output);
    }
}
