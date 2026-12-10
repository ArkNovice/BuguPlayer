from pathlib import Path
import re
import shutil
import subprocess
from uuid import uuid4

root = Path(__file__).resolve().parents[1]
player = (root / 'src/com/bugu/player/Player.java').read_text(encoding='utf-8')
# Run the numeric press calculation on the JVM without Android gesture classes.
constants = re.search(r'    private static final long RELEASE_GAP_MS = [0-9]+;', player).group()
methods = [re.search(r'    (?:private |static )?long ' + method + r'\(.*?\n    \}', player, re.S).group()
           for method in ('limitPressMs', 'gesturePressMs')]
implementation = '\n'.join([constants, *methods]).replace('private long gesturePressMs', 'static long gesturePressMs')
assert player.count('gesturePressMs(') == 3, 'Use one press calculation for scheduling and dispatch'
source = '''public class RepeatGestureTest {
    %s
    static class NoteEvent {
        final int keyIndex;
        final double timeMs;
        NoteEvent(int key, int halfBeat) { keyIndex = key; timeMs = halfBeat * 30000.0 / 136; }
    }
    static final java.util.List<NoteEvent> events = java.util.Arrays.asList(
        new NoteEvent(2, 0), new NoteEvent(4, 1), new NoteEvent(5, 2),
        new NoteEvent(4, 3), new NoteEvent(5, 4), new NoteEvent(4, 5));
    static long holdMsOf(NoteEvent e) { return (long)(30000.0 / 136); }
    static final double speed = 1.0;
    static void check(long actual, long expected) {
        if (actual != expected) throw new AssertionError("press " + actual + "ms, expected " + expected + "ms");
    }
    public static void main(String[] args) {
        check(limitPressMs(55, 55), 37);
        check(limitPressMs(40, 32), 14);
        check(limitPressMs(40, 110), 40);
        check(limitPressMs(500, 500), 482);
        check(limitPressMs(40, 1), 1);
        for (int i = 0; i + 1 < events.size(); i++) {
            long interval = (long)events.get(i + 1).timeMs - (long)events.get(i).timeMs;
            check(interval - gesturePressMs(i, (long)events.get(i).timeMs, 0), 18);
        }
        check(gesturePressMs(events.size() - 1, 1102, 0), 220);
        System.out.println("Repeat and alternating gesture timing checks passed");
    }
}''' % implementation
out = root / ('__bugu-repeat-' + uuid4().hex)
out.mkdir()
try:
    java = out / 'RepeatGestureTest.java'
    java.write_text(source, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(out), str(java)], check=True)
    subprocess.run(['java', '-cp', str(out), 'RepeatGestureTest'], check=True)
finally:
    shutil.rmtree(out)
