set -x
CL=com.uziel.claude; MA=com.uziel.masnen
adb install -r /tmp/claude.apk; adb install -r /tmp/masnen.apk
mkdir -p out
snap(){ adb exec-out screencap -p > out/$1.png; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml out/$1.xml 2>/dev/null; echo "@@ $1 : $(python3 - out/$1.xml <<PY
import re,sys
try: s=open(sys.argv[1],encoding='utf-8').read()
except: print('noxml'); raise SystemExit
print([t for t in re.findall(r'text="([^"]+)"',s) if t][:14])
PY
)"; }
tapt(){ python3 - out/$1.xml "$2" <<PY
import re,sys,subprocess
s=open(sys.argv[1],encoding='utf-8').read()
for n in re.findall(r'<node [^>]*>',s):
    m=re.search(r' text="([^"]*)"',n)
    if m and re.search(sys.argv[2],m.group(1)):
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]+)"',n).group(1)))); subprocess.run(['adb','shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)]); print('@@ tapped',sys.argv[2]); break
else: print('@@ NOTFOUND',sys.argv[2])
PY
}
digits(){ for d in $(echo "$1" | grep -o .); do tapt $2 "^$d$"; sleep .25; done; }
adb shell am start -n $CL/com.uziel.robot.ClaudeActivity; sleep 6; snap 01first
# set code 2580 twice
digits 2580 01first; sleep 1; snap 02confirm; digits 2580 02confirm; sleep 2; snap 03set
# leave and reopen -> should lock
adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell am start -n $CL/com.uziel.robot.ClaudeActivity; sleep 3; snap 04reopen
# wrong code once
digits 1111 04reopen; sleep 1; snap 05wrong
# correct
digits 2580 05wrong; sleep 2; snap 06unlocked
echo "@@ secure flag: $(adb shell dumpsys window windows | grep -A30 $CL | grep -m1 -i 'fl=\|flags' )"
# lockout: 5 wrong
adb shell input keyevent KEYCODE_HOME; sleep 1; adb shell am start -n $CL/com.uziel.robot.ClaudeActivity; sleep 3; snap 07relock
for i in 1 2 3 4 5; do digits 1111 07relock; sleep .6; done; sleep 1; snap 08lockout
# change code: tap "החלף קוד"
adb shell am force-stop $CL; adb shell am start -n $CL/com.uziel.robot.ClaudeActivity; sleep 3; snap 09enter
tapt 09enter "החלף קוד"; sleep 1; snap 10old; digits 2580 10old; sleep 1; snap 11new; digits 3690 11new; sleep 1; snap 12new2; digits 3690 12new2; sleep 2; snap 13changed
# verify new code works
adb shell am force-stop $CL; adb shell am start -n $CL/com.uziel.robot.ClaudeActivity; sleep 3; digits 3690 13changed; sleep 2; snap 14newok
# forgot code -> rescue via masnen. first inject a rescue hash into masnen prefs
RH=$(cat /tmp/mh/rh.txt)
adb shell "run-as $MA mkdir -p shared_prefs" 2>/dev/null
adb shell "run-as $MA sh -c 'cat > shared_prefs/masnen.xml <<EOF
<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?>
<map>
<string name=\"rescue\">$RH</string>
</map>
EOF'"
echo "@@ masnen prefs: $(adb shell run-as $MA cat shared_prefs/masnen.xml 2>/dev/null | tr -d '\n' | cut -c1-120)"
adb shell am force-stop $CL; adb shell am start -n $CL/com.uziel.robot.ClaudeActivity; sleep 3; snap 15enter
tapt 15enter "שכחתי"; sleep 1; snap 16rescue
adb shell input tap 540 700; adb shell input text "9999999999"; sleep .5; tapt 16rescue "אישור"; sleep 4; snap 17badrescue
# clear field and type correct rescue
adb shell input keyevent KEYCODE_MOVE_END; for i in $(seq 1 12); do adb shell input keyevent KEYCODE_DEL; done
adb shell input text "1234567890"; sleep .5; tapt 16rescue "אישור"; sleep 5; snap 18rescue_ok
digits 1212 18rescue_ok; sleep 1; snap 19rnew; digits 1212 19rnew; sleep 2; snap 20rdone
adb logcat -d | grep -E 'FATAL|E AndroidRuntime' | head -20 | sed 's/^/@@ /'
true
