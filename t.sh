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
adb shell input keyevent 4; sleep 1; adb shell dumpsys battery unplug
pw(){ echo "@@ $1 saver=$(adb shell settings get global low_power) real=$(adb shell dumpsys power | grep -m1 mIsPowerSaveMode= ; adb shell dumpsys power | grep -m1 'mBatterySaverEnabled\|Full Enabled\|Is Enabled') const=$(adb shell settings get global battery_saver_constants)"; }
sh(){ adb shell am broadcast -n $P/com.uziel.robot.ShulReceiver -a com.uziel.$1 >/dev/null; sleep 5; }
pw start; sh SHUL_ON; snap 30shul_noperm; pw in_noperm; sh SHUL_OFF; pw out_noperm
adb shell pm grant $P android.permission.WRITE_SECURE_SETTINGS
sh SHUL_ON; snap 31shul; pw in; adb shell dumpsys power | grep -i 'location' | head -3 | sed 's/^/@@ /'; sh SHUL_OFF; pw out
adb shell cmd power set-mode 1; sleep 2; pw byhand; sh SHUL_ON; pw byhand_in; sh SHUL_OFF; pw byhand_out; adb shell cmd power set-mode 0
adb shell am start -n $P/com.uziel.robot.QuickActivity; sleep 4; snap 32quick; adb shell input swipe 500 1500 500 500 300; sleep 2; snap 33quick
adb shell am start -n $P/com.uziel.robot.SettingsActivity; sleep 4; adb shell input swipe 500 1500 500 500 300; sleep 2; snap 34settings
adb shell cmd role add-role-holder android.app.role.BROWSER $P
adb shell am start -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d "https://www.gov.il/he"; sleep 25; snap 35gov
adb logcat -d | grep -E 'FATAL|E AndroidRuntime' | head -30 | sed 's/^/@@ /'
adb shell run-as $P cat shared_prefs/masnen.xml | grep -o 'קישור חסום[^&]*' | sed 's/^/@@ log /'
true
