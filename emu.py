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
print(adb('install','old.apk')); r=adb('install','-r','real.apk'); ck('updates over the published version','Success' in r,r)
sh('am start -n '+C);time.sleep(6);shot('real-secure'); ck('real build runs','ClaudeWindow' in front(),front())
print(adb('install','-r','test.apk'))
l=sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | grep masnen'); ck('two icons',l.count(P)==2,l)
sh('settings put secure enabled_accessibility_services '+P+'/com.uziel.robot.Guard; settings put secure accessibility_enabled 1');time.sleep(3)
sh('am force-stop '+P); sh('settings put secure enabled_accessibility_services '+P+'/com.uziel.robot.Guard'); time.sleep(2)
sh('am start -n '+C);time.sleep(8);t=ui();ck('asks to choose a code','קביעת קוד' in t);shot('1-set')
code('1234');ck('asks again','אישור הקוד' in ui());code('1234');time.sleep(8);t=ui();ck('open after code','🔒' not in t and 'השיחות' in t);shot('2-open')
w=conn();u=ev(w,'location.href');ck('claude site','https://claude.ai/' in str(u),u); print('title',ev(w,'document.title'))
ev(w,"document.cookie='uztest=1;max-age=900000;path=/;secure'");time.sleep(1);sh('input keyevent 3');time.sleep(3)
sh('am force-stop '+P);time.sleep(2)
sh(f'am start -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d https://claude.ai/recents -n {P}/com.uziel.robot.LinkActivity');time.sleep(9)
ck('link from message goes to the locked window','ClaudeWindow' in front(),front());t=ui();ck('locked','הזן קוד' in t);shot('3-locked')
code('9999');ck('wrong code stays locked','קוד שגוי' in ui());code('1234');ck('right code opens','הזן קוד' not in ui());
w=conn();ck('stays signed in after full close (cookie)','uztest=1' in str(ev(w,'document.cookie')))
# back within a minute: no code; app name of the filter never shown
sh('input keyevent 3');time.sleep(3);sh('am start -n '+C);time.sleep(3);t=ui();ck('no code within a minute','הזן קוד' not in t);ck('filter name not shown','משמרת' not in t)
sh('input keyevent 3');time.sleep(64);sh('am start -n '+C);time.sleep(3);ck('code after a minute','הזן קוד' in ui());code('1234')
w=conn()
ev(w,"var b=new Blob(['hi'],{type:'text/plain'}),a=document.createElement('a');a.href=URL.createObjectURL(b);a.download='בדיקה.txt';a.click();1",True);time.sleep(5);l=sh('ls /sdcard/Download');ck('file saved with its name','בדיקה.txt' in l,l)
ev(w,"var b=new Blob(['hi'],{type:'application/octet-stream'}),a=document.createElement('a');a.href=URL.createObjectURL(b);a.download='x.apk';a.click();1",True);time.sleep(5);ck('apk refused','x.apk' not in sh('ls /sdcard/Download'))
ev(w,"window.g='';navigator.mediaDevices.getUserMedia({audio:true}).then(function(){g='ok'}).catch(function(e){g=''+e});1",True);time.sleep(5);f=front();t=ui();shot('4-mic')
ck('microphone question is not covered by the parochet','ermission' in f and 'BlockActivity' not in f,f)
b=re.search(r'resource-id="[^"]*permission_allow_foreground_only_button"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',t)
if b: a=list(map(int,b.groups()));sh(f'input tap {(a[0]+a[2])//2} {(a[1]+a[3])//2}');time.sleep(4)
ck('microphone works',ev(w,'g')=='ok',ev(w,'g'));ck('no code asked after the question','הזן קוד' not in ui())
ev(w,"location.href='https://example.com/';1",True);time.sleep(9);ck('other site opens in the link window','LinkActivity' in front(),front());shot('5-other')
sh('am start -n '+C);time.sleep(3);w=conn();ck('claude window stayed on claude','claude.ai' in str(ev(w,'location.href')))
ev(w,"location.href='https://www.youtube.com/';1",True);time.sleep(7);ck('youtube blocked','BlockActivity' in front(),front());shot('6-youtube')
sh('am start -n '+C);time.sleep(3)
x=sh('logcat -d | grep -A12 "FATAL EXCEPTION"');ck('no crash',P not in x,x[:1500])
print('FAILED:',fail);sys.exit(bool(fail))
