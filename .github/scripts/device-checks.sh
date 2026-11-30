#!/usr/bin/env bash
# Runs on an Android emulator: instrumented engine tests, then a UI smoke run with screenshots.
set -u
mkdir -p shots

gradle connectedDebugAndroidTest --stacktrace
echo $? > test_status.txt

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant com.tahiedit.app android.permission.READ_MEDIA_VIDEO || true
adb shell pm grant com.tahiedit.app android.permission.READ_MEDIA_IMAGES || true
adb shell pm grant com.tahiedit.app android.permission.RECORD_AUDIO || true
adb logcat -c

shot() { sleep "${2:-3}"; adb exec-out screencap -p > "shots/$1.png"; }

tap_text() {
  for attempt in 1 2 3; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1 && break
    sleep 2
  done
  local xy
  xy=$(python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
try:
    xml = open("ui.xml", encoding="utf-8").read()
except Exception:
    sys.exit(0)
for node in re.finditer(r'<node [^>]*>', xml):
    n = node.group(0)
    t = re.search(r' text="([^"]*)"', n)
    d = re.search(r' content-desc="([^"]*)"', n)
    if (t and t.group(1) == want) or (d and d.group(1) == want):
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        x1, y1, x2, y2 = map(int, b.groups())
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
  if [ -n "$xy" ]; then adb shell input tap $xy; echo "tapped $1 at $xy"; else echo "not found: $1"; fi
}

adb shell am start -W -n com.tahiedit.app/.MainActivity
shot 01_home 6
tap_text "Modèles"; shot 02_templates
tap_text "Galerie"; shot 03_gallery 5
tap_text "Projets"; shot 04_projects
tap_text "Accueil"; shot 05_home_again 2
tap_text "Montage IA"; shot 06_auto_montage
adb shell input keyevent KEYCODE_BACK
sleep 2

# Open the editor with a video exported by the tests, like "Share > TahiEdit" from the gallery.
ID=$(adb shell content query --uri content://media/external/video/media --projection _id | grep -o '_id=[0-9]*' | tail -1 | cut -d= -f2)
echo "video id: $ID"
adb shell am start -a android.intent.action.SEND -t video/mp4 --eu android.intent.extra.STREAM "content://media/external/video/media/$ID" -n com.tahiedit.app/.MainActivity
shot 07_editor 10
tap_text "Lecture"; shot 08_editor_playing 3
tap_text "Pause"
tap_text "Texte"; shot 09_text_panel 3
tap_text "Valider"; sleep 1
tap_text "Fermer"; sleep 1
tap_text "Autocollants"; shot 10_stickers 3
tap_text "🎉"; sleep 1
tap_text "Valider"; sleep 1
tap_text "Fermer"; sleep 1
tap_text "IA"; shot 11_ai_panel 3
tap_text "Valider"; sleep 1
tap_text "Format"; shot 12_format 2
tap_text "16:9"; shot 13_format_16_9 4
tap_text "Valider"; sleep 1
tap_text "Audio"; shot 14_audio 2
tap_text "Valider"; sleep 1
tap_text "Exporter"; shot 15_export_sheet 3
tap_text "Exporter et enregistrer dans la galerie"; shot 16_exporting 6
shot 17_export_done 40
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell input keyevent KEYCODE_BACK
shot 18_back_home 4

adb logcat -d > logcat.txt
if grep -q "FATAL EXCEPTION" logcat.txt; then
  echo "App crashed:"; grep -A 30 "FATAL EXCEPTION" logcat.txt | head -60
  echo 1 > crash_status.txt
else
  echo 0 > crash_status.txt
fi
exit 0
