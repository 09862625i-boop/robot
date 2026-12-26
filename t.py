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
def ck(n,ok):
    print('PASS' if ok else 'FAIL',n,flush=True)
    if not ok: bad.append(n)
def setup(perm):
    sh(f'appops set {P} REQUEST_INSTALL_PACKAGES {"allow" if perm else "deny"}');sh(f'dpm set-active-admin {P}/com.uziel.robot.AdminReceiver')
    sh(f'settings put secure enabled_accessibility_services {P}/com.uziel.robot.Guard');sh('settings put secure accessibility_enabled 1');time.sleep(5)
opn=lambda:(sh(f'am start -n {P}/com.uziel.robot.MasnenActivity'),time.sleep(6))
notes=lambda:sh('dumpsys notification --noredact | grep -c "NotificationRecord.*com.uziel.masnen.*channel=self\|NotificationRecord.*pkg=com.uziel.masnen.*id=22"')
def has(t): 
    x=' '.join(texts(ui()));print('  ',x[:300]);return t in x
def shell_ok(): sh('input keyevent 3');time.sleep(1)
print(adb('install','-g','m/199.apk'));setup(True);opn();shell_ok()
print(adb('install','-r','m/200.apk'));time.sleep(5);ck('199->200: note at the top',notes()!='0');sh('cmd statusbar expand-notifications');time.sleep(2);shot('note');ck('note text',has('העדכון הצליח'));sh('cmd statusbar collapse');time.sleep(1)
opn();shot('done');ck('199->200: success said on opening',has('העדכון הצליח'));tap('הבנתי');shell_ok();sh(f'am force-stop {P}');setup(True);opn();ck('said only once',not has('העדכון הצליח'));shell_ok()
print(adb('install','-r','m/t200.apk'));sh(f'pm grant {P} android.permission.POST_NOTIFICATIONS');setup(True)
opn();shot('offer');tap('התקן עכשיו');time.sleep(1);shot('dl');time.sleep(5);print(front());shot('ask')
tap('cancel');time.sleep(4);shot('fail');ck('cancelled: said',has('העדכון לא הצליח'))
tap('נסה שוב');time.sleep(5);tap('התקן עכשיו');time.sleep(7);tap('update');time.sleep(12);print(ver());ck('installed 201','201' in ver());ck('201: note',notes()!='0');opn();shot('ok201');ck('201: said',has('העדכון הצליח'))
# no permission to install
sh(f'dpm remove-active-admin {P}/com.uziel.robot.AdminReceiver');print(adb('install','-r','-d','m/t200.apk'));setup(False);sh(f'am force-stop {P}');setup(False)
opn();
if has('העדכון הצליח'): tap('הבנתי');time.sleep(1)
tap('התקן עכשיו');time.sleep(1);ck('asks permission',has('צריך אישור אחד'));tap('פתח');time.sleep(3);print(front());shot('perm');ck('permission page not blocked','settings' in front().lower())
sh(f'appops set {P} REQUEST_INSTALL_PACKAGES allow');sh('input keyevent 4');time.sleep(8);print(front());ck('goes on by itself',tap('update'));time.sleep(12);ck('installed after permission','201' in ver())
# no internet
print(adb('install','-r','-d','m/t200.apk'));sh(f'am force-stop {P}');setup(True);opn()
if has('העדכון הצליח'): tap('הבנתי');time.sleep(1)
sh('svc wifi disable; svc data disable');time.sleep(3);tap('התקן עכשיו');time.sleep(25);shot('nonet');ck('no internet: said',has('ההורדה נקטעה'))
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad)
