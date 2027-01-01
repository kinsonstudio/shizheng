// SPDX-License-Identifier: GPL-3.0-or-later
// Standalone public video metadata CLI. One canonical watch URL on stdin, JSON on stdout.
package xyz.kinsonstudio.resolver;

import com.grack.nanojson.JsonWriter;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.*;
import org.schabi.newpipe.extractor.exceptions.*;
import org.schabi.newpipe.extractor.stream.*;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

public final class PublicResolver {
    private static final Pattern WATCH = Pattern.compile("https://www\\.youtube\\.com/watch\\?v=[a-zA-Z0-9_-]{11}");
    private static final int LIMIT = 6 * 1024 * 1024;
    static final class Failure extends IOException {
        final String code;
        Failure(String code) { super(code); this.code = code; }
    }

    static URI trusted(String text, boolean media) throws Failure {
        try {
            URI address = URI.create(text);
            String host = address.getHost();
            if ("https".equals(address.getScheme()) && host != null && address.getRawUserInfo() == null
                    && address.getPort() == -1 && address.getRawFragment() == null
                    && (media ? host.endsWith(".googlevideo.com") && "/videoplayback".equals(address.getRawPath())
                       : host.equals("www.youtube.com") || host.equals("youtube.com")
                         || host.equals("youtubei.googleapis.com") || host.equals("m.youtube.com"))) {
                return address;
            }
        } catch (IllegalArgumentException ignored) {}
        throw new Failure("private_net");
    }

    // No redirects, persistent state, browser cookies or account data. Requests are metadata only.
    static final class PublicHttp extends Downloader {
        private int requests;
        private Failure blocked;
        @Override public Response execute(Request request) throws IOException {
            if (blocked != null) throw blocked;
            if (++requests > 10) throw new Failure("yt_format");
            URI dest = trusted(request.url(), false);
            String method = request.httpMethod();
            if (!("GET".equals(method) || "POST".equals(method) || "HEAD".equals(method)))
                throw new Failure("unsupported");
            HttpsURLConnection c = (HttpsURLConnection) dest.toURL().openConnection();
            try {
                c.setConnectTimeout(7000);
                c.setReadTimeout(9000);
                c.setUseCaches(false);
                c.setInstanceFollowRedirects(false);
                c.setRequestMethod(method);
                for (Map.Entry<String,List<String>> entry : request.headers().entrySet()) {
                    String name = entry.getKey();
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (lower.contains("cookie") || lower.contains("authorization") || lower.equals("host")
                            || lower.equals("accept-encoding") || lower.equals("content-length")) continue;
                    for (String value : entry.getValue()) c.addRequestProperty(name,value);
                }
                c.setRequestProperty("Accept-Encoding","identity");
                byte[] body = request.dataToSend();
                if (body != null && body.length > 0) {
                    if (!"POST".equals(method) || body.length > 262144) throw new Failure("unsupported");
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(body.length);
                    try (OutputStream out = c.getOutputStream()) { out.write(body); }
                }
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) {
                    String error = code == 429 ? "rate" : code == 401 ? "yt_login"
                            : code == 403 ? "denied" : code == 404 ? "yt_unavailable"
                            : code >= 500 ? "network" : "yt_format";
                    throw blocked = new Failure(error);
                }
                if (c.getContentLengthLong() > LIMIT) throw new Failure("yt_format");
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                try (InputStream stream = c.getInputStream()) {
                    byte[] buf = new byte[16384];
                    for (int n; (n = stream.read(buf)) != -1;) {
                        if (data.size()+n > LIMIT) throw new Failure("yt_format");
                        data.write(buf,0,n);
                    }
                }
                return new Response(code, c.getResponseMessage(), c.getHeaderFields(),
                        new String(data.toByteArray(), StandardCharsets.UTF_8), dest.toString());
            } finally { c.disconnect(); }
        }
    }

    static String reason(Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause()) {
            if (e instanceof Failure) return ((Failure)e).code;
            if (e instanceof ReCaptchaException || e instanceof SignInConfirmNotBotException) return "yt_bot";
            if (e instanceof PrivateContentException) return "yt_private";
            if (e instanceof AgeRestrictedContentException) return "yt_age";
            if (e instanceof PaidContentException || e instanceof YoutubeMusicPremiumContentException) return "restricted";
            if (e instanceof GeographicRestrictionException) return "geo";
            if (e instanceof ContentNotAvailableException)
                return String.valueOf(e.getMessage()).contains("LOGIN_REQUIRED") ? "yt_login" : "yt_unavailable";
            if (e instanceof SSLException) return "tls";
            if (e instanceof IOException) return "network";
            if (e instanceof LinkageError) return "yt_secondary";
        }
        return "yt_format";
    }

    private static void add(List<Map<String,Object>> rows, Stream s, String kind) {
        if (!s.isUrl() || s.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP
                || s.getFormat() == null || rows.size() >= 96) return;
        String text = s.getContent();
        if (text == null || text.length() > 8192) return;
        try { trusted(text,true); } catch (Failure ignored) { return; }
        String ext = s.getFormat().getSuffix();
        Map<String,Object> row = new LinkedHashMap<>();
        if (s instanceof VideoStream) {
            VideoStream v = (VideoStream)s;
            if ((!ext.equals("mp4") && !ext.equals("webm")) || v.getHeight() < 1) return;
            row.put("height",v.getHeight());
            row.put("width",v.getWidth());
            row.put("codec",v.getCodec());
        } else {
            AudioStream a = (AudioStream)s;
            if (!ext.equals("m4a") && !ext.equals("webm")) return;
            if (a.getAudioTrackType()!=null && a.getAudioTrackType()!=AudioTrackType.ORIGINAL) return;
            row.put("bitrate",a.getBitrate());
            row.put("codec",a.getCodec());
        }
        row.put("url",text);
        row.put("kind",kind);
        row.put("ext",ext);
        rows.add(row);
    }

    static String resolve(String url, Downloader http) {
        try {
            if (url == null || !WATCH.matcher(url).matches()) throw new Failure("unsupported");
            NewPipe.init(http);
            StreamExtractor item = ServiceList.YouTube.getStreamExtractor(url);
            item.fetchPage();
            if (http instanceof PublicHttp && ((PublicHttp)http).blocked != null) throw ((PublicHttp)http).blocked;
            if (item.getStreamType()!=StreamType.VIDEO_STREAM) throw new Failure("live");
            if (item.getAgeLimit()!=StreamExtractor.NO_AGE_LIMIT) throw new Failure("yt_age");
            String id = item.getId();
            if (!url.endsWith("="+id)) throw new Failure("yt_format");
            List<Map<String,Object>> formats = new ArrayList<>();
            for (VideoStream v : item.getVideoStreams()) add(formats,v,"muxed");
            for (AudioStream a : item.getAudioStreams()) add(formats,a,"audio");
            for (VideoStream v : item.getVideoOnlyStreams()) add(formats,v,"video");
            if (formats.isEmpty()) throw new Failure("yt_format");
            Map<String,Object> out = new LinkedHashMap<>();
            out.put("id",id);
            out.put("title",item.getName());
            out.put("formats",formats);
            return JsonWriter.string(out);
        } catch (Exception | LinkageError e) {
            return JsonWriter.string(Collections.singletonMap("error",reason(e)));
        }
    }

    public static void main(String[] args) throws IOException {
        CookieHandler.setDefault(null);
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
        String result = resolve(input.readLine(),new PublicHttp());
        System.out.println(result);
    }
}
