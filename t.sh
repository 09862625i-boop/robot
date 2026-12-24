set -x
mkdir -p out; P=com.uziel.masnen; L=$P/com.uziel.robot.LinkActivity
adb root; sleep 4; adb wait-for-device
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
snap(){ adb exec-out screencap -p > out/$1.png; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml out/$1.xml; echo "@@ $1 TOP: $(adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity')"; python3 - out/$1.xml <<'PY'
import re,sys
try: s=open(sys.argv[1],encoding='utf-8').read()
except Exception as e: print('no xml'); sys.exit()
print('@@   ', [t for t in re.findall(r'text="([^"]+)"',s)][:9])
PY
}
tap(){ python3 - "$1" "$2" <<'PY'
import re,sys,subprocess
s=open(sys.argv[1],encoding='utf-8').read()
for n in [x for x in re.findall(r'<node [^>]*>',s) if '[0,0][0,0]' not in x][::-1]:
    if re.search(sys.argv[2], (re.search(r' text="([^"]*)"',n) or [0,''])[1]):
        a=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]+)"',n).group(1)))); print('@@ tap',sys.argv[2],a); subprocess.run(['adb','shell','input','tap',str((a[0]+a[2])//2),str((a[1]+a[3])//2)]); break
else: print('@@ NOT FOUND',sys.argv[2])
PY
}
touch nobox; (node srv.js >/dev/null 2>&1 & echo $! > srv.pid); sleep 1
adb shell settings put secure enabled_accessibility_services $P/com.uziel.robot.Guard; adb shell settings put secure accessibility_enabled 1; sleep 4
adb shell dpm set-active-admin $P/com.uziel.robot.AdminReceiver; sleep 2
adb shell am start -n $P/com.uziel.robot.RemoteActivity; sleep 8; snap 01nobox; rm nobox
C=$(adb shell cat /data/data/$P/shared_prefs/masnen.xml | grep -o 'pcCode">[0-9]*' | grep -o '[0-9]*$'); echo "@@ code digits: ${#C}"
sleep 9; snap 02empty; tap out/02empty.xml "חיבור מחשב"; sleep 2; snap 03code; adb shell input keyevent 4
timeout 30 node pc.mjs $C report 1; timeout 30 node pc.mjs $C visits; sleep 17; snap 04list
tap out/04list.xml "^.* אירועים"; sleep 2; snap 05events; adb shell input keyevent 4; sleep 1
B="$(python3 -c "print('x')")"; tap out/04list.xml "aaaa"; adb shell input tap 750 720; sleep 5; snap 06visits; adb shell input keyevent 4; sleep 1
python3 - out/04list.xml > b.txt <<'PY'
import re,sys
for n in re.findall(r'<node [^>]*>',open(sys.argv[1],encoding='utf-8').read()):
    t=re.search(r' text="([^"]*)"',n).group(1); b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]+)"',n).group(1))))
    for k,w in (('V','לאן נכנסו'),('E','אירועים'),('D','מחק יומן')):
        if w in t: print(k,(b[0]+b[2])//2,(b[1]+b[3])//2)
PY
t1(){ adb shell input tap $(grep -m1 "^$1" b.txt | cut -d' ' -f2-); }
t1 V; sleep 5; snap 07visits; adb shell input keyevent 4; sleep 1; t1 E; sleep 2; snap 08events; adb shell input keyevent 4; sleep 1
timeout 30 node pc.mjs $C ids; t1 D; sleep 2; snap 09delete; tap out/09delete.xml "^מחק$"; sleep 7; timeout 30 node pc.mjs $C ids; t1 V; sleep 5; snap 10after; adb shell input keyevent 4; t1 E; sleep 2; snap 11after
adb shell am force-stop $P; adb shell am start -n $P/com.uziel.robot.MasnenActivity --ez menu true; sleep 6; snap 12welcome
adb logcat -d | grep -E 'FATAL|E AndroidRuntime' | head -20 | sed 's/^/@@ /'
kill $(cat srv.pid); true
