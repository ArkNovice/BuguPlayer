package com.bugu.player;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * 看谱 / 自己练。布局参照布谷琴谱网站的曲谱页：
 *   顶部模式切换 → 播放控制卡（播放/倍速/BPM/循环）→ 选小节提示 → 小节卡片谱面 → 底部 7 键
 *
 * 四个模式：
 *   试听  自动走谱，键位跟着亮
 *   跟弹  按对了才往下走，不限速度
 *   节奏  跟着节拍弹，记录错音
 *   看谱  整首一屏看完，不弹
 *
 * 点任意小节可选中练习区间，再点另一小节扩展成连续区间。
 */
public class SheetViewActivity extends Activity {

    public static final String EXTRA_ID = "song_id";

    private static final String[] MODES = {"试听", "跟弹", "节奏", "看谱"};
    private static final String[] MODE_DESC = {
            "先听一遍，键位会跟着亮",
            "按对了才往下走，不限速度",
            "跟着节拍弹，看看准不准",
            "整首一屏看完，适合当副屏",
    };
    private static final double[] RATES = {0.5, 0.75, 1.0};
    private static final String[] RATE_LABELS = {"0.5x", "0.75x", "原速"};

    private static final int MODE_PREVIEW = 0;
    private static final int MODE_WAIT = 1;
    private static final int MODE_RHYTHM = 2;
    private static final int MODE_SHEET = 3;

    private Song song;
    private SheetParser.Result sheet;

    private int mode = MODE_PREVIEW;
    private int bpm;
    private boolean loop;
    private boolean showLetters;
    /** 选中的小节区间；-1 表示全曲。 */
    private int selStart = -1, selEnd = -1;

    private SheetBoard board;
    private ScrollView boardScroll;
    private TextView hintView;
    private TextView progressView;
    private TextView modeDescView;
    private LinearLayout modeBar;
    private Button playBtn;
    private Button[] keyButtons = new Button[7];
    private Button[] rateButtons = new Button[3];
    private Button letterBtn;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Player player = new Player(new Player.Host() {
        @Override public android.accessibilityservice.AccessibilityService service() {
            return AutoPlayerService.get();
        }
    });

    private boolean playing;
    private int nextNote;          // 跟弹模式：下一个该按的音
    private boolean[] doneNotes;
    private int mistakes;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String id = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_ID);
        song = SongStore.find(this, id);
        if (song == null) {
            UiKit.toast(this, "找不到这首曲子");
            finish();
            return;
        }
        try {
            sheet = SheetParser.parse(song.sheet);
        } catch (Exception e) {
            UiKit.toast(this, "谱面有误：" + e.getMessage());
            finish();
            return;
        }
        if (sheet.notes.isEmpty()) {
            UiKit.toast(this, "这首曲子没有音符");
            finish();
            return;
        }
        bpm = song.bpm;
        showLetters = "keyboard".equals(SongStore.settings(this).getString("key_label", "number"));
        doneNotes = new boolean[sheet.notes.size()];
        buildUi();
    }

    @Override
    public void onBackPressed() {
        stopAll();
        super.onBackPressed();
    }

    // ================= 界面 =================

    private void buildUi() {
        LinearLayout root = UiKit.column(this);
        root.setBackgroundColor(UiKit.BG);

        root.addView(buildTopBar());
        root.addView(buildModeBar());
        root.addView(buildControlCard());
        root.addView(buildHintLine());

        // 谱面区
        board = new SheetBoard(this, sheet);
        board.setShowLetters(showLetters);
        board.setOnBarClick(new SheetBoard.OnBarClick() {
            @Override public void onBarClick(int barIndex) { selectBar(barIndex); }
        });

        boardScroll = new ScrollView(this);
        boardScroll.setVerticalScrollBarEnabled(true);
        boardScroll.addView(board, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(boardScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(buildKeyPad());

        setContentView(root);
        setMode(MODE_PREVIEW, true);
        updateProgress();
    }

    private View buildTopBar() {
        LinearLayout bar = UiKit.row(this);
        int p = UiKit.dp(this, 10);
        bar.setPadding(p, UiKit.dp(this, 8), p, UiKit.dp(this, 4));

        Button back = UiKit.button(this, "← 返回", UiKit.ACCENT);
        bar.addView(back, UiKit.lp(UiKit.dp(this, 70), UiKit.dp(this, 36)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        LinearLayout box = UiKit.column(this);
        TextView title = UiKit.text(this, song.title, 16, UiKit.TEXT);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(title);
        String meta = song.bpm + " BPM · " + sheet.bars.size() + " 小节 · " + sheet.notes.size() + " 个音";
        box.addView(UiKit.text(this, meta, 11, UiKit.SUBTLE));
        LinearLayout.LayoutParams lp = UiKit.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(UiKit.dp(this, 10), 0, UiKit.dp(this, 6), 0);
        bar.addView(box, lp);

        letterBtn = UiKit.button(this, showLetters ? "ASD" : "123", UiKit.ACCENT2);
        bar.addView(letterBtn, UiKit.lp(UiKit.dp(this, 56), UiKit.dp(this, 36)));
        letterBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleLetters(); }
        });
        return bar;
    }

    private View buildModeBar() {
        modeBar = UiKit.row(this);
        int p = UiKit.dp(this, 10);
        modeBar.setPadding(p, UiKit.dp(this, 4), p, UiKit.dp(this, 4));
        for (int i = 0; i < MODES.length; i++) {
            final int m = i;
            Button b = UiKit.button(this, MODES[i], UiKit.CARD);
            LinearLayout.LayoutParams lp = UiKit.lp(0, UiKit.dp(this, 38), 1f);
            int gap = UiKit.dp(this, 4);
            lp.setMargins(i == 0 ? 0 : gap / 2, 0, i == MODES.length - 1 ? 0 : gap / 2, 0);
            modeBar.addView(b, lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setMode(m, false); }
            });
        }
        return modeBar;
    }

    private View buildControlCard() {
        LinearLayout card = UiKit.column(this);
        int p = UiKit.dp(this, 12);
        card.setPadding(p, p, p, p);
        card.setBackground(UiKit.round(UiKit.CARD, UiKit.dp(this, 16)));
        LinearLayout.LayoutParams clp = UiKit.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4));
        card.setLayoutParams(clp);

        // 第一行：播放 / 进度
        LinearLayout row1 = UiKit.row(this);
        playBtn = UiKit.button(this, "▶ 播放", Color.parseColor("#FFFF9F68"));
        playBtn.setTextColor(Color.WHITE);
        row1.addView(playBtn, UiKit.lp(UiKit.dp(this, 100), UiKit.dp(this, 44)));
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlay(); }
        });

        progressView = UiKit.text(this, "", 12, UiKit.SUBTLE);
        LinearLayout.LayoutParams plp = UiKit.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        plp.setMargins(UiKit.dp(this, 12), 0, 0, 0);
        row1.addView(progressView, plp);
        card.addView(row1);

        // 第二行：倍速
        LinearLayout row2 = UiKit.row(this);
        LinearLayout.LayoutParams r2lp = UiKit.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.setMargins(0, UiKit.dp(this, 10), 0, 0);
        row2.setLayoutParams(r2lp);

        for (int i = 0; i < RATES.length; i++) {
            final double rate = RATES[i];
            final int idx = i;
            Button b = UiKit.button(this, RATE_LABELS[i], UiKit.BG);
            row2.addView(b, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 34), 1f),
                    0, 0, i == RATES.length - 1 ? UiKit.dp(this, 8) : UiKit.dp(this, 4), 0));
            rateButtons[i] = b;
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setRate(idx); }
            });
        }

        TextView bpmLabel = UiKit.text(this, bpm + " BPM", 13, UiKit.TEXT);
        bpmLabel.setSingleLine(true);
        row2.addView(bpmLabel, UiKit.lp(UiKit.dp(this, 72), ViewGroup.LayoutParams.WRAP_CONTENT));
        bpmLabel.setTag("bpmLabel");
        card.addView(row2);
        this.bpmLabel = bpmLabel;

        // 第三行：BPM 滑条 + 循环
        LinearLayout row3 = UiKit.row(this);
        LinearLayout.LayoutParams r3lp = UiKit.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        r3lp.setMargins(0, UiKit.dp(this, 6), 0, 0);
        row3.setLayoutParams(r3lp);

        SeekBar seek = new SeekBar(this);
        seek.setMax(seekerMax(bpm) - 30);
        seek.setProgress(Math.max(0, Math.min(seek.getMax(), bpm - 30)));
        row3.addView(seek, UiKit.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                setBpm(30 + progress);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        Button loopBtn = UiKit.button(this, loop ? "循环 开" : "循环", UiKit.BG);
        row3.addView(loopBtn, UiKit.margins(UiKit.lp(UiKit.dp(this, 80), UiKit.dp(this, 34)),
                UiKit.dp(this, 8), 0, 0, 0));
        loopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                loop = !loop;
                ((Button) v).setText(loop ? "循环 开" : "循环");
                player.setLooping(loop);
            }
        });
        card.addView(row3);

        modeDescView = UiKit.text(this, MODE_DESC[mode], 11, UiKit.SUBTLE);
        LinearLayout.LayoutParams dlp = UiKit.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.setMargins(0, UiKit.dp(this, 8), 0, 0);
        modeDescView.setLayoutParams(dlp);
        card.addView(modeDescView);

        return card;
    }

    private TextView bpmLabel;

    private View buildHintLine() {
        hintView = UiKit.text(this, "", 11, UiKit.SUBTLE);
        LinearLayout.LayoutParams lp = UiKit.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(UiKit.dp(this, 12), UiKit.dp(this, 4), UiKit.dp(this, 12), UiKit.dp(this, 4));
        hintView.setLayoutParams(lp);
        hintView.setText("点任意小节可单独练习该小节，再点另一小节可选连续区间");
        return hintView;
    }

    private View buildKeyPad() {
        LinearLayout pad = UiKit.row(this);
        int p = UiKit.dp(this, 8);
        pad.setPadding(p, UiKit.dp(this, 6), p, UiKit.dp(this, 8));
        pad.setBackgroundColor(Color.parseColor("#FF151C2A"));

        for (int i = 0; i < 7; i++) {
            final int key = i;
            LinearLayout cell = UiKit.column(this);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);

            Button b = UiKit.button(this, showLetters ? SheetParser.KEYS[i]
                    : String.valueOf(i + 1), UiKit.CARD);
            b.setBackground(circle(UiKit.CARD));
            b.setTextSize(16);
            b.setTextColor(SheetBoard.noteColor(i));
            cell.addView(b, UiKit.lp(UiKit.dp(this, 44), UiKit.dp(this, 44)));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { pressKey(key); }
            });
            keyButtons[i] = b;

            TextView sub = UiKit.text(this, SheetParser.SOLFEGE[i], 9, UiKit.SUBTLE);
            sub.setGravity(Gravity.CENTER);
            cell.addView(sub);
            pad.addView(cell, UiKit.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return pad;
    }

    private GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    // ================= 交互 =================

    private void toggleLetters() {
        showLetters = !showLetters;
        letterBtn.setText(showLetters ? "ASD" : "123");
        board.setShowLetters(showLetters);
        board.invalidate();
        for (int i = 0; i < 7; i++) {
            keyButtons[i].setText(showLetters ? SheetParser.KEYS[i] : String.valueOf(i + 1));
        }
        SongStore.settings(this).edit()
                .putString("key_label", showLetters ? "keyboard" : "number").apply();
    }

    private int seekerMax(int base) {
        return Math.max(160, (int) Math.ceil(base * 1.25 / 5.0) * 5);
    }

    private void setRate(int idx) {
        if (playing) return;
        double rate = RATES[idx];
        setBpm(rate == 1.0 ? song.bpm : Math.max(30, (int) Math.round(song.bpm * rate)));
        refreshRateButtons();
    }

    private void refreshRateButtons() {
        for (int i = 0; i < RATES.length; i++) {
            int target = RATES[i] == 1.0 ? song.bpm
                    : Math.max(30, (int) Math.round(song.bpm * RATES[i]));
            boolean active = bpm == target;
            rateButtons[i].setBackground(UiKit.round(active ? UiKit.ACCENT : UiKit.BG, UiKit.dp(this, 10)));
            rateButtons[i].setTextColor(active ? Color.parseColor("#FF101722") : UiKit.TEXT);
        }
    }

    private void setBpm(int v) {
        bpm = Math.max(30, Math.min(seekerMax(song.bpm), v));
        if (bpmLabel != null) bpmLabel.setText(bpm + " BPM");
        refreshRateButtons();
    }

    private void setMode(int m, boolean initial) {
        mode = m;
        stopAll();
        if (board == null || modeBar == null) return;
        for (int i = 0; i < MODES.length; i++) {
            Button b = (Button) modeBar.getChildAt(i);
            boolean active = i == m;
            b.setBackground(UiKit.round(active ? UiKit.WHITE : UiKit.CARD, UiKit.dp(this, 10)));
            b.setTextColor(active ? Color.parseColor("#FF101722") : UiKit.SUBTLE);
        }
        modeDescView.setText(MODE_DESC[m]);
        playBtn.setEnabled(m != MODE_SHEET);
        playBtn.setText("▶ 播放");

        java.util.Arrays.fill(doneNotes, false);
        board.setDone(doneNotes);
        board.setActiveNote(-1);
        nextNote = 0;
        mistakes = 0;
        updateProgress();

        if (m == MODE_SHEET) {
            hintView.setText("看谱模式：整首一屏看完，可以点小节单独放大练习");
        } else if (selStart >= 0) {
            hintView.setText("练习区间：第 " + (selStart + 1) + (selStart == selEnd ? ""
                    : "–" + (selEnd + 1)) + " 小节 · 点「全曲」恢复");
        } else {
            hintView.setText("点任意小节可单独练习该小节，再点另一小节可选连续区间");
        }
    }

    private void selectBar(int barIndex) {
        if (selStart < 0) {
            selStart = selEnd = barIndex;
        } else if (selStart == selEnd) {
            if (barIndex == selStart) {
                selStart = selEnd = -1;
            } else {
                int a = Math.min(barIndex, selStart), b2 = Math.max(barIndex, selStart);
                selStart = a;
                selEnd = b2;
            }
        } else {
            selStart = selEnd = barIndex;
        }
        board.setSelection(selStart, selEnd);
        stopAll();
        java.util.Arrays.fill(doneNotes, false);
        board.setDone(doneNotes);
        board.setActiveNote(-1);
        nextNote = firstNoteInRange();
        updateProgress();
        updateHintForRange();
    }

    private void updateHintForRange() {
        if (selStart < 0) {
            hintView.setText("点任意小节可单独练习该小节，再点另一小节可选连续区间");
            return;
        }
        String range = selStart == selEnd
                ? "第 " + (selStart + 1) + " 小节"
                : "第 " + (selStart + 1) + "–" + (selEnd + 1) + " 小节";
        hintView.setText("练习区间：" + range + " · 再点另一小节扩展，点本小节取消");
    }

    private int firstNoteInRange() {
        if (selStart < 0) return 0;
        for (int i = 0; i < sheet.notes.size(); i++) {
            if (sheet.notes.get(i).barIndex >= selStart) return i;
        }
        return 0;
    }

    private int lastNoteInRange() {
        if (selStart < 0) return sheet.notes.size() - 1;
        int end = Math.max(selStart, selEnd);
        int last = sheet.notes.size() - 1;
        for (int i = sheet.notes.size() - 1; i >= 0; i--) {
            if (sheet.notes.get(i).barIndex <= end) return i;
        }
        return last;
    }

    private void updateProgress() {
        if (mode == MODE_SHEET) {
            progressView.setText("共 " + sheet.notes.size() + " 个音 · " + sheet.bars.size() + " 小节");
            return;
        }
        if (mode == MODE_WAIT || mode == MODE_RHYTHM) {
            int total = lastNoteInRange() - firstNoteInRange() + 1;
            int done = 0;
            for (int i = firstNoteInRange(); i <= lastNoteInRange() && i < doneNotes.length; i++) {
                if (doneNotes[i]) done++;
            }
            progressView.setText("进度 " + done + " / " + Math.max(0, total)
                    + " · 错 " + mistakes + " 次");
        } else {
            progressView.setText(bpm + " BPM · 音高 do→ti");
        }
    }

    // ================= 播放 =================

    private void togglePlay() {
        if (mode == MODE_SHEET) return;
        if (playing) {
            stopAll();
            playBtn.setText("▶ 播放");
            return;
        }
        startPlay();
    }

    private void startPlay() {
        if (mode == MODE_WAIT || mode == MODE_RHYTHM) {
            // 这两种模式由玩家按键推进，不自动弹
            playing = true;
            playBtn.setText("■ 停止");
            nextNote = firstNoteInRange();
            if (nextNote < doneNotes.length) {
                board.setActiveNote(nextNote);
                int bar = sheet.notes.get(nextNote).barIndex;
                scrollToBar(bar);
            }
            updateProgress();
            return;
        }

        // 试听：自动走谱，键位跟着亮，同时发声
        playing = true;
        playBtn.setText("■ 停止");
        startCursor();
    }

    private void startCursor() {
        final long t0 = SystemClock.uptimeMillis();
        final double msPerBeat = 60000.0 / Math.max(1, bpm);
        final int first = firstNoteInRange();
        final int last = lastNoteInRange();
        final double startBeat = selStart < 0 ? 0 : sheet.barStartBeat(selStart);
        final double endBeat = selStart < 0 ? sheet.totalBeats : sheet.barStartBeat(Math.max(selStart, selEnd) + 1);

        ui.post(new Runnable() {
            @Override public void run() {
                if (!playing || mode != MODE_PREVIEW) return;
                double beat = startBeat + (SystemClock.uptimeMillis() - t0) / msPerBeat;
                if (beat >= endBeat) {
                    if (loop) {
                        startCursor();
                        return;
                    }
                    playing = false;
                    playBtn.setText("▶ 播放");
                    board.setActiveNote(-1);
                    UiKit.toast(SheetViewActivity.this, "走完啦～");
                    return;
                }
                int idx = noteAt(beat);
                if (idx >= 0 && idx != board.activeNoteIndex()) {
                    board.setActiveNote(idx);
                    scrollToBar(sheet.notes.get(idx).barIndex);
                    UIKeyHint(idx);
                    Player.playTone(sheet.notes.get(idx).keyIndex);
                }
                progressView.setText(String.format("%.1f / %.0f 拍 · %s", beat, endBeat,
                        bpm + " BPM"));
                ui.postDelayed(this, 33);
            }
        });
    }

    private int noteAt(double beat) {
        int found = -1;
        int first = firstNoteInRange(), last = lastNoteInRange();
        for (int i = first; i <= last && i < sheet.notes.size(); i++) {
            SheetParser.Note n = sheet.notes.get(i);
            if (n.start <= beat + 1e-6 && beat < n.start + n.duration + 1e-6) found = i;
        }
        return found;
    }

    private void UIKeyHint(int noteIndex) {
        int key = sheet.notes.get(noteIndex).keyIndex;
        for (int i = 0; i < 7; i++) {
            if (i == key) {
                keyButtons[i].setBackground(circle(SheetBoard.noteColor(i)));
                keyButtons[i].setTextColor(Color.parseColor("#FF101722"));
            } else {
                keyButtons[i].setBackground(circle(UiKit.CARD));
                keyButtons[i].setTextColor(SheetBoard.noteColor(i));
            }
        }
    }

    private void scrollToBar(int barIndex) {
        if (boardScroll == null || board == null) return;
        int row = board.rowOfBar(barIndex);
        int y = board.topOfRow(row);
        boardScroll.smoothScrollTo(0, Math.max(0, y - UiKit.dp(this, 8)));
    }

    private void pressKey(int keyIndex) {
        Player.playTone(keyIndex);
        if (!playing) return;
        if (mode != MODE_WAIT && mode != MODE_RHYTHM) return;

        if (nextNote >= doneNotes.length) return;
        int expected = sheet.notes.get(nextNote).keyIndex;
        if (keyIndex == expected) {
            doneNotes[nextNote] = true;
            board.setDone(doneNotes);
            nextNote++;
            while (nextNote < doneNotes.length && sheet.notes.get(nextNote).barIndex > lastNoteInRangeBar()) {
                nextNote = doneNotes.length;
                break;
            }
            if (nextNote >= doneNotes.length || nextNote > lastNoteInRange()) {
                playing = false;
                playBtn.setText("▶ 播放");
                board.setActiveNote(-1);
                UiKit.toast(this, "弹完啦～");
                updateProgress();
                return;
            }
            board.setActiveNote(nextNote);
            scrollToBar(sheet.notes.get(nextNote).barIndex);
        } else {
            mistakes++;
        }
        updateProgress();
    }

    private int lastNoteInRangeBar() {
        return selStart < 0 ? Integer.MAX_VALUE : Math.max(selStart, selEnd);
    }

    private void stopAll() {
        playing = false;
        player.stop();
        ui.removeCallbacksAndMessages(null);
        // onCreate 失败或界面还没搭好时也会走到这里，不能假定按钮已经存在
        if (keyButtons == null) return;
        for (int i = 0; i < keyButtons.length; i++) {
            Button b = keyButtons[i];
            if (b == null) continue;
            b.setBackground(circle(UiKit.CARD));
            b.setTextColor(SheetBoard.noteColor(i));
        }
    }

    @Override
    protected void onDestroy() {
        stopAll();
        super.onDestroy();
    }
}
