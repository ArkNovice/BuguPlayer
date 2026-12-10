package com.bugu.player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 谱面解析器，语义与布谷琴谱网站的 notation.ts 完全一致：
 *  - 每个空白分隔的记号占一拍
 *  - A S D F J K L 为 do..ti，同时接受小写与数字 1-7
 *  - - 延长上一个音（累加到它的时值上），0 为休止并清除延音
 *  - [..] 把一拍平分给括号里的每个记号
 *  - | 为小节线，只影响分组
 *
 * 除了逐音列表 notes，还保留 bars 结构（小节 → 拍 → 格子），
 * 因为看谱界面要按「格子」还原谱面原样：- 画横线、0 画圆圈，这是网站的做法。
 */
public final class SheetParser {

    public static final String[] KEYS = {"A", "S", "D", "F", "J", "K", "L"};
    public static final String[] SOLFEGE = {"do", "re", "mi", "fa", "sol", "la", "ti"};

    private static final Map<Character, Integer> INDEX = new HashMap<Character, Integer>();

    static {
        for (int i = 0; i < KEYS.length; i++) {
            INDEX.put(KEYS[i].charAt(0), i);
            INDEX.put(Character.toLowerCase(KEYS[i].charAt(0)), i);
            INDEX.put((char) ('1' + i), i);
        }
    }

    public static final class Note {
        public int keyIndex;
        public double start;     // 拍
        public double duration;  // 拍
        public int barIndex;
    }

    /** 谱面上的一个格子：一个音、一个延音(-)或一个休止(0)。 */
    public static final class Step {
        /** 实际符号，汉字表示不适用 —— 具体值见下面的常量。 */
        public static final int KIND_NOTE = 0;
        public static final int KIND_HOLD = 1;   // -
        public static final int KIND_REST = 2;   // 0

        public int kind;
        public int keyIndex = -1;   // kind == KIND_NOTE 时有效
        /** 这一格对应的音在 notes 里的下标，休止为 -1（延音指向它延长的那个音）。 */
        public int noteIndex = -1;
        /** 这一格在整首谱里的起始拍。 */
        public double start;
        /** 这一格的时值（拍）。 */
        public double length = 1.0;
    }

    /** 一拍；普通一拍只有一格，[..] 会把它拆成多格。 */
    public static final class Beat {
        public final List<Step> steps = new ArrayList<Step>();
    }

    /** 一个小节。 */
    public static final class Bar {
        public final List<Beat> beats = new ArrayList<Beat>();
        /** 这个小节的第一个音在 notes 里的下标，没有音时为 -1。 */
        public int firstNoteIndex = -1;
    }

    public static final class Result {
        public final List<Note> notes = new ArrayList<Note>();
        public final List<Bar> bars = new ArrayList<Bar>();
        public final List<Double> barStarts = new ArrayList<Double>();
        public int barCount;
        public double totalBeats;

        public double barStartBeat(int bar) {
            if (bar <= 0) return 0;
            if (bar >= barStarts.size()) return totalBeats;
            return barStarts.get(bar);
        }

        /** 某一拍（含小数）落在第几个小节。 */
        public int barAt(double beat) {
            int bar = 0;
            for (int i = 0; i < barStarts.size(); i++) {
                if (barStarts.get(i) <= beat + 1e-6) bar = i;
            }
            return Math.min(bar, Math.max(0, barCount - 1));
        }
    }

    /** 把数字简谱与小写字母统一成大写按键。 */
    public static String normalize(String sheet) {
        if (sheet == null) return "";
        StringBuilder sb = new StringBuilder(sheet.length());
        for (int i = 0; i < sheet.length(); i++) {
            char c = sheet.charAt(i);
            Integer idx = INDEX.get(c);
            if (idx != null) sb.append(KEYS[idx]);
            else sb.append(c);
        }
        return sb.toString();
    }

    public static Result parse(String sheet) {
        Result r = new Result();
        String norm = normalize(sheet);
        String[] barTexts = norm.split("\\|");
        int barIndex = 0;
        double beatCursor = 0;
        int held = -1;

        for (String rawBar : barTexts) {
            String barText = rawBar.trim();
            if (barText.isEmpty()) continue;

            double barBegin = beatCursor;
            Bar bar = new Bar();

            String[] tokens = barText.split("\\s+");
            for (String token : tokens) {
                if (token.isEmpty()) continue;
                char[] symbols;
                double stepLength;
                if (token.length() >= 2 && token.charAt(0) == '[' && token.charAt(token.length() - 1) == ']') {
                    String inner = token.substring(1, token.length() - 1);
                    symbols = inner.toCharArray();
                    if (symbols.length == 0) continue;
                    stepLength = 1.0 / symbols.length;
                } else {
                    if (token.length() != 1) {
                        throw new IllegalArgumentException("无法识别的谱面记号「" + token
                                + "」，出现在第 " + (barIndex + 1) + " 小节（多字母请用 [ ] 包起来）");
                    }
                    symbols = new char[]{token.charAt(0)};
                    stepLength = 1.0;
                }

                Beat beat = new Beat();
                for (char symbol : symbols) {
                    Step step = new Step();
                    step.start = beatCursor;
                    step.length = stepLength;

                    if (symbol == '-') {
                        step.kind = Step.KIND_HOLD;
                        step.noteIndex = held;
                        if (held >= 0) {
                            r.notes.get(held).duration += stepLength;
                            step.keyIndex = r.notes.get(held).keyIndex;
                        }
                    } else if (symbol == '0') {
                        step.kind = Step.KIND_REST;
                        held = -1;
                    } else {
                        Integer idx = INDEX.get(symbol);
                        if (idx == null) {
                            throw new IllegalArgumentException("无法识别的谱面记号「" + symbol
                                    + "」，出现在第 " + (barIndex + 1) + " 小节");
                        }
                        step.kind = Step.KIND_NOTE;
                        step.keyIndex = idx;
                        Note n = new Note();
                        n.keyIndex = idx;
                        n.start = beatCursor;
                        n.duration = stepLength;
                        n.barIndex = barIndex;
                        r.notes.add(n);
                        step.noteIndex = r.notes.size() - 1;
                        held = step.noteIndex;
                        if (bar.firstNoteIndex < 0) bar.firstNoteIndex = step.noteIndex;
                    }
                    beat.steps.add(step);
                    beatCursor += stepLength;
                }
                bar.beats.add(beat);
            }

            if (beatCursor <= barBegin) continue; // 空小节
            r.barStarts.add(barBegin);
            r.bars.add(bar);
            barIndex++;
        }

        r.barCount = barIndex;
        r.totalBeats = beatCursor;
        return r;
    }

    /** 导入校验：与网站 validateSongRecord 保持一致。 */
    public static void validate(Song s) {
        if (s.title == null || s.title.trim().isEmpty()) throw new IllegalArgumentException("字段「title」必填");
        if (s.sheet == null || s.sheet.trim().isEmpty()) throw new IllegalArgumentException("字段「sheet」必填");
        if (s.bpm <= 0) throw new IllegalArgumentException("字段「bpm」必填，需要是正整数");
        if (s.difficulty != 0 && (s.difficulty < 1 || s.difficulty > 3))
            throw new IllegalArgumentException("字段「difficulty」只能是 1、2、3");
        Result r;
        try {
            r = parse(s.sheet);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("字段「sheet」有误：" + e.getMessage());
        }
        if (r.notes.isEmpty()) throw new IllegalArgumentException("字段「sheet」有误：谱面里没有任何音");
    }
}
