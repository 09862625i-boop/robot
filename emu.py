import subprocess,json,time,urllib.request,websocket,sys,re
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True).stdout.strip()
sh=lambda c:adb('shell',c)
P='com.uziel.masnen';fail=[]
def ck(n,ok,x=''):
    print('PASS' if ok else 'FAIL',n,x,flush=True)
    if not ok: fail.append(n)
def shot(x): open(f'shot-{x}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
def front(): return sh('dumpsys activity activities | grep -m1 -i resumedActivity')
def ui():
    for _ in range(6):
        sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml'); t=sh('cat /sdcard/u.xml')
        if '<node' in t: return t
        time.sleep(1)
    return ''
def pos(t,s):
    for n in re.findall('<node[^>]*>',t):
        if f'text="{s}"' in n: a=list(map(int,re.findall(r'\d+',re.search('bounds="([^"]*)"',n)[1]))); return (a[0]+a[2])//2,(a[1]+a[3])//2
def code(c):
    t=ui()
    for d in c: x=pos(t,d); assert x,('no key',d,t[:300]); sh(f'input tap {x[0]} {x[1]}'); time.sleep(.3)
    time.sleep(2)
n=0
def conn():
    pid=sh('pidof '+P);adb('forward','tcp:9333','localabstract:webview_devtools_remote_'+pid)
    for _ in range(20):
        try:
            l=json.load(urllib.request.urlopen('http://localhost:9333/json')); l=[x for x in l if 'claude' in x['url']] or l
            return websocket.create_connection(l[0]['webSocketDebuggerUrl'],suppress_origin=True,timeout=40)
        except Exception as e: time.sleep(2)
def ev(w,e,gesture=False):
    global n;n+=1;w.send(json.dumps({'id':n,'method':'Runtime.evaluate','params':{'expression':e,'awaitPromise':True,'returnByValue':True,'userGesture':gesture}}))
    while True:
        m=json.loads(w.recv())
        if m.get('id')==n: return m.get('result',{}).get('result',{}).get('value')
sh('settings put global hide_error_dialogs 1');time.sleep(25)
C=P+'/com.uziel.robot.ClaudeWindow'
print(adb('install','old.apk'))
# his real path: signed in inside the old link window, then the update
sh(f'am start -a android.intent.action.VIEW -d https://claude.ai -n {P}/com.uziel.robot.LinkActivity');time.sleep(20)
w=None
for k in range(4):
    shot('0-link%d'%k);w=conn()
    if w: break
    print('retry',front(),pos(ui(),'↻'),re.findall('text="([^"]+)"',ui())[:6]);sh('am force-stop '+P);sh(f'am start -a android.intent.action.VIEW -d https://claude.ai -n {P}/com.uziel.robot.LinkActivity');time.sleep(20)
print(ev(w,'location.href'));ev(w,"document.cookie='sessionKeyX=1;path=/;secure';document.cookie='sessionKey=perm;max-age=900000;path=/;secure';document.cookie='uzsess=1;path=/;secure';1")
print('cookie names',ev(w,"document.cookie.split(';').map(x=>x.split('=')[0].trim()).join()"));time.sleep(40)
r=adb('install','-r','real.apk'); ck('update installs','Success' in r,r)
r=adb('install','-r','test.apk'); 
sh('am start -n '+C);time.sleep(10);code('1234');code('1234');time.sleep(3);t=ui();ck('offers the icon','להוסיף' in t);shot('1-offer')
x=pos(t,'כן, להוסיף') or pos(t,'כן, להוסיף'.upper());sh(f'input tap {x[0]} {x[1]}');time.sleep(4);t=ui();shot('2-pin');ck('the phone asks to add',"קלוד שלי" in t,front())
x=[pos(t,s) for s in ('Add to home screen','Add automatically','ADD AUTOMATICALLY','Add')];x=[y for y in x if y];print(x)
if x: sh(f'input tap {x[0][0]} {x[0][1]}')
time.sleep(4);sh('input keyevent 3');time.sleep(4);t=ui();shot('3-home');p=pos(t,'קלוד שלי');ck('icon on the home screen',bool(p))
time.sleep(60)
if p: sh(f'input tap {p[0]} {p[1]}');time.sleep(5);ck('icon opens the window, locked','ClaudeWindow' in front() and 'הזן קוד' in ui(),front());code('1234')
w=conn();c=ev(w,'document.cookie');ck('saved sign-in survives the update','sessionKey=perm' in str(c));ck('(info) session-only cookie survives','uzsess' in str(c))
time.sleep(25);print('page',ev(w,'location.href'),ev(w,"[...document.querySelectorAll('button,input')].map(x=>x.innerText||x.placeholder).join('|')"));shot('4-page')
sh('am start -n '+P+'/com.uziel.robot.MasnenActivity');time.sleep(3)
log=sh('run-as '+P+' cat shared_prefs/masnen.xml');ck('diary line','קלוד שלי (' in log,re.findall('[^\n]*קלוד שלי[^\n]*',log)[:3]);ck('no value in the diary','perm' not in log)
sh('am force-stop '+P);sh('am start -n '+C);time.sleep(8);code('1234');ck('does not offer again','להוסיף את' not in ui())
x=sh('logcat -d | grep -A12 "FATAL EXCEPTION"');ck('no crash',P not in x,x[:1500])
print('FAILED:',fail);sys.exit(bool(fail))
