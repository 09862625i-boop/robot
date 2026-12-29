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
print(adb('install','-g','m/207.apk'));prefs();listen(True)
r=call('0500000000');print('baseline',r);print(sh('dumpsys audio | grep -iE "player piid|state:started" | tail -8'));print(sh('dumpsys audio | grep -A12 "STREAM_RING:" | head -14'));print(sh('settings get system ringtone; dumpsys telecom | grep -iE "ring|vibrat" | tail -25'));end('0500000000')
send('ON');r=call('0501111111');print('207',zen(),r);shot('old');end('0501111111');print('207 rang inside:',any(x[0]=='1' for x in r));send('OFF')
print(adb('install','-r','-g','m/208.apk'));prefs();listen(True);z0=zen();print('normal zen',z0)
r=call('0502222222');print(r);ck('outside: rings as usual',r[-1][0]=='1' and any(x[1]!='0' for x in r),r);end('0502222222')
send('ON');z=zen();ck('inside: silent',z=='3',z);r=call('0503333333');print(r);shot('in');ck('inside: call declined by itself',r[-1][0]=='0',r);ck('inside: no ring',all(x[1]=='0' for x in r),r);end('0503333333')
adb('emu','sms','send','0504444444','hello');time.sleep(4);print('sms',sh('dumpsys notification --noredact | grep -A25 "NotificationRecord.*messag" | grep -iE "mSound|intercept|mSuppressedVisual" | head -5'))
sh('cmd notification set_dnd off');time.sleep(4);ck('turned off by something: back to silent',zen()=='3',zen())
send('OFF');ck('left: back to normal',zen()=='0',zen());r=call('0505555555');ck('left: rings again',r[-1][0]=='1' and any(x[1]!='0' for x in r),r);end('0505555555')
sh('cmd notification set_dnd alarms');time.sleep(1);send('ON');send('OFF');ck('silence of somebody else is not touched',zen()=='3',zen());sh('cmd notification set_dnd off')
prefs('<boolean name="shulCalls" value="false"/>');listen(True);send('ON');r=call('0506666666');print(r);shot('nodecline');ck('switch off: not declined, not heard',r[-1][0]=='1' and all(x[1]=='0' for x in r),r);end('0506666666');send('OFF')
prefs();listen(True);sh('am start -a android.intent.action.CALL -d tel:0507777777');time.sleep(3);adb('emu','gsm','accept','0507777777');time.sleep(3);send('ON');time.sleep(5);ck('a call that is going on is not cut',state()=='2',state());end('0507777777');send('OFF')
prefs();listen(False);send('ON');time.sleep(2);shot('noperm');print('no permission',zen());send('OFF')
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad)
