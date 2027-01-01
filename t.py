import re
import subprocess,time,re
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True).stdout.strip()
sh=lambda c:adb('shell',c)
P='com.uziel.masnen';D=f'/data/data/{P}/shared_prefs'
def shot(n): open(f'shot-{n}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
def ui():
    for i in range(6):
        sh('rm -f /sdcard/u.xml');sh('uiautomator dump /sdcard/u.xml');x=sh('cat /sdcard/u.xml 2>/dev/null')
        if '<node' in x: return x
        time.sleep(1)
    return ''
def texts(x): return [t for t in re.findall(r'text="([^"]+)"',x)]
def tap(t):
    x=ui();m=re.search(r'text="(?:'+t+r')"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x,re.I)
    print('tap',t,bool(m),texts(x)[:25],flush=True)
    if not m: return False
    a,b,c,d=map(int,m.groups());sh(f'input tap {(a+c)//2} {(b+d)//2}');return True
ver=lambda:sh(f'dumpsys package {P} | grep -m1 versionCode')
front=lambda:sh('dumpsys activity activities | grep -m1 -i topResumedActivity')
adb('root');time.sleep(4);sh('settings put global hide_error_dialogs 1')


bad=[]
def ck(n,ok,x=''):
    print('PASS' if ok else 'FAIL',n,'' if ok else x,flush=True)
    if not ok: bad.append(n)







P2="com.shemira.kodesh"
print(adb('install','-r','-g','m/shemira.apk')); sh(f'pm clear {P2}'); time.sleep(1)
def crashed():
    lg=adb('logcat','-d','-b','crash'); return 'FATAL EXCEPTION' in lg and P2 in lg, lg
sh('logcat -c')

# --- 1) setup screen shows enrollment, not code-choosing ---
sh(f'am start -n {P2}/com.uziel.robot.MasnenActivity'); time.sleep(6)
x=ui(); t=texts(x); print('SETUP', t[:30], flush=True)
ck('setup shows "רישום המכשיר"', any('רישום המכשיר' in z for z in t), t[:30])
ck('no "בחירת קוד אישי" in sold build', not any('בחירת קוד אישי' in z for z in t), t[:30])
shot('setup')

# --- 2) tap enroll -> plants seeds, shows registration dialog ---
tap('[^"]*רישום המכשיר אצל נופך'); time.sleep(2)
x=ui(); t=texts(x); print('ENROLL', t[:30], flush=True)
ck('enrollment dialog (שליחה בוואטסאפ)', any('וואטסאפ' in z for z in t), t[:30])
shot('enroll')
tap('סגור'); time.sleep(1)

# --- 3) emergency screen: gate state (enrolled now) ---
sh(f'am start -n {P2}/com.uziel.robot.EmergencyActivity'); time.sleep(3)
x=ui(); t=texts(x); print('EMG-A', t[:30], flush=True)
ck('emergency gate shows "התחל המתנה"', any('התחל המתנה' in z for z in t), t[:30])
f=front(); ck('EmergencyActivity is foreground (no finish/crash)', 'EmergencyActivity' in f, f)
shot('emg-a')
tap('[^"]*התחל המתנה[^"]*'); time.sleep(2)
x=ui(); t=texts(x); print('EMG-B', t[:30], flush=True)
ck('countdown state shows "ממתין"/"ביטול"', any('ממתין' in z or 'ביטול' in z for z in t), t[:30])
shot('emg-b')
tap('[^"]*ביטול[^"]*'); time.sleep(1)

# --- 4) block screen carries the visible emergency entry (parochet may be FLAG_SECURE -> check foreground+no crash) ---
sh(f'am start -n {P2}/com.uziel.robot.BlockActivity --es pkg com.android.settings'); time.sleep(4)
f=front(); print('BLOCK front', f, flush=True)
ck('BlockActivity is foreground (no crash)', 'BlockActivity' in f, f)
shot('block')

# --- 5) no crashes anywhere ---
cr,lg=crashed()
ck('no FATAL crash in our app', not cr, lg[-400:] if cr else '')

print('BAD', bad, flush=True)
open('result.txt','a').write('\nSMOKE BAD='+str(bad)+'\n')
