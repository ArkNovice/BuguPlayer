package com.bugu.player;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 谱面导入：一份文本，自动判断是哪一种格式。
 *  1) 布谷琴谱的导入 JSON（单个对象或数组）
 *  2) song?id=xxx 的曲谱链接（在线抓取）
 *  3) 直接粘贴的谱面文字（A S D F J K L、1-7、- 延长、0 休止、[..] 分拍、| 小节线）
 */
public final class SheetImport {

    public static final class Report {
        public final List<Song> songs = new ArrayList<Song>();
        public final List<String> errors = new ArrayList<String>();
        public String kind = "谱面文字";

        public boolean ok() {
            return !songs.isEmpty();
        }
    }

    /** 谱面里允许出现的字符：按键字母、数字、[ ] | - 和空白。 */
    private static final Pattern SHEET_CHARS =
            Pattern.compile("^[A-Za-z0-9\\[\\]\\|\\-\\s]+$");

    public static Report parse(Context ctx, String text, String title, int bpm) {
        Report r = new Report();
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            r.errors.add("内容是空的");
            return r;
        }

        if (t.startsWith("{")) {
            r.kind = "JSON";
            parseOne(r, t);
            return r;
        }
        if (t.startsWith("[") && t.indexOf('{') >= 0) {
            r.kind = "JSON 数组";
            parseMany(r, t);
            return r;
        }

        String id = OnlineLibrary.extractId(t);
        if (id != null) {
            r.kind = "曲谱链接";
            Song s = OnlineLibrary.fetchById(id);
            if (s == null) r.errors.add("没抓到这首曲子，检查网络或链接是否还有效");
            else r.songs.add(s);
            return r;
        }
        if (t.startsWith("http")) {
            r.errors.add("只支持布谷琴谱 song?id=xxx 的链接");
            return r;
        }

        if (!SHEET_CHARS.matcher(t).matches()) {
            r.errors.add("既不是谱面、也不是 JSON 或链接");
            return r;
        }

        Song s = new Song();
        s.title = (title == null || title.trim().isEmpty()) ? "导入的谱面" : title.trim();
        s.bpm = bpm > 0 ? bpm : 100;
        s.sheet = t;
        try {
            SheetParser.Result parsed = SheetParser.parse(s.sheet);
            if (parsed.notes.isEmpty()) {
                r.errors.add("谱面里没有音");
                return r;
            }
            s.difficulty = parsed.barCount <= 8 ? 1 : (parsed.barCount <= 16 ? 2 : 3);
        } catch (Exception e) {
            r.errors.add(e.getMessage() == null ? "谱面解析失败" : e.getMessage());
            return r;
        }
        r.songs.add(s);
        return r;
    }

    private static void parseOne(Report r, String t) {
        try {
            addIfPlayable(r, Song.fromJson(new JSONObject(t)));
        } catch (Exception e) {
            r.errors.add("JSON 解析失败：" + e.getMessage());
        }
    }

    private static void parseMany(Report r, String t) {
        try {
            JSONArray arr = new JSONArray(t);
            for (int i = 0; i < arr.length(); i++) {
                try {
                    addIfPlayable(r, Song.fromJson(arr.getJSONObject(i)));
                } catch (Exception e) {
                    r.errors.add("第 " + (i + 1) + " 首：" + e.getMessage());
                }
            }
        } catch (Exception e) {
            r.errors.add("JSON 解析失败：" + e.getMessage());
        }
    }

    private static void addIfPlayable(Report r, Song s) {
        try {
            SheetParser.Result parsed = SheetParser.parse(s.sheet);
            if (parsed.notes.isEmpty()) {
                r.errors.add(s.title + "：谱面里没有音");
                return;
            }
        } catch (Exception e) {
            r.errors.add(s.title + "：" + e.getMessage());
            return;
        }
        r.songs.add(s);
    }
}
