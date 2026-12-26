import subprocess,time
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True).stdout.strip()
sh=lambda c:adb('shell',c)
P='com.uziel.masnen';bad=[]
def ck(n,ok,x=''):
    print('PASS' if ok else 'FAIL',n,'' if ok else x,flush=True)
    if not ok: bad.append(n)
adb('root');time.sleep(4);sh('settings put global hide_error_dialogs 1');sh('settings put secure immersive_mode_confirmations confirmed')
print(adb('install','-g','m/masnen.apk'),adb('install','-g','fake/app/build/outputs/apk/wa/debug/app-wa-debug.apk'),adb('install','-g','fake/app/build/outputs/apk/sms/debug/app-sms-debug.apk'))
D=f'/data/data/{P}/shared_prefs'
def prefs(blocked,extra=''):
    sh(f'am force-stop {P}');x="<?xml version='1.0' encoding='utf-8'?><map><boolean name=\"init\" value=\"true\"/><set name=\"blocked\">"+''.join(f'<string>{b}</string>' for b in blocked)+'</set>'+extra+'</map>'
    open('p.xml','w').write(x);adb('push','p.xml','/data/local/tmp/p.xml')
    sh(f"mkdir -p {D}; cp /data/local/tmp/p.xml {D}/masnen.xml; chown -R $(stat -c %u:%g /data/data/{P}) {D}; restorecon -R {D}");guard()
def guard():
    sh('settings delete secure enabled_accessibility_services');time.sleep(1);sh(f'settings put secure enabled_accessibility_services {P}/com.uziel.robot.Guard');sh('settings put secure accessibility_enabled 1');time.sleep(6)
def post(pkg,k): sh(f'am broadcast -a {k} -n {pkg}/com.whatsapp.R1')
log=lambda:sh('logcat -d -s FAKE:I')
notif=lambda:sh('dumpsys notification --noredact | sed -n "/Notification List/,/^  *mArchive\\|Snoozed/p" | grep -o "T-[a-z]*"')
front=lambda:sh('dumpsys activity activities | grep -m1 -i topResumedActivity')
def shot(n): open(f'shot-{n}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
def clean(): sh('input keyevent 3');sh('logcat -c');time.sleep(1)
W='com.whatsapp';S='com.fake.sms'
prefs([S])
def alive(t):
    print(t,sh('dumpsys accessibility | grep -iE "Bound services|Enabled services|Crashed|Binding" | cut -c1-300'));clean();sh(f'am start -n {S}/com.whatsapp.Main');time.sleep(4);return 'BlockActivity' in front()
ck('blocked app opens the parochet',alive('A'),front())
# permission flow with the filter awake
sh(f'am start -n {P}/com.uziel.robot.AppsActivity');time.sleep(4);shot('settings')
import re
def tap(t):
    sh('uiautomator dump /sdcard/u.xml');x=sh('cat /sdcard/u.xml')
    m=re.search(r'text="[^"]*'+t+r'[^"]*"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
    if not m: print('no',t,x[:1500]);return False
    a,b,c,d=map(int,m.groups());sh(f'input tap {(a+c)//2} {(b+d)//2}');time.sleep(3);return True
if not tap('חסר אישור'): sh('input swipe 500 1500 500 300');time.sleep(1);tap('חסר אישור')
tap('פתח|OPEN' if False else 'פתח');time.sleep(2);shot('perm');ck('permission page stays open','settings' in front().lower(),front());print(front())
sh('input keyevent 4');time.sleep(3);sh('input keyevent 3');time.sleep(1);print('granting',sh(f'grep granting {D}/masnen.xml'))
sh(f'am start -a android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS --es android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME {P}/com.uziel.robot.NotifGuard -f 0x10008000');time.sleep(4);shot('nowindow');ck('without the window the page is blocked','BlockActivity' in front(),front())
sh(f'cmd notification allow_listener {P}/com.uziel.robot.NotifGuard');time.sleep(4)
sh(f'am start -n {P}/com.uziel.robot.AppsActivity');time.sleep(3);shot('settings2')
calls=lambda:sh('dumpsys notification --noredact | grep "NotificationRecord.*category=call"')
def call(pkg,k,name,want=True):
    clean();post(pkg,k);time.sleep(5);l=log();ck(name,('END '+pkg+' '+k in l)==want and 'ANSWER' not in l and (('com.whatsapp' if pkg==W else S) in calls())!=want,l+notif())
    if not want: post(pkg,'x')
call(W,'style','incoming call is declined');call(W,'old','incoming call, older style, declined')
clean();sh(f'am start -n {W}/com.whatsapp.voipcalling.VoipActivityV2 --ez out true');time.sleep(5);l=log();ck('outgoing call is hung up','END com.whatsapp out' in l and 'Voip' not in front(),l+front());shot('out')
sh('input keyevent 26');time.sleep(2);sh('logcat -c');post(W,'style');time.sleep(5);ck('screen off: declined','END com.whatsapp style' in log(),log());sh('input keyevent 224; wm dismiss-keyguard');time.sleep(2)
clean();post(W,'msg');time.sleep(3);ck('ordinary whatsapp message stays','T-msg' in notif(),notif())
clean();sh(f'am start -n {W}/com.whatsapp.Main');time.sleep(3);ck('whatsapp itself opens',W in front(),front())
clean();post(S,'msg');post(S,'fixed');time.sleep(4);n=notif().split();d=sh('dumpsys notification --noredact | grep "NotificationRecord.*com.fake.sms"');ck('blocked app: notifications gone','NotificationRecord' not in d,d);ck('whatsapp message still there','T-msg' in n,n)
call(S,'style','call of a blocked app declined')
now=int(sh('date +%s'))*1000
prefs([S],f'<long name="until" value="{now+75000}"/>');sh('cmd notification post x y z');post(S,'msg');time.sleep(3);d=sh('dumpsys notification --noredact | grep "NotificationRecord.*com.fake.sms"');ck('open half hour: notification shown','NotificationRecord' in d,d)
call(W,'style','open half hour: whatsapp call still declined')
time.sleep(70);d=sh('dumpsys notification --noredact | grep "NotificationRecord.*com.fake.sms"');ck('locked again: notification cleared','NotificationRecord' not in d,d)
prefs([S],'<boolean name="wa_calls" value="false"/><boolean name="hideNotifs" value="false"/>');call(W,'style','switch off: call rings',False)
post(S,'msg');time.sleep(3);d=sh('dumpsys notification --noredact | grep "NotificationRecord.*com.fake.sms"');ck('switch off: notification shown','NotificationRecord' in d,d)
prefs([S]);sh(f'cmd notification disallow_listener {P}/com.uziel.robot.NotifGuard');time.sleep(2);ck('guard alive',alive('B'),front());sh(f'am force-stop {W}');clean();sh(f'am start -n {W}/com.whatsapp.voipcalling.VoipActivityV2 --ez btn true');time.sleep(5);shot('btn');ck('no permission: call screen button pressed','BUTTON' in log(),log())
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad)
