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



W='com.whatsapp'
def prefs(extra=''):
    sh(f'am force-stop {P}');open('p.xml','w').write("<?xml version='1.0' encoding='utf-8'?><map><boolean name=\"init\" value=\"true\"/><int name=\"seenVer\" value=\"206\"/><boolean name=\"linksAsked\" value=\"true\"/><string name=\"codeHash\">x</string>"+extra+'</map>');adb('push','p.xml','/data/local/tmp/p.xml')
    sh(f"mkdir -p {D}; cp /data/local/tmp/p.xml {D}/masnen.xml; chown -R $(stat -c %u:%g /data/data/{P}) {D}; restorecon -R {D}")
    sh('settings delete secure enabled_accessibility_services');time.sleep(1);sh(f'settings put secure enabled_accessibility_services {P}/com.uziel.robot.Guard');sh('settings put secure accessibility_enabled 1');time.sleep(6)
    sh(f'cmd notification disallow_listener {P}/com.uziel.robot.NotifGuard');sh(f'cmd notification allow_listener {P}/com.uziel.robot.NotifGuard');time.sleep(3)
print(adb('install','-g','m/207.apk'),adb('install','-g','m/wa.apk'))
sh(f'dpm set-active-admin {P}/com.uziel.robot.AdminReceiver')
start=lambda:sh(f'am start -n {W}/com.whatsapp.Main')
home=lambda:(sh('input keyevent 3'),time.sleep(1))
def note(): return 'NotificationRecord' in sh(f'dumpsys notification --noredact | grep "NotificationRecord.*{W}"')
def app(): home();sh(f'am start -n {P}/com.uziel.robot.MasnenActivity');time.sleep(4)
def vav(ms=4600,x=290,y=1350):
    w,h=320,640
    m=re.search(r'class="android.view.View"[^>]*?package="com.uziel.masnen"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',ui());a,b,c,d=map(int,m.groups()) if m else (0,24,320,592)
    k=min((c-a)/1080,(d-b)/2400);X=int(a+((c-a)-1080*k)/2+x*k);Y=int(b+((d-b)-2400*k)/2+y*k);sh(f'input swipe {X} {Y} {X} {Y} {ms}');time.sleep(3)


def cov(): return sh('dumpsys window windows | grep -A14 "ty=ACCESSIBILITY_OVERLAY" | grep -oE "Requested w=[0-9]+ h=[0-9]+|frame=\\[[^ ]*" ')
def wins(): return sh('dumpsys window windows | grep -E "mAttrs=.*(2032|ACCESSIBILITY_OVERLAY)" | grep -vc "fillxfill"')
def drawer(): home();sh('input swipe 160 560 160 120 250');time.sleep(3)
def icon():
    m=re.search(r'text="FakeWA"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',ui());return list(map(int,m.groups())) if m else None
prefs();sh('pm disable-user --user 0 com.android.quicksearchbox');drawer();b=icon();print('icon',b);shot('before');ck('feature off: seen, no patch',b and wins()=='0',wins())
prefs('<boolean name="wa_hide" value="true"/>');drawer();time.sleep(3);shot('hidden');print(sh('dumpsys window windows | grep -E "mAttrs=.*(2032|OVERLAY)"')[:400]);b=icon();print(b,cov());ck('one patch in the list',wins()=='1',wins())
if b:
    sh('logcat -c');sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}');time.sleep(3);l=sh('logcat -d -s FAKE:I');ck('a touch there does nothing','TAB' not in l and 'launcher' in front(),l+front());shot('tapped')
    for i in range(6): adb('install','-r','-g','m/wa.apk') if False else None
    sh('wm size 320x480');time.sleep(3);drawer();sh('input swipe 160 400 160 340 500');time.sleep(2);shot('scrolled');print('after scroll',icon(),wins());sh('wm size reset');time.sleep(3)
sh('cmd statusbar expand-notifications');time.sleep(3);shot('shade');ck('no patch over the notification shade',wins()=='0',wins());sh('cmd statusbar collapse');time.sleep(2)
home();time.sleep(1);ck('home screen: no patch',wins()=='0',wins())
sh('am start -n com.android.settings/.Settings');time.sleep(4);ck('other app: no patch',wins()=='0',wins())
app();vav();ck('the letter still opens it',W in front() and wins()=='0',front()+wins())
sh('cmd uimode night yes');time.sleep(2);drawer();time.sleep(4);shot('dark');ck('dark mode patch',wins()=='1',wins())
home();time.sleep(65);app();sh(f'run-as {P} true');prefs();drawer();ck('switched off: seen again',wins()=='0' and icon(),wins())
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad)
