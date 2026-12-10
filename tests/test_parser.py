from pathlib import Path
import subprocess
import shutil
from uuid import uuid4

root = Path(__file__).resolve().parents[1]
out = root / ("__bugu-parser-" + uuid4().hex)
out.mkdir()
try:
    # The parser only reads these Song fields. Keep this test runnable without Android SDK.
    song = out / "Song.java"
    song.write_text("package com.bugu.player; public class Song { "
                    "public String title, sheet; public int bpm, difficulty; }", encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), str(song),
                    str(root / "src/com/bugu/player/SheetParser.java"),
                    str(root / "tests/SheetParserRegression.java")], check=True)
    subprocess.run(["java", "-cp", str(out), "com.bugu.player.SheetParserRegression"], check=True)
finally:
    shutil.rmtree(out)
