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
    def ok(v):
        if v is None: return False
        if want.startswith("re:"): return re.fullmatch(want[3:], v) is not None
        return v == want
    if ok(t and t.group(1)) or ok(d and d.group(1)):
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
tap_text "Valider"; sleep 1
tap_text "IA"; shot 11_ai_panel 3
tap_text "Valider"; sleep 1
tap_text "Audio"; shot 12_audio 2
tap_text "Valider"; sleep 1
adb shell input swipe 900 2217 100 2217 300; sleep 1
tap_text "Format"; sleep 1; tap_text "16:9"; sleep 1; tap_text "Valider"; sleep 1
tap_text "Arrière-plan"; sleep 1; tap_text "Flou"; shot 12b_canvas_blur 6
tap_text "Valider"; sleep 1
tap_text "Plein écran"; shot 12c_fullscreen 2
tap_text "Quitter le plein écran"; sleep 1
# Select the clip on the timeline (its label shows the clip duration, e.g. 0:09.0).
# Select the first clip: it starts at the playhead (screen centre), on the video track.
adb shell input tap 800 1940; shot 13_clip_selected 2
tap_text "Filtres"; shot 14_filters 4
tap_text "Cinéma"; shot 15_filter_cinema 4
tap_text "Valider"; sleep 1
tap_text "Réglages"; shot 16_adjust 2
tap_text "Valider"; sleep 1
tap_text "Vitesse"; shot 17_speed 2
tap_text "2.0x"; shot 18_speed_2x 4
tap_text "Valider"; sleep 1
tap_text "Image clé"; shot 19a_keyframe 2
tap_text "Diviser"; shot 19_split 3
tap_text "Fermer"; sleep 1
tap_text "Exporter"; shot 20_export_sheet 3
tap_text "Exporter et enregistrer dans la galerie"; shot 21_exporting 6
shot 22_export_done 45
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell input keyevent KEYCODE_BACK
shot 23_back_home 4
tap_text "Thème"; shot 24_home_light 3

adb logcat -d > logcat.txt
if grep -q "FATAL EXCEPTION" logcat.txt; then
  echo "App crashed:"; grep -A 30 "FATAL EXCEPTION" logcat.txt | head -60
  echo 1 > crash_status.txt
else
  echo 0 > crash_status.txt
fi
# Print small JPEG copies of the screenshots in the log (artifacts may not be reachable everywhere).
python3 -m pip install --quiet pillow >/dev/null 2>&1 || true
python3 - <<'PY' || true
import base64, glob, io, os
from PIL import Image
for f in sorted(glob.glob("shots/*.png")):
    try:
        im = Image.open(f).convert("RGB")
        im.thumbnail((360, 800))
        buf = io.BytesIO(); im.save(buf, "JPEG", quality=60)
        print("SHOT-BEGIN " + os.path.basename(f))
        b = base64.b64encode(buf.getvalue()).decode()
        for i in range(0, len(b), 3000):
            print("SHOT-DATA " + b[i:i+3000])
        print("SHOT-END")
    except Exception as e:
        print("shot error", f, e)
PY
exit 0
