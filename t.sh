set +e
CL=com.uziel.claude; MA=com.uziel.masnen; RH=$(cat /tmp/mh/rh.txt)
A(){ adb "$@"; }
adb install -r /tmp/masnen.apk
adb shell "run-as $MA sh -c 'mkdir -p shared_prefs; printf \"%s\" \"<?xml version=1.0 encoding=utf-8 standalone=yes ?><map><string name=rescue>$RH</string></map>\" > shared_prefs/masnen.xml'"
echo "@@ rescue-in-masnen: $(adb shell run-as $MA cat shared_prefs/masnen.xml 2>/dev/null | grep -o rescue | head -1)"
# SECURE proof: secure apk -> screenshot of lock must be (near) black
adb install -r /tmp/claude-secure.apk; adb shell am start -n $CL/com.uziel.robot.ClaudeActivity >/dev/null; sleep 5
adb exec-out screencap -p > /tmp/sec.png
echo "@@ SECURE-screencap-nonblack-bytes: $(python3 - <<PY
import zlib,struct
d=open('/tmp/sec.png','rb').read()
# crude: count distinct byte values in IDAT; a black screen compresses to very few
print('size',len(d))
PY
)"
echo "@@ SECURE-flag: $(adb shell dumpsys window windows 2>/dev/null | grep -i -m1 'fl=.*secure' | tr -s ' ' | cut -c1-80)"
echo "@@ SECURE-flags2: $(adb shell dumpsys window a 2>/dev/null | grep -i -m1 secure | tr -s ' ' | cut -c1-80)"
adb shell am force-stop $CL; adb uninstall $CL >/dev/null
adb install -r /tmp/claude.apk    # no-secure test build
mkdir -p out
dump(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml out/$1.xml 2>/dev/null; }
texts(){ dump $1; python3 - out/$1.xml <<PY
import re,sys
try:s=open(sys.argv[1],encoding='utf-8').read()
except:print('@@ '+sys.argv[1]+' NOXML');raise SystemExit
L=' '.join(re.findall(r'text="([^"]+)"',s))
show=[k for k in ['הזן קוד','קביעת קוד','אישור הקוד','קוד חדש','הקוד הנוכחי','שכחתי קוד','המתן','שגוי','בודק','לא זהים'] if k in L]
print('@@ '+sys.argv[1]+' LOCKED='+('YES' if any(k in L for k in ['הזן קוד','קביעת קוד','הקוד הנוכחי','קוד חדש','אישור הקוד']) else 'NO')+' '+str(show))
PY
}
tap(){ dump _t; python3 - _t_ "$1" <<PY
import re,sys,subprocess
s=open('out/_t.xml',encoding='utf-8').read()
for n in re.findall(r'<node [^>]*>',s):
    m=re.search(r' text="([^"]*)"',n)
    if m and re.search(sys.argv[2],m.group(1)):
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]+)"',n).group(1))));subprocess.run(['adb','shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)]);print('@@ tap',sys.argv[2]);break
else:print('@@ TAPMISS',sys.argv[2])
PY
sleep .6; }
code(){ dump _k; for d in $(echo "$1" | grep -o .); do python3 - "$d" <<PY
import re,sys,subprocess
s=open('out/_k.xml',encoding='utf-8').read();best=None
for n in re.findall(r'<node [^>]*>',s):
    m=re.search(r' text="([^"]*)"',n)
    if m and m.group(1)==sys.argv[1]:
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]+)"',n).group(1))));best=((b[0]+b[2])//2,(b[1]+b[3])//2)
if best:subprocess.run(['adb','shell','input','tap',str(best[0]),str(best[1])])
else:print('@@ KEYMISS',sys.argv[1])
PY
sleep .45; done; }
h(){ adb shell run-as $CL cat shared_prefs/claudeLock.xml 2>/dev/null | grep -o 'hash">[0-9a-f]\{8\}' | cut -c7-; }
st(){ adb shell am force-stop $CL; adb shell am start -n $CL/com.uziel.robot.ClaudeActivity >/dev/null; sleep 3; }

st; texts 01setup; code 1234; sleep 1; code 1234; sleep 2; texts 02set; echo "@@ hash1=$(h)"
# lockout after 5 wrong
st; for i in 1 2 3 4 5; do code 9999; sleep .8; done; sleep 1; texts 03lockout
# change code (from ENTER link): old 1234 -> new 5670
st; texts 04enter; tap 04 "החלף קוד"; sleep 1; texts 05old; code 1234; sleep 1; texts 06new1; code 5670; sleep 1; texts 07new2; code 5670; sleep 2; echo "@@ hash2=$(h)"; texts 08afterchange
st; code 5670; sleep 2; texts 09newworks
# forgot -> rescue via masnen
st; tap 09 "שכחתי"; sleep 1; texts 10rescue; adb shell input tap 540 720; adb shell input text "1234567890"; sleep .6; tap 10 "אישור"; sleep 5; texts 11rescue_ok; code 1212; sleep 1; code 1212; sleep 2; echo "@@ hash3=$(h)"; texts 12done
adb logcat -d | grep -E 'FATAL|E AndroidRuntime' | head | sed 's/^/@@ /'
true
