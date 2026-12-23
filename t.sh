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
    if re.search(r'(text|content-desc)="[^"]*'+sys.argv[2],n):
        a=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]+)"',n).group(1)))); print('@@ tap',sys.argv[2],a); subprocess.run(['adb','shell','input','tap',str((a[0]+a[2])//2),str((a[1]+a[3])//2)]); break
else: print('@@ NOT FOUND',sys.argv[2])
PY
}
# the guard, as on his phone
adb shell settings put secure enabled_accessibility_services $P/com.uziel.robot.Guard; adb shell settings put secure accessibility_enabled 1; sleep 5
adb shell dpm set-active-admin $P/com.uziel.robot.AdminReceiver
adb shell am start -n $P/com.uziel.robot.MasnenActivity; sleep 8; snap 01offer
tap out/01offer.xml "הפעל"; sleep 5; snap 02role
adb shell cmd role add-role-holder android.app.role.BROWSER $P
go(){ adb shell am start -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d "$1"; sleep ${3:-14}; snap $2; }
close(){ tap out/$1.xml "סגור"; sleep 3; }
go "https://www.gov.il/he" 01gov 30; close 01gov
go "https://www.btl.gov.il/" 02btl 22
go "https://www.gov.il/he/service/israel-tax-refund" 03gov 25
go "https://www.taasuka.gov.il/" 04taasuka 22; close 04taasuka
go "https://www.misim.gov.il/" 05misim 20
go "https://example.org/" 06ex 12
go "https://www.iana.org/" 07iana 12
adb shell input keyevent 4; sleep 3; snap 08back
echo "@@ --- old way"; curl -s -m 20 -A "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36" -o /dev/null -w '@@ curl gov %{http_code} %{time_total}\n' https://www.gov.il/he
adb logcat -d | grep -iE 'chromium|cr_' | tail -25 | sed 's/^/@@ /'
adb logcat -d | grep -E 'FATAL|E AndroidRuntime' | head -30 | sed 's/^/@@ /'
adb shell run-as $P cat shared_prefs/masnen.xml | grep -o 'קישור חסום[^&]*' | sed 's/^/@@ log /'
true
