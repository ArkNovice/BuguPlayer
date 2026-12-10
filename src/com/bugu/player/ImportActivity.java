package com.bugu.player;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * 导入新谱面。
 * 一个输入框同时接受三种来源，自动识别：
 *  · 布谷琴谱的导入 JSON（对象或数组）
 *  · song?id=xxx 的曲谱链接
 *  · 直接粘贴的谱面文字（A S D F J K L / 1-7 / - 延长 / 0 休止 / [..] 分拍 / | 小节）
 */
public class ImportActivity extends Activity {

    public static final String EXTRA_TEXT = "text";

    private EditText titleInput;
    private EditText bpmInput;
    private EditText sheetInput;
    private TextView hint;
    private Button importBtn;
    private int recognizedTitleAt = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        buildUi();
        Intent it = getIntent();
        if (it != null && it.hasExtra(EXTRA_TEXT)) {
            String t = it.getStringExtra(EXTRA_TEXT);
            if (t != null) sheetInput.setText(t);
        } else {
            prefillFromClipboard();
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(UiKit.BG);
        LinearLayout root = UiKit.column(this);
        int pad = UiKit.dp(this, 16);
        root.setPadding(pad, pad, pad, UiKit.dp(this, 32));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.text(this, "导入新谱面", 22, UiKit.TEXT));
        root.addView(UiKit.text(this, "粘链接 / 粘 JSON / 直接粘谱面文字，自动识别", 12, UiKit.SUBTLE));
        root.addView(UiKit.spacer(this, 12));

        root.addView(UiKit.text(this, "曲名（粘链接或 JSON 时可留空）", 12, UiKit.SUBTLE));
        titleInput = UiKit.input(this, "例如 小星星", "", 1);
        root.addView(titleInput);
        root.addView(UiKit.spacer(this, 10));

        root.addView(UiKit.text(this, "BPM 速度（1 分钟多少拍）", 12, UiKit.SUBTLE));
        bpmInput = UiKit.input(this, "默认 100", "100", 1);
        bpmInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        root.addView(bpmInput);
        root.addView(UiKit.spacer(this, 10));

        root.addView(UiKit.text(this, "谱面内容 / 链接 / JSON", 12, UiKit.SUBTLE));
        sheetInput = UiKit.input(this,
                "A S D F J K L  或  1 2 3 4 5 6 7\n用 | 分小节，- 延长上一个音，0 休止，[ASDF] 一拍四个音\n也可以直接贴 https://bugu-tunes.yixiaojiu.top/song?id=xxxx", "", 10);
        sheetInput.setTypeface(android.graphics.Typeface.MONOSPACE);
        sheetInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                recognize();
            }
        });
        root.addView(sheetInput);
        root.addView(UiKit.spacer(this, 8));

        hint = UiKit.text(this, "", 12, UiKit.SUBTLE);
        root.addView(hint);
        root.addView(UiKit.spacer(this, 12));

        LinearLayout r1 = UiKit.row(this);
        Button pasteBtn = UiKit.button(this, "粘贴剪贴板", UiKit.ACCENT);
        Button fileBtn = UiKit.button(this, "选择文件", UiKit.ACCENT);
        r1.addView(pasteBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 42), 1f), 0, 0, UiKit.dp(this, 6), 0));
        r1.addView(fileBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 42), 1f), UiKit.dp(this, 6), 0, 0, 0));
        root.addView(r1);
        root.addView(UiKit.spacer(this, 10));

        LinearLayout r2 = UiKit.row(this);
        Button cancelBtn = UiKit.button(this, "取消", UiKit.ACCENT);
        importBtn = UiKit.button(this, "导入谱面", UiKit.ACCENT2);
        r2.addView(cancelBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 46), 1f), 0, 0, UiKit.dp(this, 6), 0));
        r2.addView(importBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 46), 1.6f), UiKit.dp(this, 6), 0, 0, 0));
        root.addView(r2);

        root.addView(UiKit.spacer(this, 16));
        root.addView(UiKit.text(this,
                "说明：内置曲库已经带了布谷琴谱的曲子，这里用来加站点上没有的、或者你自己手打的谱子。",
                11, UiKit.SUBTLE));

        setContentView(scroll);

        pasteBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { prefillFromClipboard(); }
        });
        fileBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickFile(); }
        });
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        importBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doImport(); }
        });
    }

    private void prefillFromClipboard() {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            CharSequence cs = cm == null ? null : cm.getText();
            if (cs != null && cs.length() > 0) {
                sheetInput.setText(cs.toString());
                UiKit.toast(this, "已粘贴剪贴板内容");
            } else {
                UiKit.toast(this, "剪贴板是空的");
            }
        } catch (Exception e) {
            UiKit.toast(this, "读不到剪贴板");
        }
    }

    private void pickFile() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, 7001);
        } catch (Exception e) {
            UiKit.toast(this, "打不开文件选择器");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 7001 || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            String text = new String(bos.toByteArray(), "UTF-8");
            sheetInput.setText(text);
            UiKit.toast(this, "已读取文件 " + bos.size() + " 字节");
        } catch (Exception e) {
            UiKit.toast(this, "读文件失败：" + e.getMessage());
        }
    }

    /** 边打边识别，给个反馈。 */
    private void recognize() {
        String t = sheetInput.getText().toString().trim();
        if (t.isEmpty()) {
            hint.setText("");
            return;
        }
        if (t.startsWith("{") || (t.startsWith("[") && t.indexOf('{') >= 0)) {
            hint.setText("识别为：JSON 谱面");
            return;
        }
        String id = OnlineLibrary.extractId(t);
        if (id != null) {
            hint.setText("识别为：在线曲谱 " + id + "（导入时会联网抓取）");
            return;
        }
        if (t.startsWith("http")) {
            hint.setText("识别为：链接（只支持 song?id=xxx）");
            return;
        }
        Song probe = new Song();
        probe.sheet = t;
        probe.bpm = 100;
        try {
            SheetParser.Result r = SheetParser.parse(t);
            hint.setText("识别为：谱面文字 · " + r.notes.size() + " 个音 · " + r.barCount + " 小节");
            if (recognizedTitleAt < 0 && titleInput.getText().toString().trim().isEmpty()) {
                recognizedTitleAt = 1;
            }
        } catch (Exception e) {
            hint.setText("还不能识别：" + e.getMessage());
        }
    }

    private void doImport() {
        final String text = sheetInput.getText().toString().trim();
        if (text.isEmpty()) {
            UiKit.toast(this, "先粘贴谱面内容");
            return;
        }
        int bpm = 100;
        try {
            String bs = bpmInput.getText().toString().trim();
            if (!bs.isEmpty()) bpm = Math.max(20, Math.min(400, Integer.parseInt(bs)));
        } catch (Exception ignored) {}
        final String title = titleInput.getText().toString().trim();
        final int useBpm = bpm;

        boolean online = OnlineLibrary.extractId(text) != null;
        if (!online && text.startsWith("http")) {
            UiKit.toast(this, "只支持 song?id=xxx 的链接");
            return;
        }

        importBtn.setEnabled(false);
        importBtn.setText(online ? "正在抓取…" : "导入中…");
        final boolean needsNet = online;

        new Thread(new Runnable() {
            @Override
            public void run() {
                final SheetImport.Report rep = SheetImport.parse(ImportActivity.this, text, title, useBpm);
                if (rep.ok()) {
                    for (Song s : rep.songs) {
                        // 内置曲同 id 时挪开，避免被导入的版本覆盖进内置分组
                        if (SongStore.isBuiltin(ImportActivity.this, s.id)) s.id = "";
                        SongStore.upsert(ImportActivity.this, s);
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        importBtn.setEnabled(true);
                        importBtn.setText("导入谱面");
                        if (!rep.ok()) {
                            String msg = rep.errors.isEmpty() ? "导入失败" : rep.errors.get(0);
                            UiKit.toast(ImportActivity.this, msg);
                            return;
                        }
                        Song first = rep.songs.get(0);
                        SongStore.settings(ImportActivity.this).edit()
                                .putString("last_song", first.id).apply();
                        String msg = "已导入《" + first.title + "》"
                                + (rep.songs.size() > 1 ? " 等 " + rep.songs.size() + " 首" : "");
                        UiKit.toast(ImportActivity.this, msg);
                        setResult(RESULT_OK);
                        finish();
                    }
                });
            }
        }).start();
    }
}
