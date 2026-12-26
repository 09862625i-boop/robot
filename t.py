import subprocess,time,re
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True).stdout.strip()
sh=lambda c:adb('shell',c)
P='com.uziel.masnen';D=f'/data/data/{P}/shared_prefs'
def shot(n): open(f'shot-{n}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
def ui():
    sh('uiautomator dump /sdcard/u.xml');return sh('cat /sdcard/u.xml')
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
def prefs(parts=(),gai=None,extra=''):
    sh(f'am force-stop {P}')
    st=lambda n,v:f'<set name="{n}">'+''.join(f'<string>{i}</string>' for i in v)+'</set>'
    x="<?xml version='1.0' encoding='utf-8'?><map><boolean name=\"init\" value=\"true\"/><int name=\"seenVer\" value=\"201\"/>"+st('blocked',[])+st('parts',parts)+(st('gaiAllowed',gai) if gai is not None else '')+extra+'</map>'
    open('p.xml','w').write(x);adb('push','p.xml','/data/local/tmp/p.xml')
    sh(f"mkdir -p {D}; cp /data/local/tmp/p.xml {D}/masnen.xml; chown -R $(stat -c %u:%g /data/data/{P}) {D}; restorecon -R {D}")
    sh('settings delete secure enabled_accessibility_services');time.sleep(1);sh(f'settings put secure enabled_accessibility_services {P}/com.uziel.robot.Guard');sh('settings put secure accessibility_enabled 1');time.sleep(6)
for f in ('201','gai202','claude','tabs'): print(adb('install','-g',f'm/{f}.apk'))
print('QUERIES',sh('dumpsys package queries | grep -A3 -E "com.uziel.(claude|googleai)"')[:900])
sh(f'cmd notification allow_listener {P}/com.uziel.robot.NotifGuard')

G='com.uziel.googleai'
def gai(): sh('input keyevent 3');sh(f'am force-stop {G}');sh(f'am start -n {G}/com.uziel.robot.ClaudeActivity');time.sleep(15)

L=lambda:(print(sh('logcat -d -s FAKE:I | grep BLOCK')),sh('logcat -c'))
prefs();gai()
for n,x in (('all',100),('images',155),('videos',223),('news',287)):
    sh(f'input tap {x} 227');time.sleep(7);print(n);L();tap('חזרה');time.sleep(8)
prefs(gai=['ai','news']);gai();sh('input tap 287 227');time.sleep(9);shot('newstab');ck('News tab opens','מוגן' not in ui());L()
prefs(gai=['ai','images']);gai();sh('input tap 155 227');time.sleep(9);shot('img');ck('Images tab opens','מוגן' not in ui());L()
prefs(gai=['ai','videos']);gai();sh('input tap 223 227');time.sleep(9);shot('vid');ck('Videos tab opens','מוגן' not in ui());L()
prefs(gai=['ai','all']);gai();sh('input tap 100 227');time.sleep(9);shot('allt');ck('All tab opens','מוגן' not in ui())
prefs();gai();shot('ai');ck('strict again','מוגן' not in ui());sh('input tap 287 227');time.sleep(7);ck('strict: news blocked','מוגן' in ui())
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad)
