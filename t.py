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
T='com.fake.tabs';log=lambda:sh('logcat -d -s FAKE:I | grep -o "TAB[0-9]" | tr "\\n" " "')
def tabs(a=''): sh(f'am force-stop {T}');sh('logcat -c');sh(f'am start -n {T}/com.whatsapp.Main {a}');time.sleep(4)
prefs([T+'|w:חדשות',T+'|notifs'])
tabs();tap('סרטונים');time.sleep(3);l=log();ck('other tab stays open',l.strip().endswith('TAB2'),l)
tap('חדשות');time.sleep(4);l=log();print(l);ck('blocked tab goes back',l.strip().endswith('TAB2') and T in front(),l+front())
tabs('--ei tab 1');time.sleep(4);ck('opened on the blocked tab: left',T not in front() or 'BlockActivity' in front(),front())
tabs('--ei tab 1 --ez stuck true');time.sleep(6);ck('no way back: parochet','BlockActivity' in front(),front());shot('stuck')
sh('input keyevent 3');sh(f'am broadcast -a msg -n {T}/com.whatsapp.R1');time.sleep(3);ck('notifications of this app hidden','NotificationRecord' not in sh(f'dumpsys notification --noredact | grep "NotificationRecord.*{T}"'))
prefs();tabs();tap('חדשות');time.sleep(3);l=log();ck('not blocked: stays',l.strip().endswith('TAB1'),l)
sh(f'am broadcast -a msg -n {T}/com.whatsapp.R1');time.sleep(3);ck('not blocked: notification shown','NotificationRecord' in sh(f'dumpsys notification --noredact | grep "NotificationRecord.*{T}"'))
G='com.uziel.googleai'
def gai(): sh(f'am force-stop {G}');sh(f'am start -n {G}/com.uziel.robot.ClaudeActivity');time.sleep(15)
gai();shot('g-ai');x=ui();print('AI',texts(x)[:40]);ck('ai open by default','המכשיר הזה מוגן' not in x)
prefs(gai=['news','links']);gai();shot('g-news');x=ui();print('NEWS',texts(x)[:60]);ck('news open','המכשיר הזה מוגן' not in x)
m=re.findall(r'text="([^"]{25,})"[^>]*?clickable="true"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x);print('links',m[:5])
c=[i for i in m if 150<int(i[2])<540]
if c: a=c[0];sh(f'input tap {(int(a[1])+int(a[3]))//2} {(int(a[2])+int(a[4]))//2}');time.sleep(12);print('LINK',front());shot('g-link');ck('article opens in the filtered window','LinkActivity' in front(),front());print(texts(ui())[:10])
prefs(gai=['news']);sh('input keyevent 4');gai();time.sleep(2);x=ui();c=[i for i in re.findall(r'text="([^"]{25,})"[^>]*?clickable="true"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x) if 150<int(i[2])<540]
if c: a=c[0];sh(f'input tap {(int(a[1])+int(a[3]))//2} {(int(a[2])+int(a[4]))//2}');time.sleep(10);x=ui();shot('g-nolink');ck('links closed: blocked page','מוגן' in x,texts(x)[:10]);tap('חזרה');time.sleep(8);ck('back to news','מוגן' not in ui())
prefs(gai=['ai']);time.sleep(2);sh(f'am start -n {G}/com.uziel.robot.ClaudeActivity');time.sleep(6);x=ui();shot('g-live');ck('closing news works while open','מוגן' in x,texts(x)[:10])
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad)
