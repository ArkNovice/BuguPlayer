package com.bugu.player;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 悬浮窗：演奏的唯一入口。
 * 悬浮球可拖动，点开是控制面板；面板永远贴着悬浮球，球动面板跟着动。
 */
public class FloatingService extends Service implements Player.Host {

    public static final String ACTION_START = "com.bugu.player.FLOATING_START";

    private static FloatingService instance;

    private WindowManager wm;
    private View ball;
    private WindowManager.LayoutParams ballParams;
    private View panel;
    private WindowManager.LayoutParams panelParams;
    private Player player;

    private TextView songLabel;
    private TextView tipLabel;
    private Button playBtn;
    private Button loopBtn;
    private Button holdBtn;

    private boolean playing;

    public static FloatingService get() {
        return instance;
    }

    public static boolean running() {
        return instance != null;
    }

    /** App 里换了曲子就调这个，悬浮窗立刻更新。 */
    public static void notifySongChanged() {
        if (instance != null) instance.refreshSong();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        player = new Player(this);
        player.setListener(new Player.Listener() {
            @Override public void onTick(int idx, int total, Player.SongParserView v) {
                if (tipLabel != null) tipLabel.setText("♪ " + idx + "/" + total);
            }
            @Override public void onFinished() {
                playing = false;
                paused = false;
                setPlayingUi(false);
                UiKit.toast(FloatingService.this, "演奏完成");
            }
            @Override public void onStopped() {
                playing = false;
                paused = false;
                setPlayingUi(false);
            }
        });
        syncPlaybackSettings();
        startForegroundInternal();
        showBall();
    }

    private void startForegroundInternal() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel("bugu", "演奏控制", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, "bugu")
                : new Notification.Builder(this);
        b.setContentTitle("布谷演奏器").setContentText("点悬浮球开始演奏")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setOngoing(true).setContentIntent(pi);
        startForeground(1001, b.build());
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    // ---------------- 悬浮球 ----------------

    private void showBall() {
        if (ball != null) return;
        LinearLayout box = new LinearLayout(this);
        box.setBackground(UiKit.round(UiKit.ACCENT, UiKit.dp(this, 26)));
        box.setGravity(Gravity.CENTER);
        TextView t = UiKit.text(this, "♪", 20, Color.parseColor("#FF101722"));
        box.addView(t);

        int size = UiKit.dp(this, 52);
        ballParams = new WindowManager.LayoutParams(
                size, size, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        ballParams.gravity = Gravity.TOP | Gravity.START;
        // 默认停在右侧中间偏上，不挡游戏按钮
        DisplayMetrics dm = getResources().getDisplayMetrics();
        ballParams.x = Math.max(0, dm.widthPixels - size - UiKit.dp(this, 8));
        ballParams.y = Math.max(0, dm.heightPixels / 3);

        box.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;
            long downTime;
            boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = ballParams.x;
                        startY = ballParams.y;
                        downTime = System.currentTimeMillis();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = (int) (e.getRawX() - downX);
                        int dy = (int) (e.getRawY() - downY);
                        if (Math.abs(dx) > 8 || Math.abs(dy) > 8) moved = true;
                        if (moved) {
                            ballParams.x = startX + dx;
                            ballParams.y = startY + dy;
                            try { wm.updateViewLayout(ball, ballParams); } catch (Exception ignored) {}
                            // 面板跟着球走
                            movePanelWithBall();
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            long held = System.currentTimeMillis() - downTime;
                            if (held >= 700) {
                                shutDown();
                            } else if (held < 400) {
                                togglePanel();
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        ball = box;
        try {
            wm.addView(ball, ballParams);
        } catch (Exception e) {
            UiKit.toast(this, "悬浮窗没权限，请到设置里允许");
        }
    }

    /** 把面板挪到悬浮球旁边（球移动时跟随）。 */
    private void movePanelWithBall() {
        if (panel == null || panelParams == null) return;
        int[] pos = panelPosition();
        panelParams.x = pos[0];
        panelParams.y = pos[1];
        try { wm.updateViewLayout(panel, panelParams); } catch (Exception ignored) {}
    }

    /** 面板放在球的左边；左边放不下就放右边；都放不下就贴边。 */
    private int[] panelPosition() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int panelW = UiKit.dp(this, 206);
        int gap = UiKit.dp(this, 8);
        int x;
        if (ballParams.x - panelW - gap >= 0) {
            x = ballParams.x - panelW - gap;
        } else {
            x = ballParams.x + ballParams.width + gap;
            if (x + panelW > dm.widthPixels) x = Math.max(0, dm.widthPixels - panelW - gap);
        }
        int y = ballParams.y;
        if (y < 0) y = 0;
        // 面板比球高得多，别让底部跑出屏幕
        int estH = UiKit.dp(this, 210);
        if (panel != null && panel.getHeight() > 0) estH = panel.getHeight();
        if (y + estH > dm.heightPixels) {
            y = Math.max(0, dm.heightPixels - estH - gap);
        }
        return new int[]{x, y};
    }

    // ---------------- 面板 ----------------

    private void togglePanel() {
        if (panel != null) {
            removePanel();
            return;
        }
        buildPanel();
    }

    private void buildPanel() {
        LinearLayout box = UiKit.column(this);
        box.setBackground(UiKit.round(Color.parseColor("#F21B2233"), UiKit.dp(this, 14)));
        int pad = UiKit.dp(this, 10);
        box.setPadding(pad, pad, pad, pad);

        // 第 1 行：标题 + 关闭
        LinearLayout head = UiKit.row(this);
        TextView title = UiKit.text(this, "布谷演奏器", 12, UiKit.ACCENT);
        head.addView(title, UiKit.lp(0, WindowManager.LayoutParams.WRAP_CONTENT, 1f));
        Button x = UiKit.button(this, "✕", Color.parseColor("#FFE08A8A"));
        head.addView(x, UiKit.lp(UiKit.dp(this, 34), UiKit.dp(this, 26)));
        x.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { removePanel(); }
        });
        box.addView(head);

        // 第 2 行：曲名（bpm 跟在后面）
        LinearLayout songRow = UiKit.row(this);
        songLabel = UiKit.text(this, "", 14, UiKit.TEXT);
        songLabel.setSingleLine(true);
        songLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tipLabel = UiKit.text(this, "", 11, UiKit.SUBTLE);
        tipLabel.setSingleLine(true);
        songRow.addView(songLabel, UiKit.lp(0, WindowManager.LayoutParams.WRAP_CONTENT, 1f));
        songRow.addView(tipLabel, UiKit.lp(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT));
        box.addView(songRow);

        // 第 3 行：上一曲 / 速度- / 速度+ / 下一曲（一排四格，最省高度）
        LinearLayout rNav = UiKit.row(this);
        Button prevBtn = UiKit.button(this, "⏮", Color.parseColor("#FFB8C6DA"));
        Button slowBtn = UiKit.button(this, "−", Color.parseColor("#FFB8C6DA"));
        Button fastBtn = UiKit.button(this, "+", Color.parseColor("#FFB8C6DA"));
        Button nextBtn = UiKit.button(this, "⏭", Color.parseColor("#FFB8C6DA"));
        int navH = UiKit.dp(this, 34);
        LinearLayout.LayoutParams np1 = UiKit.lp(0, navH, 1f);
        np1.setMargins(0, UiKit.dp(this, 6), UiKit.dp(this, 4), 0);
        LinearLayout.LayoutParams np2 = UiKit.lp(0, navH, 1f);
        np2.setMargins(UiKit.dp(this, 4), UiKit.dp(this, 6), UiKit.dp(this, 4), 0);
        LinearLayout.LayoutParams np3 = UiKit.lp(0, navH, 1f);
        np3.setMargins(UiKit.dp(this, 4), UiKit.dp(this, 6), UiKit.dp(this, 4), 0);
        LinearLayout.LayoutParams np4 = UiKit.lp(0, navH, 1f);
        np4.setMargins(UiKit.dp(this, 4), UiKit.dp(this, 6), 0, 0);
        rNav.addView(prevBtn, np1);
        rNav.addView(slowBtn, np2);
        rNav.addView(fastBtn, np3);
        rNav.addView(nextBtn, np4);
        box.addView(rNav);

        // 第 4 行：演奏 / 停止
        LinearLayout r1 = UiKit.row(this);
        playBtn = UiKit.button(this, "▶ 演奏", UiKit.ACCENT2);
        Button stopBtn = UiKit.button(this, "■", UiKit.ACCENT);
        LinearLayout.LayoutParams p1 = UiKit.lp(0, UiKit.dp(this, 42), 1f);
        p1.setMargins(0, UiKit.dp(this, 6), UiKit.dp(this, 4), 0);
        LinearLayout.LayoutParams p2 = UiKit.lp(0, UiKit.dp(this, 42), 0.4f);
        p2.setMargins(UiKit.dp(this, 4), UiKit.dp(this, 6), 0, 0);
        r1.addView(playBtn, p1);
        r1.addView(stopBtn, p2);
        box.addView(r1);

        // 第 5 行：循环 / 长音 / 校准（三格）
        LinearLayout r2 = UiKit.row(this);
        loopBtn = UiKit.buttonCompact(this, "循环", UiKit.ACCENT);
        holdBtn = UiKit.buttonCompact(this, "长音" + (player.isHoldEnabled() ? "开" : "关"), Color.parseColor("#FFB8C6DA"));
        Button calBtn = UiKit.buttonCompact(this, "校准", Color.parseColor("#FFB8C6DA"));
        int row2H = UiKit.dp(this, 32);
        LinearLayout.LayoutParams q1 = UiKit.lp(0, row2H, 1f);
        q1.setMargins(0, UiKit.dp(this, 6), UiKit.dp(this, 4), 0);
        LinearLayout.LayoutParams q2 = UiKit.lp(0, row2H, 1f);
        q2.setMargins(UiKit.dp(this, 4), UiKit.dp(this, 6), UiKit.dp(this, 4), 0);
        LinearLayout.LayoutParams q3 = UiKit.lp(0, row2H, 1f);
        q3.setMargins(UiKit.dp(this, 4), UiKit.dp(this, 6), 0, 0);
        r2.addView(loopBtn, q1);
        r2.addView(holdBtn, q2);
        r2.addView(calBtn, q3);
        box.addView(r2);

        holdBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean now = !player.isHoldEnabled();
                player.setHoldEnabled(now);
                SongStore.settings(FloatingService.this).edit().putBoolean("hold", now).apply();
                holdBtn.setText("长音" + (now ? "开" : "关"));
                UiKit.toast(FloatingService.this, now ? "长音：按谱面时值按住" : "长音：全部改短点");
            }
        });
        prevBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchSong(-1); }
        });
        nextBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchSong(1); }
        });
        slowBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { nudgeSpeed(-1); }
        });
        fastBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { nudgeSpeed(1); }
        });
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onPlayClicked(); }
        });
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopPlaying(); }
        });
        loopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                player.setLooping(!player.isLooping());
                SongStore.settings(FloatingService.this).edit()
                        .putBoolean("loop", player.isLooping()).apply();
                loopBtn.setText(player.isLooping() ? "循环 开" : "循环");
            }
        });
        calBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                removePanel();
                startCalibration();
            }
        });

        int[] pos = panelPosition();
        panelParams = new WindowManager.LayoutParams(
                UiKit.dp(this, 206), WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.START;
        panelParams.x = pos[0];
        panelParams.y = pos[1];

        panel = box;
        try {
            wm.addView(panel, panelParams);
        } catch (Exception ignored) {
            panel = null;
        }
        refreshSong();
        if (paused) {
            playBtn.setText("▶ 继续");
            tipLabel.setText("已暂停");
        } else {
            setPlayingUi(playing);
        }
        if (loopBtn != null) loopBtn.setText(player.isLooping() ? "循环 开" : "循环");
        if (holdBtn != null) holdBtn.setText("长音" + (player.isHoldEnabled() ? "开" : "关"));
    }

    /** 主页更新设置后，同步到实际演奏的实例。 */
    public static void notifySettingsChanged() {
        if (instance != null) instance.syncPlaybackSettings();
    }

    private void syncPlaybackSettings() {
        android.content.SharedPreferences settings = SongStore.settings(this);
        player.setLooping(settings.getBoolean("loop", false));
        player.setHoldEnabled(settings.getBoolean("hold", true));
        if (loopBtn != null) loopBtn.setText(player.isLooping() ? "循环 开" : "循环");
        if (holdBtn != null) holdBtn.setText(player.isHoldEnabled() ? "长音开" : "长音关");
    }

    /** 从设置里读当前选的曲子，刷新面板文案。 */
    public void refreshSong() {
        if (songLabel == null) return;
        Song s = currentSong();
        if (s == null) {
            songLabel.setText("未选择曲目");
            if (tipLabel != null) tipLabel.setText("在 App 里选一首曲子");
            if (playBtn != null) playBtn.setEnabled(false);
            return;
        }
        if (playBtn != null) playBtn.setEnabled(true);
        int notes = 0;
        try { notes = SheetParser.parse(s.sheet).notes.size(); } catch (Exception ignored) {}
        songLabel.setText(s.title);
        if (tipLabel != null && !playing) {
            tipLabel.setText("bpm " + s.bpm + " · " + notes + " 个音");
        }
    }

    /** 在悬浮窗上直接切上一曲/下一曲，演奏中的话立刻换曲重弹。 */
    private void switchSong(int dir) {
        java.util.List<Song> all = SongStore.all(this);
        if (all.isEmpty()) {
            UiKit.toast(this, "曲库是空的");
            return;
        }
        Song cur = currentSong();
        int idx = 0;
        if (cur != null) {
            for (int i = 0; i < all.size(); i++) {
                if (all.get(i).id.equals(cur.id)) { idx = i; break; }
            }
        } else if (dir > 0) {
            idx = -1;
        }
        int n = all.size();
        int next = ((idx + dir) % n + n) % n;
        Song s = all.get(next);

        boolean wasPlaying = player.isPlaying() || playing;
        if (paused) stopPlaying();
        SongStore.settings(this).edit()
                .putString("last_song", s.id)
                .putInt("last_bar", 0)
                .apply();
        refreshSong();
        UiKit.toast(this, (dir > 0 ? "下一曲：" : "上一曲：") + s.title);
        if (wasPlaying) {
            player.stop();
            play(s, 0);
        }
    }

    /** 速度档位微调，和 App 里用同一套档位。 */
    private void nudgeSpeed(int dir) {
        double[] speeds = {0.5, 0.75, 1.0, 1.25, 1.5};
        double cur = loadSpeed();
        int idx = 0;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - cur) < 0.01) { idx = i; break; }
        }
        idx = Math.max(0, Math.min(speeds.length - 1, idx + dir));
        double v = speeds[idx];
        SongStore.settings(this).edit().putString("speed", String.valueOf(v)).apply();
        player.setSpeed(v);
        if (tipLabel != null) tipLabel.setText("速度 " + v + "x" + (player.isPlaying() ? " · 演奏中" : ""));
        UiKit.toast(this, "速度 " + v + "x");
    }

    private Song currentSong() {
        String id = SongStore.settings(this).getString("last_song", null);
        return SongStore.find(this, id);
    }

    private void setPlayingUi(boolean on) {
        playing = on;
        if (!on) paused = false;
        if (playBtn != null) playBtn.setText(on ? "❚❚ 暂停" : "▶ 演奏");
        if (tipLabel != null && !on) {
            Song s = currentSong();
            if (s != null && s.title.equals(songLabel == null ? "" : songLabel.getText().toString())) {
                int notes = 0;
                try { notes = SheetParser.parse(s.sheet).notes.size(); } catch (Exception ignored) {}
                tipLabel.setText("bpm " + s.bpm + " · " + notes + " 个音");
            }
        }
    }

    private boolean paused;

    private void onPlayClicked() {
        if (playing) {
            player.pause();
            playing = false;
            paused = true;
            if (playBtn != null) playBtn.setText("▶ 继续");
            if (tipLabel != null) tipLabel.setText("已暂停");
            return;
        }
        // 暂停中按继续：从停下的地方接着弹
        if (paused) {
            paused = false;
            playing = true;
            player.resume();
            setPlayingUi(true);
            removePanel();
            return;
        }
        if (player.isPlaying()) return;
        Song song = currentSong();
        if (song == null) {
            UiKit.toast(this, "先在 App 里选一首曲子");
            return;
        }
        play(song, SongStore.settings(this).getInt("last_bar", 0));
    }

    private void stopPlaying() {
        player.stop();
        playing = false;
        paused = false;
        setPlayingUi(false);
        if (tipLabel != null) tipLabel.setText("已停止");
    }

    public void play(Song song, int startBar) {
        paused = false;
        SheetParser.Result sheet;
        try {
            sheet = SheetParser.parse(song.sheet);
        } catch (Exception e) {
            if (tipLabel != null) tipLabel.setText("谱面有误：" + e.getMessage());
            return;
        }
        if (!AutoPlayerService.connected()) {
            UiKit.toast(this, "无障碍服务没开，去 App 里点「② 开无障碍」");
            if (tipLabel != null) tipLabel.setText("无障碍未开启");
            return;
        }
        Calibration cal = Calibration.load(this);
        int[] x = new int[7];
        int[] y = new int[7];
        if (!cal.toScreen(this, x, y)) {
            UiKit.toast(this, "请先校准键位");
            if (tipLabel != null) tipLabel.setText("还没校准，点下面的「校准键位」");
            return;
        }
        player.setSpeed(loadSpeed());
        player.setCoords(x, y);
        int total = player.prepare(sheet, song.bpm, startBar);

        if (total == 0) {
            UiKit.toast(this, "从这个小节开始没有可演奏的音符");
            return;
        }
        player.start();
        playing = true;
        setPlayingUi(true);
        if (tipLabel != null) tipLabel.setText("演奏中 · " + total + " 个音");
        // 演奏一开始就把面板收掉，屏幕上只留悬浮球
        removePanel();
    }

    private double loadSpeed() {
        try {
            return Double.parseDouble(SongStore.settings(this).getString("speed", "1.0"));
        } catch (Exception e) {
            return 1.0;
        }
    }

    // ---------------- 校准 ----------------

    private CalibrationOverlay calOverlay;

    public void startCalibration() {
        try {
            if (calOverlay != null) return;
            calOverlay = new CalibrationOverlay(this, new CalibrationOverlay.Callback() {
                @Override public void onDone(int[] xs, int[] ys, int screenW, int screenH) {
                    Calibration cal = new Calibration();
                    System.arraycopy(xs, 0, cal.x, 0, 7);
                    System.arraycopy(ys, 0, cal.y, 0, 7);
                    cal.screenW = screenW;
                    cal.screenH = screenH;
                    // 重新校准后旧偏移作废（新点就是对的）
                    cal.offsetX = 0;
                    cal.offsetY = 0;
                    cal.save(FloatingService.this);
                    UiKit.toast(FloatingService.this, "校准完成，7 个键位已保存");
                    closeCalibration();
                }

                @Override public void onCancel() {
                    closeCalibration();
                    UiKit.toast(FloatingService.this, "已取消校准");
                }

                @Override public void onStep(int step) {
                    if (step >= 7) UiKit.toast(FloatingService.this, "7 个键已记录");
                }
            });
            calOverlay.show();
        } catch (Exception e) {
            closeCalibration();
            UiKit.toast(this, "开不了校准层：" + e.getMessage());
        }
    }

    private void closeCalibration() {
        if (calOverlay != null) {
            try { calOverlay.hide(); } catch (Exception ignored) {}
            calOverlay = null;
        }
    }

    // ---------------- 收尾 ----------------

    public void shutDown() {
        try { player.stop(); } catch (Exception ignored) {}
        closeCalibration();
        removePanel();
        if (ball != null) {
            try { wm.removeView(ball); } catch (Exception ignored) {}
            ball = null;
        }
        try { stopForeground(true); } catch (Exception ignored) {}
        stopSelf();
        UiKit.toast(this, "悬浮窗已关闭（可在 App 里重新打开）");
    }

    private void removePanel() {
        if (panel != null) {
            try { wm.removeView(panel); } catch (Exception ignored) {}
            panel = null;
            songLabel = null;
            tipLabel = null;
            playBtn = null;
            loopBtn = null;
            holdBtn = null;
        }
    }

    @Override
    public android.accessibilityservice.AccessibilityService service() {
        return AutoPlayerService.get();
    }

    @Override
    public void onDestroy() {
        instance = null;
        try { player.stop(); } catch (Exception ignored) {}
        closeCalibration();
        removePanel();
        if (ball != null) {
            try { wm.removeView(ball); } catch (Exception ignored) {}
            ball = null;
        }
        super.onDestroy();
    }
}
