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

CP=f'/data/data/{C}/shared_prefs/claudeLock.xml'
hsh=lambda:(re.findall(r'name="hash">([0-9a-f]+)',sh(f'cat {CP}')) or ['none'])[0][:12]
K={}
def learn():
    x=ui()
    for m in re.finditer(r'text="(\d|&#128274;|🔒)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x):
        a,b,c,d=map(int,m.groups()[1:]);K[m[1]]=((a+c)//2,(b+d)//2)
def bl(c):
    for k in c: sh('input tap %d %d'%K[k]);time.sleep(.4)
    time.sleep(2)
LK=lambda:[K[k] for k in K if not k.isdigit()][0]
OK=[]
def run(apk,name,warm):
    adb('uninstall',C);print(adb('install','-g',f'm/{apk}.apk'))
    sh(f'am force-stop {P}')
    if warm: sh(f'am start -n {P}/com.uziel.robot.MasnenActivity');time.sleep(5)
    opn();bl('1234');bl('1234');a=hsh();opn()
    x,y=LK();sh(f'input swipe {x} {y} {x} {y} 11500');time.sleep(2)
    if not OK: 
        u=ui();m=re.search(r'class="android.widget.EditText"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',u);p=list(map(int,m.groups()));OK.append(((p[0]+p[2])//2,(p[1]+p[3])//2))
        m=re.search(r'text="אישור"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',u);p=list(map(int,m.groups()));OK.append(((p[0]+p[2])//2,(p[1]+p[3])//2))
    sh('input tap %d %d'%OK[0]);time.sleep(1);sh(f'input text {R}');time.sleep(1);sh('input tap %d %d'%OK[1]);time.sleep(5)
    bl('5678');bl('5678');b=hsh();print('hash',a,b);ck(f'{name}: emergency code lets him set a new code',a!='none' and b!=a)
print(adb('install','-g','m/see203.apk'));opn();learn();print(K)
run('see203','learn',False)
for w in (False,True): run('real194',f'published 194, filter running={w}',w); run('new203',f'new 203, filter running={w}',w)
print('BAD',bad)
