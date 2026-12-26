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
for v in ('193','198'):
  for perm in (True,False):
    k=f'{v}-{"ok" if perm else "noperm"}';print('=====',k,flush=True)
    adb('uninstall',P);sh(f'dpm remove-active-admin {P}/com.uziel.robot.AdminReceiver');adb('uninstall',P);print(adb('install','-g',f'm/{v}.apk'))
    sh(f'appops set {P} REQUEST_INSTALL_PACKAGES {"allow" if perm else "deny"}')
    sh(f'dpm set-active-admin {P}/com.uziel.robot.AdminReceiver')
    sh('settings delete secure enabled_accessibility_services');time.sleep(1);sh(f'settings put secure enabled_accessibility_services {P}/com.uziel.robot.Guard');sh('settings put secure accessibility_enabled 1');time.sleep(5)
    sh(f'am start -n {P}/com.uziel.robot.MasnenActivity');time.sleep(7);shot(k+'-1')
    tap('לא עכשיו');time.sleep(1)
    ok=tap('התקן עכשיו')
    for i in range(3): time.sleep(4);shot(f'{k}-2{i}');print(front(),texts(ui())[:12])
    tap('update|install');time.sleep(15);shot(k+'-3');print('AFTER',ver(),front(),texts(ui())[:12])
    sh(f'am start -n {P}/com.uziel.robot.MasnenActivity');time.sleep(6);print('REOPEN',texts(ui())[:12]);shot(k+'-4')
    print(sh("logcat -d | grep -iE 'PackageInstaller|INSTALL_FAILED|BAL_BLOCK|Background activity' | tail -12"));sh('logcat -c')
