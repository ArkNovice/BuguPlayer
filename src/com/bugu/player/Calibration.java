package com.bugu.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.DisplayMetrics;

/** 7 个音键位置：存校准时的屏幕像素坐标 + 屏幕尺寸，运行时按比例换算。 */
public final class Calibration {

    private static final String PREF = "bugu_calibration";

    public final int[] x = new int[7];
    public final int[] y = new int[7];
    public boolean exists;
    public int screenW;
    public int screenH;
    /** 可选的点击偏移（屏幕像素）。正常情况下保持 0：校准点就是手势落点。 */
    public int offsetX;
    public int offsetY;

    public static Calibration load(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        Calibration c = new Calibration();
        c.exists = p.getBoolean("exists", false);
        c.screenW = p.getInt("w", 0);
        c.screenH = p.getInt("h", 0);
        c.offsetX = p.getInt("ox", 0);
        c.offsetY = p.getInt("oy", 0);
        for (int i = 0; i < 7; i++) {
            c.x[i] = p.getInt("x" + i, -1);
            c.y[i] = p.getInt("y" + i, -1);
            if (c.x[i] < 0 || c.y[i] < 0) c.exists = false;
        }
        return c;
    }

    public void save(Context ctx) {
        SharedPreferences.Editor e = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit();
        e.putBoolean("exists", true);
        e.putInt("w", screenW);
        e.putInt("h", screenH);
        e.putInt("ox", offsetX);
        e.putInt("oy", offsetY);
        for (int i = 0; i < 7; i++) {
            e.putInt("x" + i, x[i]);
            e.putInt("y" + i, y[i]);
        }
        e.apply();
        exists = true;
    }

    /**
     * 换算到当前屏幕；返回 false 表示需要重新校准。
     * 注意：传进来的必须是「屏幕真实像素」（getRealMetrics），
     * 不能用 getResources().getDisplayMetrics()，那个会被分辨率适配/导航栏/系统栏缩放，
     * 和校准时的真实像素不一致就会整体偏移。
     */
    public boolean toScreen(DisplayMetrics dm, int[] ox, int[] oy) {
        if (!exists || screenW <= 0 || screenH <= 0) return false;
        float sx = dm.widthPixels / (float) screenW;
        float sy = dm.heightPixels / (float) screenH;
        // 比例差异过大（比如横竖屏切换）则不再自动换算
        if (sx < 0.6f || sx > 1.7f || sy < 0.6f || sy > 1.7f) return false;
        for (int i = 0; i < 7; i++) {
            ox[i] = Math.round(x[i] * sx) + offsetX;
            oy[i] = Math.round(y[i] * sy) + offsetY;
        }
        return true;
    }

    /** 用真实屏幕尺寸换算（推荐入口）。 */
    public boolean toScreen(Context ctx, int[] ox, int[] oy) {
        return toScreen(realMetrics(ctx), ox, oy);
    }

    /** 屏幕真实像素尺寸，和校准、无障碍手势用的是同一套坐标。 */
    public static DisplayMetrics realMetrics(Context ctx) {
        DisplayMetrics dm = new DisplayMetrics();
        android.view.WindowManager wm =
                (android.view.WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        if (wm != null) {
            try {
                wm.getDefaultDisplay().getRealMetrics(dm);
                return dm;
            } catch (Exception ignored) {}
        }
        dm.setTo(ctx.getResources().getDisplayMetrics());
        return dm;
    }

    /** 只存偏移，不动其它。 */
    public void saveOffset(Context ctx) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt("ox", offsetX)
                .putInt("oy", offsetY)
                .apply();
    }


    public boolean sizeMatches(DisplayMetrics dm) {
        return exists && screenW == dm.widthPixels && screenH == dm.heightPixels;
    }
}
