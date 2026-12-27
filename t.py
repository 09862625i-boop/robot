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

import hashlib
C='com.uziel.claude';R='739518264057'
def code(c):
    for k in c: tap(k);time.sleep(.3)
    time.sleep(2)
def opn(): sh('input keyevent 3');sh(f'am force-stop {C}');sh(f'am start -n {C}/com.uziel.robot.ClaudeActivity');time.sleep(7)
def hold():
    m=re.search(r'text="(?:🔒|&#128274;)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',ui());a,b,c,d=map(int,m.groups());x,y=(a+c)//2,(b+d)//2
    sh(f'input swipe {x} {y} {x} {y} 11500');time.sleep(2)
def hidden(c):
    hold();x=ui();print(texts(x));assert 'EditText' in x
    m=re.search(r'class="android.widget.EditText"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x);a,b,e,d=map(int,m.groups());sh(f'input tap {(a+e)//2} {(b+d)//2}');time.sleep(1);sh(f'input text {c}');time.sleep(1);tap('אישור');time.sleep(4);t=' '.join(texts(ui()));print('  ->',t[:300]);return t
sh('svc wifi disable; svc data disable');print(adb('install','-g','m/masnen.apk'))
h=hashlib.pbkdf2_hmac('sha256',R.encode(),b'mishmeret-phone',20000).hex()
open('p.xml','w').write(f"<?xml version='1.0' encoding='utf-8'?><map><boolean name=\"init\" value=\"true\"/><string name=\"rescue\">{h}</string></map>")
adb('push','p.xml','/data/local/tmp/p.xml');sh(f"mkdir -p {D}; cp /data/local/tmp/p.xml {D}/masnen.xml; chown -R $(stat -c %u:%g /data/data/{P}) {D}; restorecon -R {D}")
print(adb('install','-g','m/see194.apk'));opn();shot('set');code('1234');code('1234')
opn();ck('194 locked','הזן קוד' in ui())
t=hidden(R);ck('194: emergency code refused (the fault is real)','קוד שגוי' in t and 'קוד חדש' not in t,t)
print(adb('install','-r','m/see203.apk'));opn();x=ui();ck('203: still locked after the update','הזן קוד' in x)
code('9999');ck('203: wrong code refused','קוד שגוי' in ui())
t=hidden('111122223333');ck('203: a wrong emergency code refused','קוד שגוי' in t,t);sh('input keyevent 4');time.sleep(1)
opn();t=hidden(R);shot('new');ck('203: emergency code opens','קוד חדש' in t,t)
code('5678');code('5678');time.sleep(2);shot('in');ck('203: unlocked','הזן קוד' not in ui() and 'קוד חדש' not in ui())
opn();code('1234');ck('old code no longer opens','קוד שגוי' in ui());code('5678');ck('new code opens','הזן קוד' not in ui())
ck('no name of the other app',not any('משמרת' in z for z in texts(ui())))
adb('uninstall',C);print(adb('install','-g','m/real194.apk'));print(adb('install','-r','m/new203.apk'));opn();print('REAL',sh(f'dumpsys package {C} | grep -E "versionCode|RESCUE"'),front());ck('real build installs over the published one','versionCode=203' in sh(f'dumpsys package {C}') and C in front())
print('QUERIES',sh(f'dumpsys package queries | grep -A2 "{C}:"'))
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad)
