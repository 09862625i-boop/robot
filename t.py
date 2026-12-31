import subprocess,time,re,os,sys
os.makedirs('out',exist_ok=True); bad=[]
def adb(*a,b=False):
    r=subprocess.run(['adb',*a],capture_output=True); return r.stdout if b else r.stdout.decode('utf8','replace')
sh=lambda c:adb('shell',c)
def ck(n,ok,x=''):
    print('PASS' if ok else 'FAIL',n,x,flush=True)
    if not ok: bad.append(n)
def shot(n): open('out/%s.png'%n,'wb').write(adb('exec-out','screencap','-p',b=True))
def dump():
    sh('uiautomator dump /sdcard/u.xml'); return sh('cat /sdcard/u.xml')
def tap(rx,tries=8):
    for _ in range(tries):
        for n in re.findall(r'<node [^>]*>',dump()):
            g=lambda k:(re.search(r' %s="([^"]*)"'%k,n) or [0,''])[1]
            if any(re.search(rx,g(k)) for k in ('text','content-desc','resource-id')):
                a=list(map(int,re.findall(r'\d+',g('bounds')))); sh('input tap %d %d'%((a[0]+a[2])//2,(a[1]+a[3])//2)); return True
        time.sleep(1.5)
    return False
P='com.uziel.masnen'; START='am start -n %s/com.uziel.robot.ClaudeWindow'%P
code=lambda:[tap('^%s$'%k) for k in '1234']
sh('settings put global hide_error_dialogs 1'); print(adb('install','android/app/build/outputs/apk/debug/app-debug.apk'))
o=sh('cmd package resolve-activity --brief -a android.media.action.IMAGE_CAPTURE').split(); cam=o[-1].split('/')[0]; print('camera',o)
for p in ('CAMERA','RECORD_AUDIO','ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION'): sh('pm grant %s android.permission.%s'%(cam,p))
sh('wm size 720x1440'); sh('wm density 320')
sh(START); time.sleep(8); shot('1-lock')
code(); time.sleep(2); code(); time.sleep(2)
tap('כבר יש לי',3); time.sleep(2); shot('2-open')
ck('bar has camera button','צלם' in dump())
f=sh('dumpsys window windows'); i=f.find('ClaudeWindow'); ck('window not secure',i>0 and ' SECURE' not in f[i:i+2500])
def photo():
    adb('logcat','-c'); ck('tap camera',tap('צלם')); time.sleep(6)
    for _ in range(3): tap('^(NEXT|Next|While using the app|OK|Got it)$',1)
    fr=sh('dumpsys activity activities | grep -m1 topResumed'); ck('camera in front',cam in fr,fr.strip()); shot('3-camera')
    if not tap('(?i)shutter',3): sh('input keyevent 27')
    time.sleep(5); shot('4-taken'); ck('confirm',tap('(?i)(done_button|^done$|confirm)',4)); time.sleep(8)
    asked='הזן קוד' in dump()
    if asked: code()
    time.sleep(10); shot('5-back'); return asked,re.findall(r'UZGOT [^"]*',adb('logcat','-d'))
a,g=photo(); ck('photo reached page once',len(g)==1,g); ck('no code asked after camera',not a)
adb('logcat','-c'); tap('צלם'); time.sleep(4); sh('input keyevent 4'); time.sleep(3); ck('cancel adds nothing','UZGOT' not in adb('logcat','-d'))
sh('input keyevent KEYCODE_APP_SWITCH'); time.sleep(3); shot('6-recents'); sh('input keyevent 3'); time.sleep(1)
sh('settings put global always_finish_activities 1'); sh(START); time.sleep(5)
if 'הזן קוד' in dump(): code()
time.sleep(2); a,g=photo(); ck('photo survives the app being closed',len(g)==1,(a,g))
print(adb('logcat','-d','-s','AndroidRuntime:E')[-1500:])
sys.exit(1 if bad else 0)
