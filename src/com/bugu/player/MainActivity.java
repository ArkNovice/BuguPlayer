package com.bugu.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 主页：曲库、导入、校准入口、演奏。 */
public class MainActivity extends Activity implements Player.Host {

    private LinearLayout list;
    private EditText search;
    private TextView status;
    private String keyword = "";
    private Song selected;
    private Button floatBtnRef;
    private Button loopBtn;
    private Button holdBtn;
    private int startBar = 0;
    private final Player player = new Player(this);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        buildUi();
        refresh();
        handleIncoming(getIntent());
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(UiKit.BG);
        LinearLayout root = UiKit.column(this);
        int pad = UiKit.dp(this, 16);
        root.setPadding(pad, pad, pad, UiKit.dp(this, 32));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.text(this, "布谷演奏器", 24, UiKit.TEXT));
        root.addView(UiKit.text(this, "从布谷琴谱导入 · 进游戏自动弹竖笛", 12, UiKit.SUBTLE));
        root.addView(UiKit.spacer(this, 12));

        status = UiKit.text(this, "", 12, UiKit.SUBTLE);
        root.addView(status);
        root.addView(UiKit.spacer(this, 10));

        // 第一排：校准 / 无障碍 / 悬浮窗
        LinearLayout r1 = UiKit.row(this);
        Button calBtn = UiKit.button(this, "① 校准键位", UiKit.ACCENT);
        Button accBtn = UiKit.button(this, "② 开无障碍", UiKit.ACCENT);
        final Button floatBtn = UiKit.button(this, "③ 悬浮窗", UiKit.ACCENT);
        floatBtnRef = floatBtn;
        r1.addView(calBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 44), 1f), 0, 0, UiKit.dp(this, 6), 0));
        r1.addView(accBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 44), 1f), UiKit.dp(this, 6), 0, UiKit.dp(this, 6), 0));
        r1.addView(floatBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 44), 1f), UiKit.dp(this, 6), 0, 0, 0));
        root.addView(r1);

        root.addView(UiKit.spacer(this, 12));

        // 导入
        LinearLayout r2 = UiKit.row(this);
        final Button importBtn = UiKit.button(this, "＋ 导入新谱面", UiKit.ACCENT2);
        Button onlineBtn = UiKit.button(this, "在线刷新曲库", UiKit.ACCENT2);
        r2.addView(importBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 46), 1.4f), 0, 0, UiKit.dp(this, 6), 0));
        r2.addView(onlineBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 46), 1f), UiKit.dp(this, 6), 0, 0, 0));
        root.addView(r2);
        root.addView(UiKit.spacer(this, 6));
        root.addView(UiKit.text(this,
                "导入：贴 song?id= 链接 / 贴 JSON / 直接手打谱面 A S D F J K L", 11, UiKit.SUBTLE));
        root.addView(UiKit.spacer(this, 12));

        search = UiKit.input(this, "搜索曲名", "", 1);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                keyword = e.toString().trim();
                refresh();
            }
        });
        root.addView(search);
        root.addView(UiKit.spacer(this, 12));

        // 选中的曲 + 演奏控制
        LinearLayout card = UiKit.column(this);
        int cp = UiKit.dp(this, 14);
        card.setPadding(cp, cp, cp, cp);
        card.setBackground(UiKit.round(UiKit.CARD, UiKit.dp(this, 14)));
        final TextView now = UiKit.text(this, "未选择曲目", 15, UiKit.TEXT);
        final TextView pos = UiKit.text(this, "", 12, UiKit.SUBTLE);
        card.addView(now);
        card.addView(pos);

        LinearLayout r3 = UiKit.row(this);
        Button prepBtn = UiKit.button(this, "去游戏 ▶", UiKit.ACCENT2);
        Button minusBar = UiKit.button(this, "⟨ 小节", UiKit.ACCENT);
        Button plusBar = UiKit.button(this, "+ 小节 ⟩", UiKit.ACCENT);
        r3.addView(minusBar, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 42), 1f), 0, UiKit.dp(this, 10), UiKit.dp(this, 6), 0));
        r3.addView(prepBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 42), 1.4f), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6), 0));
        r3.addView(plusBar, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 42), 1f), UiKit.dp(this, 6), UiKit.dp(this, 10), 0, 0));
        card.addView(r3);

        LinearLayout r4 = UiKit.row(this);
        final Button speedBtn = UiKit.button(this, "速度 1.0x", UiKit.ACCENT);
        loopBtn = UiKit.button(this, "循环 关", UiKit.ACCENT);
        holdBtn = UiKit.button(this, "长音 开", UiKit.ACCENT);
        r4.addView(speedBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 40), 1f), 0, UiKit.dp(this, 6), UiKit.dp(this, 6), 0));
        r4.addView(holdBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 40), 1f), UiKit.dp(this, 3), UiKit.dp(this, 9), UiKit.dp(this, 6), 0));
        r4.addView(loopBtn, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 40), 1f), UiKit.dp(this, 3), UiKit.dp(this, 6), 0, 0));
        card.addView(r4);

        holdBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean now = !player.isHoldEnabled();
                player.setHoldEnabled(now);
                SongStore.settings(MainActivity.this).edit()
                        .putBoolean("hold", now).apply();
                holdBtn.setText(now ? "长音 开" : "长音 关");
                FloatingService.notifySettingsChanged();
            }
        });

        root.addView(UiKit.text(this,
                "演奏在悬浮球里开始：点「去游戏」切回游戏，点开悬浮球后按 ▶ 演奏", 11, UiKit.SUBTLE));

        root.addView(card);
        root.addView(UiKit.spacer(this, 14));

        list = UiKit.column(this);
        root.addView(list);
        setContentView(scroll);

        calBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(MainActivity.this)) {
                    UiKit.toast(MainActivity.this, "校准要把层叠在游戏上，先允许悬浮窗");
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignored) {}
                    return;
                }
                if (!floatingRunning()) startFloating();
                // 服务刚起时 instance 还没建好，稍微等一下
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override public void run() {
                        FloatingService fs = FloatingService.get();
                        if (fs == null) {
                            UiKit.toast(MainActivity.this, "悬浮窗没起来，检查悬浮窗权限");
                            return;
                        }
                        fs.startCalibration();
                        moveTaskToBack(true);
                    }
                }, 400);
            }
        });
        accBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openAccessibility();
            }
        });
        floatBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (floatingRunning()) {
                    FloatingService fs = FloatingService.get();
                    if (fs != null) fs.shutDown();
                    floatBtn.setText("③ 悬浮窗");
                    UiKit.toast(MainActivity.this, "悬浮窗已关闭");
                } else {
                    requestOverlay();
                }
            }
        });
        importBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivityForResult(new Intent(MainActivity.this, ImportActivity.class), 7000);
            }
        });
        onlineBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refreshOnline(); }
        });

        minusBar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (selected == null) return;
                startBar = Math.max(0, startBar - 1);
                pos.setText("从第 " + (startBar + 1) + " 小节开始");
                SongStore.settings(MainActivity.this).edit().putInt("last_bar", startBar).apply();
            }
        });
        plusBar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (selected == null) return;
                int max = SheetParser.parse(selected.sheet).barCount;
                startBar = Math.min(Math.max(0, max - 1), startBar + 1);
                pos.setText("从第 " + (startBar + 1) + " 小节开始");
                SongStore.settings(MainActivity.this).edit().putInt("last_bar", startBar).apply();
            }
        });
        prepBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (selected == null) {
                    UiKit.toast(MainActivity.this, "先选一首曲子");
                    return;
                }
                gotoGame();
            }
        });
        speedBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                double[] speeds = {0.5, 0.75, 1.0, 1.25, 1.5};
                double cur = player.getSpeed();
                int idx = 0;
                for (int i = 0; i < speeds.length; i++) if (Math.abs(speeds[i] - cur) < 0.01) idx = i;
                idx = (idx + 1) % speeds.length;
                player.setSpeed(speeds[idx]);
                SongStore.settings(MainActivity.this).edit().putString("speed", String.valueOf(speeds[idx])).apply();
                speedBtn.setText("速度 " + speeds[idx] + "x");
            }
        });
        loopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                player.setLooping(!player.isLooping());
                loopBtn.setText(player.isLooping() ? "循环 开" : "循环 关");
                SongStore.settings(MainActivity.this).edit()
                        .putBoolean("loop", player.isLooping()).apply();
                FloatingService.notifySettingsChanged();
            }
        });

        // 恢复设置
        refreshPlaybackToggles();
        String sp = SongStore.settings(this).getString("speed", "1.0");
        try { player.setSpeed(Double.parseDouble(sp)); } catch (Exception ignored) {}
        speedBtn.setText("速度 " + sp + "x");
        String lastId = SongStore.settings(this).getString("last_song", null);
        if (lastId != null) {
            Song s = SongStore.find(this, lastId);
            if (s != null) selectSong(s, now, pos);
        }
        this.nowLabel = now;
        this.posLabel = pos;
    }

    private void refreshPlaybackToggles() {
        android.content.SharedPreferences settings = SongStore.settings(this);
        player.setLooping(settings.getBoolean("loop", false));
        player.setHoldEnabled(settings.getBoolean("hold", true));
        loopBtn.setText(player.isLooping() ? "循环 开" : "循环 关");
        holdBtn.setText(player.isHoldEnabled() ? "长音 开" : "长音 关");
    }

    private TextView nowLabel;
    private TextView posLabel;

    private void selectSong(Song s, TextView now, TextView pos) {
        selected = s;
        startBar = 0;
        now.setText(s.title);
        pos.setText("bpm " + s.bpm + " · " + SheetParser.parse(s.sheet).notes.size() + " 个音 · 从第 " + (startBar + 1) + " 小节开始");
        SongStore.settings(this).edit()
                .putString("last_song", s.id)
                .putInt("last_bar", startBar)
                .apply();
        // 悬浮窗如果开着，立刻刷新曲名
        FloatingService.notifySongChanged();
    }

    /** 演奏统一在悬浮窗上开始。App 只负责：存好当前曲目和起始小节、把悬浮窗叫起来、切回游戏。 */
    private void gotoGame() {
        if (!AutoPlayerService.connected()) {
            UiKit.toast(this, "还没开无障碍服务，点「② 开无障碍」");
            return;
        }
        Calibration cal = Calibration.load(this);
        if (!cal.exists) {
            UiKit.toast(this, "先校准 7 个键位（点「① 校准键位」）");
            return;
        }
        SongStore.settings(this).edit()
                .putInt("last_bar", startBar)
                .putString("last_song", selected.id)
                .apply();
        if (!floatingRunning()) startFloating();
        // 服务刚起/面板已开时都通知一下，让悬浮窗上的曲名立刻同步
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                FloatingService.notifySongChanged();
            }
        }, 300);
        UiKit.toast(this, "已就绪，点悬浮球上的「▶ 演奏」开始");
        moveTaskToBack(true);
    }

    private boolean floatingRunning() {
        return FloatingService.get() != null;
    }

    private void startFloating() {
        Intent i = new Intent(this, FloatingService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i);
        else startService(i);
    }

    private void openAccessibility() {
        try {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            UiKit.toast(this, "找到「布谷演奏器」并打开");
        } catch (Exception e) {
            UiKit.toast(this, "打不开无障碍设置，请手动到 系统设置 → 无障碍");
        }
    }

    private void requestOverlay() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            } catch (Exception ignored) {}
        }
        startFloating();
        UiKit.toast(this, "悬浮球已开启");
    }

    private void refresh() {
        if (list == null) return;
        list.removeAllViews();
        List<Song> all = SongStore.all(this);
        int shown = 0;
        LinearLayout builtinBox = UiKit.column(this);
        LinearLayout importedBox = UiKit.column(this);
        String hiddenPrefix = "hidden_";
        int hidden = 0;
        for (Song s : all) {
            if (SongStore.isBuiltin(this, s.id)
                    && SongStore.settings(this).contains(hiddenPrefix + s.id)) {
                hidden++;
                continue;
            }
            if (!keyword.isEmpty()) {
                String hay = (s.title + " " + (s.subtitle == null ? "" : s.subtitle)).toLowerCase();
                if (!hay.contains(keyword.toLowerCase())) continue;
            }
            shown++;
            View row = songRow(s);
            if (SongStore.isBuiltin(this, s.id)) builtinBox.addView(row);
            else importedBox.addView(row);
        }
        if (builtinBox.getChildCount() > 0) {
            list.addView(sectionTitle("内置曲库 · " + builtinBox.getChildCount() + " 首"));
            list.addView(builtinBox);
        }
        if (importedBox.getChildCount() > 0) {
            list.addView(sectionTitle("我导入的 · " + importedBox.getChildCount() + " 首"));
            list.addView(importedBox);
        }
        if (hidden > 0) {
            Button restore = UiKit.button(this, "恢复隐藏曲目（" + hidden + " 首）", UiKit.ACCENT);
            restore.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    android.content.SharedPreferences.Editor editor = SongStore.settings(MainActivity.this).edit();
                    for (Song song : SongStore.builtin(MainActivity.this)) editor.remove(hiddenPrefix + song.id);
                    editor.apply();
                    refresh();
                }
            });
            list.addView(restore);
        }
        if (shown == 0) {
            list.addView(UiKit.text(this, "没有匹配的曲子", 14, UiKit.SUBTLE));
        }
        updateStatus();
    }

    private TextView sectionTitle(String s) {
        TextView t = UiKit.text(this, s, 13, UiKit.SUBTLE);
        t.setPadding(0, UiKit.dp(this, 6), 0, UiKit.dp(this, 6));
        return t;
    }

    private View songRow(final Song s) {
        LinearLayout row = UiKit.column(this);
        int p = UiKit.dp(this, 12);
        row.setPadding(p, p, p, p);
        row.setBackground(UiKit.round(UiKit.CARD, UiKit.dp(this, 12)));
        LinearLayout.LayoutParams lp = UiKit.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, UiKit.dp(this, 8));
        row.setLayoutParams(lp);

        TextView titleView = UiKit.text(this, s.title, 15, UiKit.TEXT);
        titleView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSheet(s); }
        });
        row.addView(titleView);
        String meta = s.metaLine();
        if (!meta.isEmpty()) row.addView(UiKit.text(this, meta, 11, UiKit.SUBTLE));
        row.addView(UiKit.text(this, "bpm " + s.bpm + " · "
                + SheetParser.parse(s.sheet).notes.size() + " 个音", 11, UiKit.SUBTLE));

        LinearLayout btns = UiKit.row(this);
        Button use = UiKit.button(this, "选用", UiKit.ACCENT);
        btns.addView(use, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 36), 1f), 0, UiKit.dp(this, 8), UiKit.dp(this, 6), 0));

        Button view = UiKit.button(this, "看谱", Color.parseColor("#FFB8C6DA"));
        btns.addView(view, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 36), 1f), UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 6), 0));

        if (SongStore.isBuiltin(this, s.id)) {
            Button del = UiKit.button(this, "隐藏", Color.parseColor("#FFE08A8A"));
            btns.addView(del, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 36), 1f), UiKit.dp(this, 6), UiKit.dp(this, 8), 0, 0));
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    SongStore.settings(MainActivity.this).edit().putString("hidden_" + s.id, "1").apply();
                    refresh();
                }
            });
        } else {
            Button del = UiKit.button(this, "删除", Color.parseColor("#FFE08A8A"));
            btns.addView(del, UiKit.margins(UiKit.lp(0, UiKit.dp(this, 36), 1f), UiKit.dp(this, 6), UiKit.dp(this, 8), 0, 0));
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    SongStore.delete(MainActivity.this, s.id);
                    if (selected != null && selected.id.equals(s.id)) selected = null;
                    String lastId = SongStore.settings(MainActivity.this).getString("last_song", null);
                    if (s.id.equals(lastId)) {
                        SongStore.settings(MainActivity.this).edit().remove("last_song").apply();
                    }
                    FloatingService.notifySongChanged();
                    refresh();
                }
            });
        }
        row.addView(btns);

        use.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (nowLabel != null && posLabel != null) selectSong(s, nowLabel, posLabel);
                UiKit.toast(MainActivity.this, "已选用《" + s.title + "》");
            }
        });
        view.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showSheet(s);
            }
        });
        return row;
    }

    private void showSheet(Song s) {
        Intent i = new Intent(this, SheetViewActivity.class);
        i.putExtra(SheetViewActivity.EXTRA_ID, s.id);
        startActivity(i);
    }

    private void refreshOnline() {
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("正在刷新在线曲库…")
                .setMessage("从布谷琴谱抓取最新曲谱，请稍候")
                .setCancelable(false)
                .show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final OnlineLibrary.Result r = OnlineLibrary.fetch();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        dlg.dismiss();
                        int added = 0;
                        for (Song s : r.songs) {
                            if (SongStore.find(MainActivity.this, s.id) == null) {
                                s.id = s.id.isEmpty() ? SongStore.newId(MainActivity.this) : s.id;
                                SongStore.upsert(MainActivity.this, s);
                                added++;
                            }
                        }
                        refresh();
                        String msg;
                        if (r.ok()) {
                            msg = "在线曲库 " + r.songs.size() + " 首，新增 " + added + " 首";
                        } else {
                            msg = "刷新失败：" + r.error;
                        }
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("在线曲库")
                                .setMessage(msg + "\n\n" + join(r.log))
                                .setPositiveButton("好", null)
                                .show();
                    }
                });
            }
        }).start();
    }

    private String join(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String s : lines) sb.append(s).append('\n');
        return sb.toString();
    }

    private void updateStatus() {
        StringBuilder sb = new StringBuilder();
        sb.append(AutoPlayerService.connected() ? "无障碍 ✓" : "无障碍 ✗");
        Calibration cal = Calibration.load(this);
        DisplayMetrics dm = Calibration.realMetrics(this);
        if (!cal.exists) sb.append("   校准 ✗");
        else if (cal.sizeMatches(dm)) sb.append("   校准 ✓");
        else if (cal.toScreen(dm, new int[7], new int[7])) sb.append("   校准 ⇄(会自动缩放)");
        else sb.append("   校准 ⇄(请在游戏界面确认)");
        sb.append("   悬浮窗 ").append(floatingRunning() ? "开" : "关");
        sb.append("   ").append(dm.widthPixels).append('x').append(dm.heightPixels);
        status.setText(sb.toString());
        if (floatBtnRef != null) {
            floatBtnRef.setText(floatingRunning() ? "③ 关闭悬浮窗" : "③ 悬浮窗");
        }
    }

    /** 从别的 App 分享/打开链接进来：把内容丢到导入页。 */
    private void handleIncoming(Intent it) {
        if (it == null) return;
        String text = null;
        String action = it.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            text = it.getStringExtra(Intent.EXTRA_TEXT);
        } else if (Intent.ACTION_VIEW.equals(action) && it.getData() != null) {
            text = it.getData().toString();
        }
        if (text == null || text.trim().isEmpty()) return;
        Intent i = new Intent(this, ImportActivity.class);
        i.putExtra(ImportActivity.EXTRA_TEXT, text);
        startActivityForResult(i, 7000);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncoming(intent);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 7000) {
            refresh();
            String lastId = SongStore.settings(this).getString("last_song", null);
            Song s = SongStore.find(this, lastId);
            if (s != null && nowLabel != null) selectSong(s, nowLabel, posLabel);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPlaybackToggles();
        updateStatus();
        if (nowLabel != null) {
            Song s = SongStore.find(this, SongStore.settings(this).getString("last_song", null));
            if (s != null && selected == null) selectSong(s, nowLabel, posLabel);
        }
    }

    @Override
    public android.accessibilityservice.AccessibilityService service() {
        return AutoPlayerService.get();
    }

    @Override
    protected void onDestroy() {
        player.stop();
        super.onDestroy();
    }
}
