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
print(adb('install','-g','m/206.apk'),adb('install','-g','m/wa.apk'))
sh(f'dpm set-active-admin {P}/com.uziel.robot.AdminReceiver')
start=lambda:sh(f'am start -n {W}/com.whatsapp.Main')
home=lambda:(sh('input keyevent 3'),time.sleep(1))
def note(): return 'NotificationRecord' in sh(f'dumpsys notification --noredact | grep "NotificationRecord.*{W}"')
def app(): home();sh(f'am start -n {P}/com.uziel.robot.MasnenActivity');time.sleep(4)
def vav(ms=4600,x=290,y=1350):
    w,h=320,640
    m=re.search(r'class="android.view.View"[^>]*?package="com.uziel.masnen"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',ui());a,b,c,d=map(int,m.groups()) if m else (0,24,320,592)
    k=min((c-a)/1080,(d-b)/2400);X=int(a+((c-a)-1080*k)/2+x*k);Y=int(b+((d-b)-2400*k)/2+y*k);sh(f'input swipe {X} {Y} {X} {Y} {ms}');time.sleep(3)
prefs();start();time.sleep(3);ck('feature off: opens as usual',W in front(),front())
app();print(texts(ui())[:6],front());shot('par');vav();ck('feature off: the hold does nothing',P in front(),front())
prefs('<boolean name="wa_hide" value="true"/>')
start();time.sleep(4);ck('hidden: goes to the home screen',W not in front() and P not in front(),front());shot('home')
sh(f'am broadcast -a msg -n {W}/com.whatsapp.R1');time.sleep(3);ck('hidden: no notification',not note())
sh('logcat -c');sh(f'am broadcast -a old -n {W}/com.whatsapp.R1');time.sleep(5);ck('hidden: call declined','END' in sh('logcat -d -s FAKE:I') and W not in front(),front())
app();vav(1500);ck('short touch does nothing',P in front(),front())
vav(4600,790,1350);ck('another letter does nothing',P in front(),front())
vav();ck('holding the letter opens it',W in front(),front());shot('open')
time.sleep(75);ck('stays open while in use, over a minute',W in front(),front())
sh(f'am broadcast -a msg -n {W}/com.whatsapp.R1');time.sleep(3);ck('notification while open',note())
home();time.sleep(15);start();time.sleep(4);ck('back within a minute: open',W in front(),front())
home();r=sh('dumpsys activity recents | grep -E "Recent #|excludeFromRecents|flg="');print(r[:900])
sh('input keyevent 187');time.sleep(3);shot('recents');print(texts(ui())[:10]);home()
time.sleep(68);ck('after a minute: notification gone',not note());start();time.sleep(4);ck('after a minute: hidden again',W not in front(),front())
app();vav();ck('opens again',W in front(),front());sh('input keyevent 26');time.sleep(70);sh('input keyevent 224');sh('wm dismiss-keyguard');time.sleep(4);ck('screen off over a minute: hidden',W not in front(),front())
app();vav();sh('input keyevent 26');time.sleep(12);sh('input keyevent 224');sh('wm dismiss-keyguard');time.sleep(3);ck('screen off a moment: still open',W in front(),front());time.sleep(65);ck('and stays',W in front(),front())
prefs(f'<boolean name="wa_hide" value="true"/><long name="until" value="{int(sh("date +%s"))*1000+1500000}"/>');home();start();time.sleep(4);ck('hidden also in the open half hour',W not in front(),front())
prefs(f'<boolean name="wa_hide" value="true"/><set name="blocked"><string>{W}</string></set>');home();start();time.sleep(4);ck('hidden and blocked: quiet',W not in front() and P not in front(),front());app();vav();time.sleep(2);ck('and the hold opens it',W in front(),front())
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad)
