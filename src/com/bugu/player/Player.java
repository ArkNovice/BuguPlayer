package com.bugu.player;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 演奏引擎：把谱面排成时间轴，按时用无障碍手势点击屏幕上的 7 个音键。
 * 所有坐标都是「校准时的屏幕像素」，由 Calibration 负责换算。
 */
public final class Player {

    private static final String TAG = "BuguPlayer";

    public interface Listener {
        void onTick(int noteIndex, int total, SongParserView view);

        void onFinished();

        void onStopped();
    }

    /** 给界面用的只读快照。 */
    public static final class SongParserView {
        public String title = "";
        public int noteIndex;
        public int total;
        public int barIndex;
        public int barCount;
    }

    /**
     * 程序每次真的往游戏里按下某个键时回调，用于屏幕上的按键高亮。
     * 只在「程序按键」时触发，玩家自己手指点屏幕不会触发。
     */
    /** 全局钩子：不论演奏来自悬浮窗还是看谱界面，都会点亮按键覆盖。 */
    public interface Host {
        /** 返回当前可用于发送手势的服务；null 表示无障碍未就绪。 */
        AccessibilityService service();
    }

    private final Host host;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private List<NoteEvent> events = new ArrayList<NoteEvent>();
    private int cursor;
    private long startUptime;
    private double startOffsetMs;
    private boolean playing;
    private long playbackGeneration;
    private boolean looping;
    private double speed = 1.0;
    private double msPerBeat = 500;
    private int tapDownMs = 40;
    private int[] coordsX = new int[7];
    private int[] coordsY = new int[7];
    private boolean hasCoords;

    public int dispatched;
    public int cancelled;
    public String lastError;

    private Listener listener;
    public static final class NoteEvent {
        public double timeMs;
        public int keyIndex;
        public int barIndex;
        public double durationBeats;
    }

    public Player(Host host) {
        this.host = host;
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public void setSpeed(double s) {
        speed = Math.max(0.25, Math.min(3.0, s));
    }

    public double getSpeed() {
        return speed;
    }

    public void setLooping(boolean b) {
        looping = b;
    }

    public boolean isLooping() {
        return looping;
    }

    public void setTapDownMs(int ms) {
        tapDownMs = Math.max(10, Math.min(400, ms));
    }

    public int getTapDownMs() {
        return tapDownMs;
    }

    /** 试听一声（不依赖无障碍，也不点游戏，只用扬声器发音）。 */
    public static void playTone(int keyIndex) {
        if (keyIndex < 0 || keyIndex >= 7) return;
        final double[] FREQ = {523.25, 587.33, 659.25, 698.46, 783.99, 880.00, 987.77};
        int rate = 22050;
        int ms = 260;
        int count = rate * ms / 1000;
        short[] buf = new short[count];
        for (int i = 0; i < count; i++) {
            double t = (double) i / rate;
            double env = Math.min(1.0, i / (rate * 0.008));
            env *= Math.min(1.0, (count - i) / (rate * 0.09));
            buf[i] = (short) (Math.sin(2 * Math.PI * FREQ[keyIndex] * t) * 9000 * env);
        }
        try {
            android.media.AudioTrack tr = new android.media.AudioTrack(
                    android.media.AudioManager.STREAM_MUSIC, rate,
                    android.media.AudioFormat.CHANNEL_OUT_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT,
                    buf.length * 2, android.media.AudioTrack.MODE_STATIC);
            tr.write(buf, 0, buf.length);
            tr.setNotificationMarkerPosition(count);
            tr.setPlaybackPositionUpdateListener(new android.media.AudioTrack.OnPlaybackPositionUpdateListener() {
                @Override public void onMarkerReached(android.media.AudioTrack t) { t.release(); }
                @Override public void onPeriodicNotification(android.media.AudioTrack t) {}
            });
            tr.play();
        } catch (Exception ignored) {}
    }

    public void setCoords(int[] x, int[] y) {
        coordsX = x.clone();
        coordsY = y.clone();
        hasCoords = true;
    }

    public boolean hasCoords() {
        return hasCoords;
    }

    public boolean isPlaying() {
        return playing;
    }

    /** 装载谱面并跳到指定小节。返回总音符数。 */
    public int prepare(SheetParser.Result sheet, int bpm, int startBar) {
        stop();
        events = new ArrayList<NoteEvent>();
        msPerBeat = 60000.0 / Math.max(1, bpm);
        double startBeat = sheet.barStartBeat(Math.max(0, startBar));
        for (SheetParser.Note n : sheet.notes) {
            if (n.start + 1e-9 < startBeat) continue;
            NoteEvent e = new NoteEvent();
            e.timeMs = (n.start - startBeat) * msPerBeat;
            e.keyIndex = n.keyIndex;
            e.barIndex = n.barIndex;
            e.durationBeats = n.duration;
            events.add(e);
        }
        Collections.sort(events, new Comparator<NoteEvent>() {
            @Override
            public int compare(NoteEvent a, NoteEvent b) {
                return Double.compare(a.timeMs, b.timeMs);
            }
        });
        cursor = 0;
        dispatched = 0;
        cancelled = 0;
        lastError = null;
        return events.size();
    }

    public int totalNotes() {
        return events.size();
    }

    public int currentIndex() {
        return cursor;
    }

    public void start() {
        if (events.isEmpty() || !hasCoords) {
            lastError = hasCoords ? "没有可演奏的音符" : "还没有校准键位";
            return;
        }
        playing = true;
        startUptime = SystemClock.uptimeMillis();
        startOffsetMs = cursor == 0 ? 0 : events.get(Math.max(0, cursor - 1)).timeMs;
        scheduleNext();
    }

    public void pause() {
        if (!playing) return;
        playing = false;
        playbackGeneration++;
        handler.removeCallbacksAndMessages(null);
    }

    public void resume() {
        if (playing) return;
        if (cursor >= events.size()) cursor = 0;
        start();
    }

    public void stop() {
        boolean was = playing;
        playing = false;
        playbackGeneration++;
        handler.removeCallbacksAndMessages(null);
        cursor = 0;
        if (was && listener != null) listener.onStopped();
    }

    private void scheduleNext() {
        if (!playing) return;
        if (cursor >= events.size()) {
            if (looping) {
                cursor = 0;
                startUptime = SystemClock.uptimeMillis();
                startOffsetMs = 0;
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        scheduleNext();
                    }
                }, 250);
            } else {
                playing = false;
                if (listener != null) listener.onFinished();
            }
            return;
        }

        // 连续音仍放在同一批，让系统按谱面时间触发，休止时再分批。
        final int from = cursor;
        int to = from;
        double baseMs = events.get(from).timeMs;
        long windowEnd = 0;   // 本批所有 stroke 的最晚结束时间（相对 baseMs）
        while (to < events.size() && to - from < MAX_STROKES) {
            NoteEvent e = events.get(to);
            long start = (long) ((e.timeMs - baseMs) / speed);
            if (to > from && start - windowEnd > RELEASE_GAP_MS) break;
            if (to > from && start > MAX_BATCH_MS) break;       // 太远，留到下一批
            long end = start + gesturePressMs(to, start, baseMs);
            if (to > from && end > MAX_BATCH_MS) break;         // 本批总时长封顶
            windowEnd = Math.max(windowEnd, end);
            to++;
        }
        if (to == from) to = from + 1;

        long target = startUptime + (long) ((baseMs - startOffsetMs) / speed);
        long now = SystemClock.uptimeMillis();
        long delay = target - now;
        if (delay < 0) delay = 0;

        final int batchFrom = from;
        final int batchTo = to;
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!playing) return;
                dispatchBatch(batchFrom, batchTo);
            }
        }, delay);
    }

    /** 一次手势里最多塞几个音（系统的 MAX_STROKE_COUNT 是 10）。 */
    private static final int MAX_STROKES = 10;
    /** 一批最多覆盖多长时间，控制停止响应速度和手势时长上限。 */
    private static final double MAX_BATCH_MS = 8000;

    /** 这个音要按住多久（毫秒）。'a - -' 这种两拍的音就按住两拍。 */
    private long holdMsOf(NoteEvent e) {
        double ms = e.durationBeats * msPerBeat / speed;
        if (!holdEnabled) return tapDownMs;
        return (long) Math.max(tapDownMs, Math.min(MAX_HOLD_MS, ms));
    }

    /** 单个音最长按住多久，避免谱面写错时一直按着。 */
    private static final long MAX_HOLD_MS = 6000;

    private boolean holdEnabled = true;

    /** 开关长按。关掉后所有音都变成短点。 */
    public void setHoldEnabled(boolean b) {
        holdEnabled = b;
    }

    public boolean isHoldEnabled() {
        return holdEnabled;
    }

    // 60 Hz 的一帧约 16.7 ms，给游戏留出识别抬手的时间。
    private static final long RELEASE_GAP_MS = 18;

    static long limitPressMs(long pressMs, long intervalMs) {
        return Math.min(pressMs, Math.max(1, intervalMs - RELEASE_GAP_MS));
    }

    private long gesturePressMs(int i, long start, double baseNoteMs) {
        long pressMs = holdMsOf(events.get(i));
        if (i + 1 < events.size()) {
            long nextStart = (long) ((events.get(i + 1).timeMs - baseNoteMs) / speed);
            return limitPressMs(pressMs, nextStart - start);
        }
        return pressMs;
    }

    private boolean batching;

    private void dispatchBatch(final int from, final int to) {
        AccessibilityService svc = host == null ? null : host.service();
        if (svc == null) {
            lastError = "无障碍服务未连接";
            stop();
            return;
        }
        final double baseNoteMs = events.get(from).timeMs;
        long maxEnd = 0;

        GestureDescription.Builder b = new GestureDescription.Builder();
        int strokes = 0;

        for (int i = from; i < to; i++) {
            NoteEvent e = events.get(i);
            if (e.keyIndex < 0 || e.keyIndex >= 7) continue;
            long start = (long) Math.max(0, (e.timeMs - baseNoteMs) / speed);
            long pressMs = gesturePressMs(i, start, baseNoteMs);

            Path p = new Path();
            p.moveTo(coordsX[e.keyIndex], coordsY[e.keyIndex]);
            b.addStroke(new GestureDescription.StrokeDescription(p, start, pressMs));
            strokes++;
            maxEnd = Math.max(maxEnd, start + pressMs);

        }

        if (strokes == 0) {
            cursor = to;
            scheduleNext();
            return;
        }

        cursor = to;
        batching = true;
        final long generation = playbackGeneration;

        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (listener != null) {
                    listener.onTick(cursor, events.size(), snapshot(events.get(Math.max(0, to - 1))));
                }
            }
        }, maxEnd);

        try {
            boolean ok = svc.dispatchGesture(b.build(), new AccessibilityService.GestureResultCallback() {
                @Override public void onCompleted(GestureDescription g) {
                    if (generation != playbackGeneration) return;
                    dispatched += (to - from);
                    batching = false;
                    if (!playing) return;
                    handler.post(new Runnable() {
                        @Override public void run() {
                            if (playing) scheduleNext();
                        }
                    });
                }

                @Override public void onCancelled(GestureDescription g) {
                    if (generation != playbackGeneration) return;
                    cancelled += (to - from);
                    batching = false;
                    Log.w(TAG, "一批手势被系统丢弃");
                    if (!playing) return;
                    handler.post(new Runnable() {
                        @Override public void run() {
                            if (playing) scheduleNext();
                        }
                    });
                }
            }, handler);
            if (!ok) {
                cancelled += (to - from);
                batching = false;
                scheduleNext();
            }
        } catch (Exception e) {
            lastError = "手势发送失败：" + e.getMessage();
            cancelled += (to - from);
            batching = false;
            scheduleNext();
        }
    }

    private SongParserView snapshot(NoteEvent e) {
        SongParserView v = new SongParserView();
        v.noteIndex = cursor;
        v.total = events.size();
        v.barIndex = e.barIndex;
        return v;
    }

    private void tap(int keyIndex, long visualMs) {
        AccessibilityService svc = host == null ? null : host.service();
        if (svc == null) {
            lastError = "无障碍服务未连接";
            return;
        }
        if (keyIndex < 0 || keyIndex >= 7) return;
        float x = coordsX[keyIndex];
        float y = coordsY[keyIndex];

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Path p = new Path();
            p.moveTo(x, y);
            GestureDescription.StrokeDescription stroke =
                    new GestureDescription.StrokeDescription(p, 0, tapDownMs);
            GestureDescription.Builder b = new GestureDescription.Builder();
            b.addStroke(stroke);
            boolean ok = svc.dispatchGesture(b.build(), new AccessibilityService.GestureResultCallback() {
                @Override
                public void onCompleted(GestureDescription g) {
                    dispatched++;
                }

                @Override
                public void onCancelled(GestureDescription g) {
                    cancelled++;
                    Log.w(TAG, "手势被系统丢弃（设备可能正在触摸或系统限制）");
                }
            }, handler);
            if (!ok) cancelled++;
        }
    }
}
