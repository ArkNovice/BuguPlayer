package com.bugu.player;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** 曲库：内置曲（assets/songs.json）+ 导入曲（本机存储）。 */
public final class SongStore {

    private static final String PREF = "bugu_store";
    private static final String KEY_IMPORTED = "imported_songs";

    private static List<Song> builtin;

    public static List<Song> builtin(Context ctx) {
        if (builtin != null) return builtin;
        List<Song> list = new ArrayList<Song>();
        try {
            InputStream in = ctx.getAssets().open("songs.json");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            JSONArray arr = new JSONArray(new String(bos.toByteArray(), "UTF-8"));
            for (int i = 0; i < arr.length(); i++) list.add(Song.fromJson(arr.getJSONObject(i)));
        } catch (Exception e) {
            // 内置库读不到时留空，App 仍可用（靠导入）
        }
        builtin = list;
        return list;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static List<Song> imported(Context ctx) {
        List<Song> list = new ArrayList<Song>();
        try {
            String raw = prefs(ctx).getString(KEY_IMPORTED, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) list.add(Song.fromJson(arr.getJSONObject(i)));
        } catch (Exception ignored) {}
        return list;
    }

    private static void saveImported(Context ctx, List<Song> songs) {
        JSONArray arr = new JSONArray();
        for (Song s : songs) arr.put(s.toJson());
        prefs(ctx).edit().putString(KEY_IMPORTED, arr.toString()).apply();
    }

    /** 全部曲目：内置在前，导入在后。 */
    public static List<Song> all(Context ctx) {
        List<Song> list = new ArrayList<Song>(builtin(ctx));
        list.addAll(imported(ctx));
        return list;
    }

    public static Song find(Context ctx, String id) {
        if (id == null) return null;
        for (Song s : all(ctx)) if (id.equals(s.id)) return s;
        return null;
    }

    /** 新增或按 id 覆盖。 */
    public static void upsert(Context ctx, Song song) {
        if (song.id == null || song.id.isEmpty()) song.id = newId(ctx);
        List<Song> list = imported(ctx);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(song.id)) {
                list.set(i, song);
                saveImported(ctx, list);
                return;
            }
        }
        list.add(song);
        saveImported(ctx, list);
    }

    public static void delete(Context ctx, String id) {
        List<Song> list = imported(ctx);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id.equals(id)) list.remove(i);
        }
        saveImported(ctx, list);
    }

    public static boolean isBuiltin(Context ctx, String id) {
        for (Song s : builtin(ctx)) if (s.id.equals(id)) return true;
        return false;
    }

    public static String newId(Context ctx) {
        String alphabet = "abcdefghijklmnopqrstuvwxyz0123456789";
        java.util.Random rnd = new java.util.Random();
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) sb.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
            String id = sb.toString();
            if (find(ctx, id) == null) return id;
        }
        return "song" + System.currentTimeMillis();
    }

    public static SharedPreferences settings(Context ctx) {
        return ctx.getSharedPreferences("bugu_settings", Context.MODE_PRIVATE);
    }
}
