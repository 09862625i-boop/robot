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
sh(f'am start -n {P2}/com.uziel.robot.MasnenActivity'); time.sleep(6)
for _ in range(8): sh('input swipe 160 560 160 120'); time.sleep(.4)
time.sleep(1); x=ui(); t=texts(x); print('BOTTOM', [z for z in t if any(k in z for k in ('נופך','תמיכה','058'))] or t[-10:])
ck('marketing credit shown after scroll', any('משווקת על ידי אתר נופך' in z for z in t), [z for z in t if 'נופך' in z])
ck('support phone shown', any('058-723-6165' in z for z in t), [z for z in t if '058' in z])
# QR imageview present in hierarchy
ck('QR image present', 'ImageView' in x and x.count('ImageView')>=1, 'imgs='+str(x.count('ImageView')))
shot('bottom')
print('BAD', bad)
