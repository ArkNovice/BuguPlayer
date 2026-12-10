package com.bugu.player;

public final class SheetParserRegression {
    public static void main(String[] args) {
        SheetParser.Result sheet = SheetParser.parse("A | [] | 0 S | D");
        check(sheet.barCount == 3 && sheet.bars.size() == 3, "three playable timeline bars");
        check(sheet.barStarts.size() == 3, "empty groups must not create bar starts");
        check(sheet.barStartBeat(2) == 3.0, "third bar starts after the rest and S");
        check(sheet.barAt(2.0) == 1, "S remains in the second bar");
        check(sheet.notes.get(2).start == 3.0, "D starts in the third bar");
        SheetParser.Result held = SheetParser.parse("1 [1-] | - 0 - | s");
        check(held.notes.size() == 3 && held.notes.get(1).duration == 2.0, "subdivision and cross-bar hold");
        check(held.notes.get(2).keyIndex == 1 && held.notes.get(2).start == 5.0, "rest and aliases");
        System.out.println("SheetParser regression checks passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
