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
for n in re.findall(r'<node [^>]*>',s):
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
tap out/02role.xml "משמרת הקודש"; sleep 2; snap 03role; tap out/03role.xml "Set as default"; sleep 3; snap 04after
echo "@@ holder: $(adb shell cmd role get-role-holders android.app.role.BROWSER)"
adb shell cmd role add-role-holder android.app.role.BROWSER $P; echo "@@ holder: $(adb shell cmd role get-role-holders android.app.role.BROWSER)"
go(){ adb shell am start -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d "$1"; sleep ${3:-14}; snap $2; }
go "http://example.com" 10example 16
tap out/10example.xml "Learn more"; sleep 2; snap 11otherSite
go "https://www.wikipedia.org/" 12wiki; tap out/12wiki.xml "English"; sleep 9; snap 13sameSite
go "https://www.youtube.com/watch?v=1" 20youtube 5
go "https://www.google.com/search?q=abc" 21google 5
go "https://nudity.testcategory.com/" 22adult 8
go "https://httpbin.org/redirect-to?url=https%3A%2F%2Fwww.iana.org%2F" 30redirect 18
go "https://www.google.com/url?q=https://example.org/" 31wrapped 14
go "https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf" 32pdf 14
go "https://httpbin.org/forms/post" 33form 14
go "https://www.gov.il/he/departments/israel_tax_authority/govil-landing-page" 40gov 22
go "https://no-such-host-zz9.co.il/" 41nohost 10
adb shell svc wifi disable; adb shell svc data disable; sleep 3; go "https://www.iana.com/" 42offline 18
adb logcat -d | grep -E 'AndroidRuntime|FATAL' | head -30 | sed 's/^/@@ /'
adb shell run-as $P cat shared_prefs/masnen.xml | grep -o 'קישור חסום[^&]*' | sed 's/^/@@ log /'
true
