set +e
CL=com.uziel.claude; MA=com.uziel.masnen; RH=$(cat /tmp/mh/rh.txt)
adb install -r /tmp/masnen.apk
# prove FLAG_SECURE is set on the real build
adb install -r /tmp/claude-secure.apk
adb shell am start -n com.uziel.claude/com.uziel.robot.ClaudeActivity >/dev/null; sleep 4
echo "@@ SECURE-FLAG: $(adb shell dumpsys window windows | grep -i -m1 secure | tr -s ' ')"
adb shell am force-stop com.uziel.claude; adb uninstall com.uziel.claude >/dev/null
# now the test build (no FLAG_SECURE) for the UI flow
adb install -r /tmp/claude.apk
mkdir -p out
# give masnen an emergency code (rescue) for the "forgot" test
adb shell "run-as $MA sh -c 'mkdir -p shared_prefs; printf \"%s\" \"<?xml version=1.0 encoding=utf-8 standalone=yes ?><map><string name=rescue>$RH</string></map>\" > shared_prefs/masnen.xml'"
echo "@@ masnen rescue set: $(adb shell run-as $MA cat shared_prefs/masnen.xml 2>/dev/null | grep -o rescue | head -1)"
dump(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml out/$1.xml 2>/dev/null; }
texts(){ dump $1; python3 - out/$1.xml <<PY
import re,sys
try:s=open(sys.argv[1],encoding='utf-8').read()
except:print('NOXML');raise SystemExit
L=[t for t in re.findall(r'text="([^"]+)"',s)]
lock=[t for t in L if any(k in t for k in ['הזן קוד','קביעת קוד','אישור הקוד','קוד חדש','הקוד הנוכחי','שכחתי קוד','ניסיונות','המתן','לא זהים','שגוי','בודק'])]
print('@@ '+sys.argv[1]+' LOCKED='+('YES' if any(k in ' '.join(L) for k in ['הזן קוד','קביעת קוד','הקוד הנוכחי','קוד חדש','שכחתי קוד']) else 'NO')+' | '+str(lock)[:200])
PY
}
tapt(){ dump $1; python3 - out/$1.xml "$2" <<PY
import re,sys,subprocess
s=open(sys.argv[1],encoding='utf-8').read()
for n in re.findall(r'<node [^>]*>',s):
    m=re.search(r' text="([^"]*)"',n)
    if m and re.search(sys.argv[2],m.group(1)):
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]+)"',n).group(1)))); subprocess.run(['adb','shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)]);print('@@ tap ok',sys.argv[2]);break
else:print('@@ TAP-NOTFOUND',sys.argv[2])
PY
}
code(){ dump _k; for d in $(echo "$1" | grep -o .); do python3 - out/_k.xml "$d" <<PY
import re,sys,subprocess
s=open(sys.argv[1],encoding='utf-8').read()
best=None
for n in re.findall(r'<node [^>]*>',s):
    m=re.search(r' text="([^"]*)"',n)
    if m and m.group(1)==sys.argv[2]:
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]+)"',n).group(1))));best=((b[0]+b[2])//2,(b[1]+b[3])//2)
if best:subprocess.run(['adb','shell','input','tap',str(best[0]),str(best[1])]);print('@@ key',sys.argv[2],'ok')
else:print('@@ KEY-MISSING',sys.argv[2])
PY
sleep .3; done; }
hash(){ adb shell run-as $CL cat shared_prefs/claudeLock.xml 2>/dev/null | grep -o 'name="hash">[0-9a-f]*' | cut -c13-20; }
open_(){ adb shell am start -n $CL/com.uziel.robot.ClaudeActivity >/dev/null; sleep 3; }

adb shell am start -n $CL/com.uziel.robot.ClaudeActivity >/dev/null; sleep 6; texts 01first
code 2580; sleep 1; texts 02confirm; code 2580; sleep 2; texts 03set; echo "@@ hash after set: $(hash)"
# <1 min reopen: should stay unlocked
adb shell input keyevent KEYCODE_HOME; sleep 2; open_; texts 04quickreopen
# force a long-away: set away flag by force-stop (cold start always locks)
adb shell am force-stop $CL; open_; texts 05coldlock
code 1111; sleep 1; texts 06afterwrong; code 2580; sleep 2; texts 07unlocked
echo "@@ secure: $(adb shell dumpsys window windows | grep -m1 -i 'SECURE')"
# 5 wrong -> lockout
adb shell am force-stop $CL; open_
for i in 1 2 3 4 5; do code 1111; sleep .5; done; sleep 1; texts 08lockout
# change code (needs old) 2580 -> 7093 (has 0)
adb shell am force-stop $CL; open_; texts 09enter; tapt 09enter "החלף קוד"; sleep 1; texts 10old; code 2580; sleep 1; texts 11new; code 7093; sleep 1; texts 12new2; code 7093; sleep 2; echo "@@ hash after change: $(hash)"
adb shell am force-stop $CL; open_; code 7093; sleep 2; texts 13newok
# forgot -> rescue
adb shell am force-stop $CL; open_; tapt 13newok "שכחתי"; sleep 1; texts 14rescue
adb shell input tap 540 760; adb shell input text "9999999999"; sleep .4; tapt 14rescue "אישור"; sleep 4; texts 15badrescue
for i in $(seq 1 12); do adb shell input keyevent KEYCODE_DEL; done; adb shell input text "1234567890"; sleep .4; tapt 14rescue "אישור"; sleep 5; texts 16goodrescue
code 1212; sleep 1; code 1212; sleep 2; echo "@@ hash after rescue reset: $(hash)"; texts 17done
adb logcat -d | grep -E 'FATAL|E AndroidRuntime' | head | sed 's/^/@@ /'
true
