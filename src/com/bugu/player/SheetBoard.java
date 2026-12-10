package com.bugu.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 看谱板，照着布谷琴谱网站的 SheetView 实现：
 *  - 谱面按「小节卡片」排列，卡片顶部标小节号
 *  - 每个小节里是一排「格子」，一个格子就是谱面上的一个记号：
 *      音   → 大字标数字（1-7）或字母（A-L），下面小字标另一个
 *      -    → 一条横杠，表示延长上一个音
 *      0    → 一个空心圆，表示休止
 *  - 当前正在弹的音放大并涂成强调色
 *  - 点小节卡片可以选中练习区间（再点另一小节扩展区间）
 *
 * 尺寸完全按内容算出来，不依赖父容器的测量结果。
 */
public class SheetBoard extends View {

    /** 音名配色，与网站 NOTE_COLORS 一致。 */
    private static final int[] NOTE_COLORS = {
            Color.parseColor("#FFFF8FB1"), Color.parseColor("#FFFF9F68"),
            Color.parseColor("#FFF2B636"), Color.parseColor("#FF7FD6A4"),
            Color.parseColor("#FF7CC2FF"), Color.parseColor("#FF9B8CF0"),
            Color.parseColor("#FFE889D8"),
    };

    /** 某个音级的配色，键盘面板也用同一套。 */
    public static int noteColor(int keyIndex) {
        int i = Math.max(0, Math.min(NOTE_COLORS.length - 1, keyIndex));
        return NOTE_COLORS[i];
    }

    private static final int CARD_BG = Color.parseColor("#FF273043");
    private static final int CARD_BG_ACTIVE = Color.parseColor("#FF32405A");
    private static final int CELL_BG = Color.parseColor("#FF1F2838");
    private static final int CELL_BG_DONE = Color.parseColor("#FF3A4A63");
    private static final int TEXT = Color.parseColor("#FFEDF2FB");
    private static final int SUBTLE = Color.parseColor("#FF8FA0BA");
    private static final int RING = Color.parseColor("#FF6FB6FF");
    private static final int ACCENT = Color.parseColor("#FFFF9F68");

    public interface OnBarClick {
        void onBarClick(int barIndex);
    }

    private final SheetParser.Result sheet;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    /** 每行放几个小节：竖屏 2 个、横屏 4 个。 */
    private int columns = 2;
    /** 是否显示字母（false 显示数字 1-7）。 */
    private boolean showLetters = false;
    private boolean dense = false;

    private final List<RectF> barRects = new ArrayList<RectF>();

    private int activeNoteIndex = -1;
    /** 已经弹过的音，画成灰。 */
    private boolean[] doneNotes;
    private int selStart = -1, selEnd = -1;

    private OnBarClick onBarClick;

    // 尺寸（px），在 recompute() 里算好
    private int pad, gap, cardPad, cardW, cardH, barLabelH, cellH, cellGap;

    public SheetBoard(Context c, SheetParser.Result sheet) {
        super(c);
        this.sheet = sheet;
        doneNotes = new boolean[sheet.notes.size()];
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        GestureDetector gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapUp(MotionEvent e) {
                handleTap(e.getX(), e.getY());
                return true;
            }
        });
        final GestureDetector detector = gd;
        setOnTouchListener(new OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                return detector.onTouchEvent(e);
            }
        });
    }

    public void setOnBarClick(OnBarClick l) { onBarClick = l; }
    public void setColumns(int n) { columns = Math.max(1, n); }
    public void setShowLetters(boolean v) { showLetters = v; }
    public void setDense(boolean v) { dense = v; }
    public boolean isShowLetters() { return showLetters; }

    public void setActiveNote(int noteIndex) {
        activeNoteIndex = noteIndex;
        invalidate();
    }

    public void setDone(boolean[] done) {
        if (done != null && done.length == doneNotes.length) {
            doneNotes = done;
            invalidate();
        }
    }

    public void setSelection(int start, int end) {
        selStart = start;
        selEnd = end;
        invalidate();
    }

    public int activeNoteIndex() { return activeNoteIndex; }

    /** 某个小节在第几行（用于自动滚动）。 */
    public int rowOfBar(int barIndex) {
        return barIndex / Math.max(1, columns);
    }

    /** 某一行小节的顶部 y（用于自动滚动）。 */
    public int topOfRow(int row) {
        int w = getWidth();
        if (w <= 0) w = UiKit.realWidth(getContext()) - UiKit.dp(getContext(), 24);
        recompute(w);
        return pad + row * (cardH + gap);
    }

    public int getSelectionStart() { return selStart; }
    public int getSelectionEnd() { return selEnd; }

    private void handleTap(float x, float y) {
        for (int i = 0; i < barRects.size(); i++) {
            if (barRects.get(i).contains(x, y)) {
                if (onBarClick != null) onBarClick.onBarClick(i);
                return;
            }
        }
    }

    // ---------- 尺寸 ----------

    private void recompute(int width) {
        Context c = getContext();
        pad = UiKit.dp(c, 10);
        gap = UiKit.dp(c, dense ? 6 : 10);
        cardPad = UiKit.dp(c, dense ? 5 : 8);
        cellGap = UiKit.dp(c, dense ? 2 : 3);
        barLabelH = UiKit.dp(c, dense ? 12 : 16);
        cellH = UiKit.dp(c, dense ? 40 : 56);

        int usable = width - pad * 2;
        cardW = (usable - gap * (columns - 1)) / columns;
        if (cardW < UiKit.dp(c, 80)) cardW = UiKit.dp(c, 80);
        cardH = barLabelH + cellH + cardPad * 2;
    }

    private int rowsNeeded() {
        int n = sheet.bars.size();
        return (n + columns - 1) / columns;
    }

    /** 内容总高度：给外层容器用，保证一定量得到正数。 */
    public int contentHeight(int width) {
        recompute(width);
        int rows = rowsNeeded();
        int h = pad * 2 + rows * cardH + Math.max(0, rows - 1) * gap;
        return Math.max(UiKit.dp(getContext(), 60), h);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (w <= 0) w = UiKit.realWidth(getContext()) - UiKit.dp(getContext(), 24);
        setMeasuredDimension(w, contentHeight(w));
    }

    // ---------- 绘制 ----------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        if (width <= 0) return;
        recompute(width);
        barRects.clear();

        canvas.drawColor(UiKit.BG);

        int rows = rowsNeeded();
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < columns; col++) {
                int barIndex = row * columns + col;
                if (barIndex >= sheet.bars.size()) continue;
                float left = pad + col * (cardW + gap);
                float top = pad + row * (cardH + gap);
                drawBar(canvas, barIndex, left, top);
            }
        }
    }

    private void drawBar(Canvas canvas, int barIndex, float left, float top) {
        SheetParser.Bar bar = sheet.bars.get(barIndex);
        boolean isActive = false;
        if (activeNoteIndex >= 0 && activeNoteIndex < sheet.notes.size()) {
            isActive = sheet.notes.get(activeNoteIndex).barIndex == barIndex;
        }
        boolean isSelected = selStart >= 0 && barIndex >= selStart && barIndex <= Math.max(selStart, selEnd);

        r.set(left, top, left + cardW, top + cardH);
        barRects.add(new RectF(r));

        // 卡片底
        p.setStyle(Paint.Style.FILL);
        p.setColor(isActive ? CARD_BG_ACTIVE : CARD_BG);
        canvas.drawRoundRect(r, UiKit.dp(getContext(), 12), UiKit.dp(getContext(), 12), p);

        // 选中描边
        if (isSelected || isActive) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(UiKit.dp(getContext(), 2));
            p.setColor(isSelected ? ACCENT : RING);
            canvas.drawRoundRect(r, UiKit.dp(getContext(), 12), UiKit.dp(getContext(), 12), p);
            p.setStyle(Paint.Style.FILL);
        }

        // 小节号
        p.setColor(isSelected ? ACCENT : SUBTLE);
        p.setTextSize(UiKit.dp(getContext(), dense ? 9 : 11));
        p.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(String.valueOf(barIndex + 1), left + cardPad, top + cardPad + barLabelH * 0.7f, p);

        // 格子
        int beatCount = bar.beats.size();
        if (beatCount <= 0) return;
        int stepCount = 0;
        for (SheetParser.Beat b : bar.beats) stepCount += b.steps.size();
        if (stepCount <= 0) return;

        float inner = cardW - cardPad * 2;
        float cellW = (inner - cellGap * (stepCount - 1)) / stepCount;
        if (cellW < UiKit.dp(getContext(), 6)) cellW = UiKit.dp(getContext(), 6);
        float cellTop = top + cardPad + barLabelH;
        float x = left + cardPad;

        for (SheetParser.Beat beat : bar.beats) {
            for (SheetParser.Step step : beat.steps) {
                drawCell(canvas, step, x, cellTop, cellW);
                x += cellW + cellGap;
            }
        }
    }

    private void drawCell(Canvas canvas, SheetParser.Step step, float x, float top, float w) {
        boolean isActive = step.noteIndex >= 0 && step.noteIndex == activeNoteIndex;
        boolean isDone = step.noteIndex >= 0 && step.noteIndex < doneNotes.length && doneNotes[step.noteIndex];

        r.set(x, top, x + w, top + cellH);
        float radius = UiKit.dp(getContext(), dense ? 6 : 8);

        // 底
        p.setStyle(Paint.Style.FILL);
        if (isActive) {
            p.setColor(step.kind == SheetParser.Step.KIND_NOTE ? ACCENT : CARD_BG_ACTIVE);
        } else if (isDone) {
            p.setColor(CELL_BG_DONE);
        } else {
            p.setColor(CELL_BG);
        }
        canvas.drawRoundRect(r, radius, radius, p);

        float cx = x + w / 2f;
        float cy = top + cellH / 2f;

        if (step.kind == SheetParser.Step.KIND_HOLD) {
            // 延音：一条横杠
            p.setColor(isActive ? Color.parseColor("#FFFFD9BF") : SUBTLE);
            float barW = w * 0.6f;
            float barH = UiKit.dp(getContext(), dense ? 2 : 3);
            r.set(cx - barW / 2f, cy - barH / 2f, cx + barW / 2f, cy + barH / 2f);
            canvas.drawRoundRect(r, barH, barH, p);
            return;
        }

        if (step.kind == SheetParser.Step.KIND_REST) {
            // 休止：一个空心圆
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(UiKit.dp(getContext(), 2));
            p.setColor(SUBTLE);
            float rad = UiKit.dp(getContext(), dense ? 4 : 6);
            canvas.drawCircle(cx, cy, rad, p);
            p.setStyle(Paint.Style.FILL);
            return;
        }

        // 音：主动画大字，辅助小字
        int key = Math.max(0, Math.min(6, step.keyIndex));
        String main = showLetters ? SheetParser.KEYS[key] : String.valueOf(key + 1);
        String sub = showLetters ? SheetParser.SOLFEGE[key] : SheetParser.SOLFEGE[key];

        float mainSize = UiKit.dp(getContext(), dense ? 15 : 20);
        float subSize = UiKit.dp(getContext(), dense ? 8 : 10);

        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(mainSize);
        p.setColor(isActive ? Color.parseColor("#FF1B2233") : NOTE_COLORS[key]);
        float mainY = dense ? cy + mainSize * 0.35f : cy - subSize * 0.1f;
        canvas.drawText(main, cx, mainY, p);

        if (!dense) {
            p.setTextSize(subSize);
            p.setColor(isActive ? Color.parseColor("#FF34405A") : SUBTLE);
            canvas.drawText(sub, cx, cy + cellH * 0.30f, p);
        }
        p.setTextAlign(Paint.Align.LEFT);
    }
}
