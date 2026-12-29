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




def prefs(extra=''):
    sh(f'am force-stop {P}');open('p.xml','w').write("<?xml version='1.0' encoding='utf-8'?><map><boolean name=\"init\" value=\"true\"/><int name=\"seenVer\" value=\"208\"/><string name=\"codeHash\">x</string>"+extra+'</map>');adb('push','p.xml','/data/local/tmp/p.xml')
    sh(f"mkdir -p {D}; cp /data/local/tmp/p.xml {D}/masnen.xml; chown -R $(stat -c %u:%g /data/data/{P}) {D}; restorecon -R {D}")
    sh('settings delete secure enabled_accessibility_services');time.sleep(1);sh(f'settings put secure enabled_accessibility_services {P}/com.uziel.robot.Guard');sh('settings put secure accessibility_enabled 1');time.sleep(6)
def listen(on):
    sh(f'cmd notification disallow_listener {P}/com.uziel.robot.NotifGuard')
    if on: sh(f'cmd notification allow_listener {P}/com.uziel.robot.NotifGuard')
    time.sleep(4)
send=lambda a:(sh(f'am broadcast -a com.uziel.SHUL_{a} -n {P}/com.uziel.robot.ShulReceiver --es name Test'),time.sleep(3))
zen=lambda:sh('settings get global zen_mode')
state=lambda:sh('dumpsys telephony.registry | grep -m1 mCallState').split('=')[-1].strip()
def ring():
    v=sh('dumpsys vibrator_manager | grep -iE "mCurrentVibration|currentVibration" | head -2'); p=sh('dumpsys audio | grep -iE "RINGTONE" | grep -i "state:started"')
    return '1' if p.strip() else '0'
def tele():
    t=sh('dumpsys telecom'); i=t.rfind('Call TC@'); return re.findall(r'(START_RINGER|SKIP_RINGING[^\n]*|START_VIBRATOR|SKIP_VIBRATION[^\n]*|SILENCED[^\n]*)',t[i-6000 if i>6000 else 0:])[-6:]
def call(n):
    adb('emu','gsm','call',n);r=[]
    for i in range(8): time.sleep(1);r.append((state(),ring()))
    return r
def end(n): print('telecom',tele());adb('emu','gsm','cancel',n);time.sleep(3)
sh('settings put system ring_volume 5; cmd media_session volume --stream 2 --set 5')

print(adb('install','-g','m/208.apk'))
def sms(n):
    adb('logcat','-b','events','-c');adb('emu','sms','send',n,'hello');time.sleep(7)
    e=sh('logcat -d -b events | grep -E "notification_(alert|enqueue)" | grep -i messag');print(n,e[-700:])
    return [l.split('[')[-1].rstrip('] \r').split(',')[-5:] for l in e.splitlines() if 'notification_alert' in l], 'enqueue' in e
prefs();listen(True)
a=sms('0501111111');time.sleep(20);b=sms('0501222222');print('outside',a,b)
send('ON');time.sleep(20);c=sms('0501333333');time.sleep(20);d=sms('0501444444');print('inside',c,d)
send('OFF');time.sleep(20);e=sms('0501555555');print('after',e);shot('x')
