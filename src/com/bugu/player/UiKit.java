package com.bugu.player;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 用代码搭界面的小工具，避免依赖 res/ 布局资源。 */
public final class UiKit {

    public static final int BG = Color.parseColor("#FF1B2233");
    public static final int CARD = Color.parseColor("#FF273043");
    public static final int ACCENT = Color.parseColor("#FF6FB6FF");
    public static final int ACCENT2 = Color.parseColor("#FF7BE0A8");
    public static final int TEXT = Color.parseColor("#FFEDF2FB");
    public static final int SUBTLE = Color.parseColor("#FF9AA8BE");
    public static final int WHITE = Color.parseColor("#FFF3F7FF");

    public static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    /** 屏幕真实宽度（和校准、无障碍手势同一套坐标）。 */
    public static int realWidth(Context c) {
        return Calibration.realMetrics(c).widthPixels;
    }

    /** 屏幕真实高度。 */
    public static int realHeight(Context c) {
        return Calibration.realMetrics(c).heightPixels;
    }

    public static GradientDrawable round(int color, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    public static Button button(Context c, String label, int bg) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(Color.parseColor("#FF101722"));
        b.setBackground(round(bg, dp(c, 10)));
        b.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        b.setMinHeight(dp(c, 40));
        b.setMinimumHeight(dp(c, 40));
        b.setStateListAnimator(null);
        return b;
    }

    /** 紧凑按钮：小字号 + 小内边距，给面板里并排的多格用。 */
    public static Button buttonCompact(Context c, String label, int bg) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Color.parseColor("#FF101722"));
        b.setBackground(round(bg, dp(c, 8)));
        b.setPadding(dp(c, 4), dp(c, 2), dp(c, 4), dp(c, 2));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setIncludeFontPadding(false);
        b.setStateListAnimator(null);
        b.setSingleLine(true);
        return b;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, int l, int t, int r, int b) {
        p.setMargins(l, t, r, b);
        return p;
    }

    public static View spacer(Context c, int h) {
        View v = new View(c);
        v.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, h)));
        return v;
    }

    public static EditText input(Context c, String hint, String value, int lines) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextColor(TEXT);
        e.setHintTextColor(SUBTLE);
        e.setTextSize(14);
        e.setBackground(round(CARD, dp(c, 10)));
        e.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        if (value != null) e.setText(value);
        if (lines > 1) {
            e.setSingleLine(false);
            e.setMinLines(lines);
            e.setGravity(Gravity.TOP | Gravity.START);
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        }
        return e;
    }

    public static void toast(Context c, String msg) {
        android.widget.Toast.makeText(c, msg, android.widget.Toast.LENGTH_SHORT).show();
    }
}
