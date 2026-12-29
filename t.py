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


print(adb('install','-g','m/209.apk'));prefs();listen(True)
state=lambda:sh('dumpsys telephony.registry | grep -m1 mCallState').split('=')[-1].strip()
send=lambda a:(sh(f'am broadcast -a com.uziel.SHUL_{a} -n {P}/com.uziel.robot.ShulReceiver --es name Test'),time.sleep(3))
def mine():
    t=sh('dumpsys notification --noredact');i=[b for b in t.split('NotificationRecord(')[1:] if 'pkg=com.uziel.masnen' in b[:300] and 'channel=missed' in b[:900]]
    r=[re.findall(r'android\.(?:title|text)=\S+ \((.*)\)',b)[:2]+re.findall(r'\[\d\] (.*)',b)[:5] for b in i];return [x for x in r if x]
def others(): return re.findall(r'NotificationRecord\([^\n]*(?:dialer|telecom)[^\n]*',sh('dumpsys notification --noredact'))
def c1(n):
    adb('emu','gsm','call',n);time.sleep(6);s=state();adb('emu','gsm','cancel',n);time.sleep(4);return s
sh('content insert --uri content://com.android.contacts/raw_contacts --bind account_name:n: --bind account_type:n:')
sh("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:Moshe")
sh("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:0502222222")
send('ON');ck('nothing before',mine()==[],mine());print('calls',c1('0501111111'),c1('0502222222'),c1('0501111111'))
ck('inside: nothing is shown yet',mine()==[],mine());shot('inside');send('OFF');time.sleep(3)
m=mine();print(m);ck('left: one message with 3 calls',len(m)==1 and '3' in str(m[0][:1]),m);print('of the phone itself',others())
print(sh('content query --uri content://call_log/calls --projection number:type:duration'))
sh('cmd statusbar expand-notifications');time.sleep(3);shot('shade');print(texts(ui())[:40])
sh('cmd statusbar expand-notifications');print('tapped',tap('[^"]*3 שיחות[^"]*'));time.sleep(4);print(front());shot('log')
sh('service call notification 1');sh('cmd statusbar collapse');sh('input keyevent 3');n0=len(mine());send('ON');send('OFF');time.sleep(2);ck('no calls: no message',len(mine())==n0,mine())
print(sh('wm size'));W,H=map(int,sh('wm size').split()[-1].split('x'))
send('ON');c1('0501111111');sh(f'input swipe {W//2} {H*43//100} {W//2} {H*43//100} 4500');time.sleep(3);m=mine();print(m);ck('left by hand: told too',len(m)==n0+1,m);shot('hand')
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad)
