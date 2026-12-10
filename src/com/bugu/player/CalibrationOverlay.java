package com.bugu.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * 校准用的全屏透明覆盖层，直接叠在游戏画面上。
 * 透明度极低，能看清游戏界面，同时把点击吃掉用来记 7 个音键的位置。
 * 顶部有「退出 / 重来」两个热区。
 */
public class CalibrationOverlay extends View {

    public interface Callback {
        void onDone(int[] xs, int[] ys, int screenW, int screenH);

        void onCancel();

        void onStep(int step);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** 屏幕物理坐标（存盘用，无障碍手势就是用它）。 */
    private final int[] xs = new int[7];
    private final int[] ys = new int[7];
    /** 视图坐标（画图用，和用户眼睛看到的对齐）。 */
    private final int[] vsx = new int[7];
    private final int[] vsy = new int[7];
    private int step = 0;
    private final Callback cb;
    private WindowManager wm;
    private WindowManager.LayoutParams params;
    private final int topBarH;
    private int screenWpx;

    /** 布局还没测量时用真实屏幕宽度兜底，避免按钮画到屏幕外。 */
    private int w() {
        int v = getWidth();
        return v > 0 ? v : screenWpx;
    }

    private int h() {
        int v = getHeight();
        return v > 0 ? v : UiKit.dp(getContext(), 400);
    }

    public CalibrationOverlay(Context ctx, Callback cb) {
        super(ctx);
        this.cb = cb;
        this.topBarH = UiKit.dp(ctx, 76);
        setBackgroundColor(Color.parseColor("#14000000"));
        p.setAntiAlias(true);
    }

    public void show() {
        wm = (WindowManager) getContext().getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics real = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(real);
        screenWpx = real.widthPixels;
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 0;
        params.y = 0;
        params.alpha = 1f;
        wm.addView(this, params);
        cb.onStep(0);
    }

    public void hide() {
        try {
            if (wm != null) wm.removeView(this);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int dp = UiKit.dp(getContext(), 1);

        // 顶栏（半透明，能看清底下）
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.parseColor("#B30E1622"));
        c.drawRect(0, 0, w(), topBarH, p);

        p.setColor(Color.WHITE);
        p.setTextSize(UiKit.dp(getContext(), 15));
        p.setTextAlign(Paint.Align.LEFT);
        String title = step < 7
                ? "点游戏里第 " + (step + 1) + "/7 个键：" + SheetParser.SOLFEGE[step] + "（" + SheetParser.KEYS[step] + "）"
                : "7 个键都记好了";
        c.drawText(title, UiKit.dp(getContext(), 12), UiKit.dp(getContext(), 26), p);

        p.setTextSize(UiKit.dp(getContext(), 12));
        p.setColor(Color.parseColor("#FFB8C6DA"));
        c.drawText("从左到右依次点底部的 7 个圆键", UiKit.dp(getContext(), 12), UiKit.dp(getContext(), 48), p);

        // 两个热区按钮
        int bw = UiKit.dp(getContext(), 72);
        int bh = UiKit.dp(getContext(), 32);
        int by = UiKit.dp(getContext(), 12);
        p.setColor(Color.parseColor("#FF6FB6FF"));
        c.drawRoundRect(w() - bw * 2 - UiKit.dp(getContext(), 30), by,
                w() - bw - UiKit.dp(getContext(), 22), by + bh, UiKit.dp(getContext(), 8), UiKit.dp(getContext(), 8), p);
        p.setColor(Color.parseColor("#FFE08A8A"));
        c.drawRoundRect(w() - bw - UiKit.dp(getContext(), 12), by,
                w() - UiKit.dp(getContext(), 12), by + bh, UiKit.dp(getContext(), 8), UiKit.dp(getContext(), 8), p);
        p.setColor(Color.parseColor("#FF101722"));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(UiKit.dp(getContext(), 13));
        c.drawText("重来", w() - bw * 2 - UiKit.dp(getContext(), 30) + bw / 2f,
                by + bh / 2f + UiKit.dp(getContext(), 5), p);
        c.drawText("退出", w() - bw - UiKit.dp(getContext(), 12) + bw / 2f,
                by + bh / 2f + UiKit.dp(getContext(), 5), p);

        // 已记录的点
        for (int i = 0; i < step; i++) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(UiKit.dp(getContext(), 3));
            p.setColor(Color.parseColor("#FF7BE0A8"));
            c.drawCircle(vsx[i], vsy[i], UiKit.dp(getContext(), 24), p);

            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#E67BE0A8"));
            c.drawCircle(vsx[i], vsy[i], UiKit.dp(getContext(), 15), p);

            p.setColor(Color.parseColor("#FF101722"));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(UiKit.dp(getContext(), 13));
            c.drawText("" + (i + 1), vsx[i], vsy[i] + UiKit.dp(getContext(), 5), p);
        }
        p.setStrokeWidth(1);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        // 视图坐标只用来画（和用户看到的一致）；
        // 真正存下来的必须是屏幕物理坐标（getRawX），因为无障碍手势用的就是屏幕坐标。
        float vx = e.getX(), vy = e.getY();
        float x = e.getRawX(), y = e.getRawY();

        int bw = UiKit.dp(getContext(), 72);
        int bh = UiKit.dp(getContext(), 32);
        int by = UiKit.dp(getContext(), 12);
        if (vy >= by && vy <= by + bh) {
            if (vx >= w() - bw * 2 - UiKit.dp(getContext(), 30) && vx <= w() - bw - UiKit.dp(getContext(), 22)) {
                step = 0;
                invalidate();
                cb.onStep(0);
                return true;
            }
            if (vx >= w() - bw - UiKit.dp(getContext(), 12) && vx <= w() - UiKit.dp(getContext(), 12)) {
                cb.onCancel();
                return true;
            }
            return true;
        }
        if (vy < topBarH) return true;

        if (step < 7) {
            xs[step] = (int) x;
            ys[step] = (int) y;
            vsx[step] = (int) vx;
            vsy[step] = (int) vy;
            step++;
        }
        invalidate();
        cb.onStep(step);
        if (step == 7) {
            DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            cb.onDone(xs.clone(), ys.clone(), dm.widthPixels, dm.heightPixels);
        }
        return true;
    }
}
