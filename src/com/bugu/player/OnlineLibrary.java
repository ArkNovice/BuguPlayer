package com.bugu.player;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 在线曲库：布谷琴谱是 Next.js 静态导出，曲库数据打包在 /_next/static/chunks/*.js 里。
 * 抓首页 -> 找出所有 chunk -> 逐个下载 -> 用括号配平扫描器提取歌曲对象。
 */
public final class OnlineLibrary {

    public static final String BASE = "https://bugu-tunes.yixiaojiu.top";

    public static final class Result {
        public final List<Song> songs = new ArrayList<Song>();
        public final List<String> log = new ArrayList<String>();
        public String error;

        public boolean ok() {
            return error == null && !songs.isEmpty();
        }
    }

    public static Result fetch() {
        Result r = new Result();
        try {
            String home = get(BASE + "/");
            r.log.add("首页 " + home.length() + " 字节");
            Set<String> chunks = new LinkedHashSet<String>();
            collectChunks(home, chunks);
            // 首页只引用通用 chunk，曲库数据在榜单/详情页才用到的 chunk 里，
            // 所以从首页里挑一个 song?id=xxx 链接，抓它的页面把 chunk 补全。
            String sample = firstSongId(home);
            if (sample != null) {
                try {
                    String detail = get(BASE + "/song?id=" + sample);
                    collectChunks(detail, chunks);
                    r.log.add("详情页 " + detail.length() + " 字节");
                } catch (Exception e) {
                    r.log.add("详情页抓取失败：" + e.getMessage());
                }
            }
            if (chunks.isEmpty()) {
                r.error = "页面里没找到脚本地址，站点可能改版了";
                return r;
            }
            r.log.add("找到 " + chunks.size() + " 个脚本");
            Map<String, Song> found = new LinkedHashMap<String, Song>();
            int scanned = 0;
            for (String c : chunks) {
                String js;
                try {
                    js = get(BASE + c);
                } catch (Exception e) {
                    continue;
                }
                scanned++;
                scan(js, found);
            }
            r.log.add("扫描 " + scanned + " 个脚本，解析出 " + found.size() + " 首");
            r.songs.addAll(found.values());
            if (r.songs.isEmpty()) r.error = "脚本里没解析到曲目，站点可能改版了";
            return r;
        } catch (Exception e) {
            r.error = "联网失败：" + e.getClass().getSimpleName() + " " + String.valueOf(e.getMessage());
            return r;
        }
    }

    private static void collectChunks(String html, Set<String> out) {
        Matcher m = Pattern.compile("/_next/static/chunks/[A-Za-z0-9._-]+\\.js").matcher(html);
        while (m.find()) out.add(m.group());
    }

    /** 从首页 HTML 里抓第一个 song?id=xxx。 */
    private static String firstSongId(String html) {
        Matcher m = Pattern.compile("song\\?id=([A-Za-z0-9_-]{3,32})").matcher(html);
        if (m.find()) return m.group(1);
        return null;
    }

    /** 用括号配平扫描出形如 {id:"xxxx",title:"...",bpm:90,sheet:`...`} 的对象。 */
    private static void scan(String js, Map<String, Song> out) {
        int from = 0;
        while (true) {
            int start = js.indexOf("{id:\"", from);
            if (start < 0) return;
            int end = matchBrace(js, start);
            if (end <= start) {
                from = start + 4;
                continue;
            }
            from = end;
            try {
                Song s = parseObject(js.substring(start, end));
                if (s != null && !out.containsKey(s.id)) out.put(s.id, s);
            } catch (Exception ignored) {}
        }
    }

    private static int matchBrace(String s, int start) {
        int depth = 0;
        char quote = 0;
        boolean tpl = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (tpl) {
                if (c == '\\') { i++; continue; }
                if (c == '`') tpl = false;
                continue;
            }
            if (quote != 0) {
                if (c == '\\') { i++; continue; }
                if (c == quote) quote = 0;
                continue;
            }
            if (c == '"' || c == '\'') { quote = c; continue; }
            if (c == '`') { tpl = true; continue; }
            if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return i + 1;
            }
        }
        return -1;
    }

    private static Song parseObject(String body) {
        String id = field(body, "id");
        String title = field(body, "title");
        String bpmStr = numField(body, "bpm");
        String sheet = tplField(body, "sheet");
        if (id == null || title == null || bpmStr == null || sheet == null) return null;

        Song s = new Song();
        s.id = id;
        s.title = title;
        s.bpm = (int) Double.parseDouble(bpmStr);
        s.sheet = sheet;
        s.subtitle = field(body, "subtitle");
        s.author = field(body, "author");
        String diff = numField(body, "difficulty");
        if (diff != null) s.difficulty = (int) Double.parseDouble(diff);
        List<String> tags = arrayField(body, "tags");
        if (!tags.isEmpty()) s.tags = tags.toArray(new String[0]);
        try {
            if (SheetParser.parse(s.sheet).notes.isEmpty()) return null;
        } catch (Exception e) {
            return null;
        }
        return s;
    }

    private static String field(String body, String key) {
        String needle = key + ":\"";
        int i = body.indexOf(needle);
        if (i < 0) return null;
        int p = i + needle.length();
        StringBuilder sb = new StringBuilder();
        while (p < body.length()) {
            char c = body.charAt(p);
            if (c == '\\' && p + 1 < body.length()) {
                char n = body.charAt(p + 1);
                if (n == 'n') sb.append('\n');
                else if (n == 't') sb.append('\t');
                else sb.append(n);
                p += 2;
                continue;
            }
            if (c == '"') break;
            sb.append(c);
            p++;
        }
        return sb.toString();
    }

    private static String numField(String body, String key) {
        int i = body.indexOf(key + ":");
        if (i < 0) return null;
        int p = i + key.length() + 1;
        while (p < body.length() && Character.isWhitespace(body.charAt(p))) p++;
        int q = p;
        while (q < body.length() && (Character.isDigit(body.charAt(q)) || body.charAt(q) == '.')) q++;
        if (q == p) return null;
        return body.substring(p, q);
    }

    private static String tplField(String body, String key) {
        String needle = key + ":`";
        int i = body.indexOf(needle);
        if (i < 0) return null;
        int p = i + needle.length();
        StringBuilder sb = new StringBuilder();
        while (p < body.length()) {
            char c = body.charAt(p);
            if (c == '\\' && p + 1 < body.length()) {
                char n = body.charAt(p + 1);
                if (n == 'n') sb.append('\n');
                else if (n == 't') sb.append('\t');
                else sb.append(n);
                p += 2;
                continue;
            }
            if (c == '`') break;
            sb.append(c);
            p++;
        }
        return sb.toString().trim();
    }

    private static List<String> arrayField(String body, String key) {
        List<String> out = new ArrayList<String>();
        int i = body.indexOf(key + ":[");
        if (i < 0) return out;
        int p = body.indexOf('[', i);
        int end = body.indexOf(']', p);
        if (end < 0) return out;
        String inner = body.substring(p + 1, end);
        Matcher m = Pattern.compile("\"([^\"]*)\"").matcher(inner);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    /** 按 id 从在线曲库里抓一首。 */
    public static Song fetchById(String id) {
        if (id == null || id.isEmpty()) return null;
        try {
            String detail = get(BASE + "/song?id=" + id);
            Set<String> chunks = new LinkedHashSet<String>();
            collectChunks(detail, chunks);
            // 详情页的 chunk 可能不全，补上首页的
            collectChunks(get(BASE + "/"), chunks);
            Map<String, Song> found = new LinkedHashMap<String, Song>();
            for (String c : chunks) {
                try {
                    scan(get(BASE + c), found);
                } catch (Exception ignored) {}
            }
            Song s = found.get(id);
            if (s != null) return s;
            for (Song cand : found.values()) if (id.equals(cand.id)) return cand;
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 从 song?id=xxxx 里取出 id。 */
    public static String extractId(String text) {
        if (text == null) return null;
        Matcher m = Pattern.compile("song\\?id=([a-z0-9]{4,32})").matcher(text.trim());
        if (m.find()) return m.group(1);
        return null;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) BuguPlayer");
        c.setInstanceFollowRedirects(true);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                return new String(bos.toByteArray(), "UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }
}
