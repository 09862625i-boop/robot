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
print("install", adb('install','-r','-g','m/shemira.apk'))
sh(f'pm clear {P2}'); time.sleep(1)
sh(f'am start -n {P2}/com.uziel.robot.MasnenActivity'); time.sleep(6)
x=ui(); t=texts(x); print('SCREEN', t[:40])
ck('first screen asks to choose a personal code', any('בחירת קוד' in z for z in t), [z for z in t if 'קוד' in z][:6])
ck('the grant steps are also shown', any('נגישות' in z for z in t) or any('מחיקה' in z for z in t), t[:40])
pf = sh(f'cat /data/data/{P2}/shared_prefs/masnen.xml 2>/dev/null')
ck('no personal code stored yet on a fresh install', 'hash2' not in pf, pf[-160:])
shot('setup')
# the seal/parochet must NOT lock the phone before a code exists (setupDone=false)
sh('input keyevent KEYCODE_HOME'); time.sleep(2); sh(f'am start -n {P2}/com.uziel.robot.MasnenActivity'); time.sleep(3)
top=sh('dumpsys activity activities | grep -m1 topResumedActivity'); print('top', top[-80:])
# the baked update channel is the product one (shemira), never the personal masnen channel
import subprocess
dump=subprocess.run(['/home/claude/sdk/build-tools/'+sorted(__import__('os').listdir('/home/claude/sdk/build-tools'))[-1]+'/aapt','dump','badging','m/shemira.apk'],capture_output=True,text=True).stdout
ck('app id is the clean product id, not uziel', "name='com.shemira.kodesh'" in dump, dump[:60])
print('BAD', bad)
