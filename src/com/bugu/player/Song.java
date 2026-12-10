package com.bugu.player;

import org.json.JSONArray;
import org.json.JSONObject;

/** 一首竖笛谱。字段与布谷琴谱网站 Song 一致。 */
public class Song {
    public String id = "";
    public String title = "";
    public String subtitle;
    public String author;
    public String sheet = "";
    public String[] tags;
    public int difficulty;   // 0 = 未填
    public int bpm = 100;

    public static String str(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        String v = o.optString(key, null);
        if (v == null) return null;
        v = v.trim();
        return v.isEmpty() || "null".equals(v) ? null : v;
    }

    public JSONObject toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("id", id == null ? "" : id);
            o.put("title", title);
            o.put("bpm", bpm);
            o.put("sheet", sheet);
            if (subtitle != null) o.put("subtitle", subtitle);
            if (author != null) o.put("author", author);
            if (tags != null && tags.length > 0) {
                JSONArray a = new JSONArray();
                for (String t : tags) a.put(t);
                o.put("tags", a);
            }
            if (difficulty > 0) o.put("difficulty", difficulty);
            return o;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public static Song fromJson(JSONObject o) {
        Song s = new Song();
        String id = str(o, "id");
        s.id = id == null ? "" : id;
        String t = str(o, "title");
        s.title = t == null ? "未命名" : t;
        s.subtitle = str(o, "subtitle");
        s.author = str(o, "author");
        String sh = str(o, "sheet");
        s.sheet = sh == null ? "" : sh;
        s.bpm = o.optInt("bpm", 100);
        if (s.bpm <= 0) s.bpm = 100;
        s.difficulty = o.optInt("difficulty", 0);
        try {
            JSONArray arr = o.optJSONArray("tags");
            if (arr != null && arr.length() > 0) {
                s.tags = new String[arr.length()];
                for (int i = 0; i < arr.length(); i++) s.tags[i] = arr.optString(i, "");
            }
        } catch (Exception ignored) {}
        return s;
    }

    /** 列表里的副标题行：出处 · 标签 · 难度 */
    public String metaLine() {
        StringBuilder sb = new StringBuilder();
        if (subtitle != null && !subtitle.isEmpty()) sb.append(subtitle);
        if (tags != null && tags.length > 0) {
            if (sb.length() > 0) sb.append(" · ");
            for (int i = 0; i < tags.length; i++) {
                if (i > 0) sb.append('/');
                sb.append(tags[i]);
            }
        }
        return sb.toString();
    }
}
