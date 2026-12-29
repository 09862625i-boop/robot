# runs on an emulator: real files, real deletion. Talks to the page through WebView debugging.
import subprocess,json,time,urllib.request,websocket,sys
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True).stdout.strip()
sh=lambda c:adb('shell',c)
P='com.uziel.nikayon';APK='nikayon/app/build/outputs/apk/'
fail=[]
sh('settings put global hide_error_dialogs 1');time.sleep(40);sh('am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS')
def ck(n,ok,extra=''):
    print('PASS' if ok else 'FAIL',n,extra,flush=True)
    if not ok: fail.append(n)
print(adb('install','-r',APK+'release/app-release.apk'));print(adb('uninstall',P));print(adb('install',APK+'debug/app-debug.apk'))
sh('mkdir -p /sdcard/DCIM/Camera /sdcard/Download /sdcard/Android/media/com.whatsapp/WhatsApp/Databases "/sdcard/Download/תיקייה שלי"')
sh('screencap -p /sdcard/DCIM/Camera/a.png; cp /sdcard/DCIM/Camera/a.png "/sdcard/Download/תמונה כפולה.png"')
sh('dd if=/dev/urandom of=/sdcard/Download/big.mp4 bs=1000000 count=30; cp /sdcard/Download/big.mp4 "/sdcard/Download/תיקייה שלי/big2.mp4"; printf X | dd of="/sdcard/Download/תיקייה שלי/big2.mp4" bs=1 seek=29000000 conv=notrunc')
sh('echo hello > /sdcard/Android/media/com.whatsapp/WhatsApp/Databases/msgstore.db.crypt14')
sh(f'am start -n {P}/.MainActivity');time.sleep(8)
def conn():
    pid=sh('pidof '+P);adb('forward','tcp:9333','localabstract:webview_devtools_remote_'+pid)
    t=json.load(urllib.request.urlopen('http://localhost:9333/json'))[0]
    return websocket.create_connection(t['webSocketDebuggerUrl'],suppress_origin=True)
w=None
for _ in range(20):
    try: w=conn();break
    except Exception as e: print('wait',repr(e)[:80],sh('pidof '+P),sh(f'am start -n {P}/.MainActivity 2>&1'),sh("logcat -d -b crash | tail -12"));time.sleep(4)
n=0
def ev(e):
    global n;n+=1;w.send(json.dumps({'id':n,'method':'Runtime.evaluate','params':{'expression':e,'awaitPromise':True,'returnByValue':True}}))
    while True:
        m=json.loads(w.recv())
        if m.get('id')==n:
            r=m['result']; 
            if 'exceptionDetails' in r: print('JS',e,r['exceptionDetails'].get('exception',{}).get('description'));return None
            return r['result'].get('value')
def until(e,t=60):
    for _ in range(t*2):
        if ev('!!('+e+')'): return True
        time.sleep(.5)
    return False
k=0
def shot(x): open(f'shot-{x}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
ck('first screen',ev('view')=='first');shot('first')
ev('document.querySelector("[data-a=perm]").click()');time.sleep(4);shot('perm')
print(sh('dumpsys activity activities | grep -m1 -i resumedActivity'))
ck('permission window opens','settings' in sh('dumpsys activity activities | grep -i resumedActivity').lower())
sh(f'appops set {P} MANAGE_EXTERNAL_STORAGE allow');sh('input keyevent 4');time.sleep(3)
try: ev('1')
except Exception as e:
    print('PROCESS ENDED',repr(e)[:80]);print(sh(f"logcat -d | grep -E 'Killing|am_kill|FATAL|crash|{P}' | tail -25"))
    sh(f'am start -n {P}/.MainActivity');time.sleep(8);w=conn()
if ev('view')!='home': ev('onBack2App()')
ck('scan after permission',until('view=="home"&&files&&files.length>0&&!busy'),str(ev('files.length')));time.sleep(1);shot('home')
ck('whatsapp backup locked',ev('files.find(f=>f.n.startsWith("msgstore")).x')is True)
ev('go("dup")');until('groups&&cur&&cur.length');d=ev('JSON.stringify(cur.map(x=>[x.n,x.k0]))');ck('duplicates exact',d=='[["a.png",0],["תמונה כפולה.png",1]]',d)
ev('document.querySelector("[data-a=extra]").click()');time.sleep(3);shot('dup')
ck('thumbnail',ev('[...document.querySelectorAll(".row .t img")].filter(i=>i.naturalWidth>0).length')==2)
ev('document.querySelector("[data-a=del]").click()');time.sleep(.5);ev('document.querySelector(".dlg .red").click()');until('!busy&&binD.length==1')
time.sleep(1);ls=sh('ls /sdcard/Download');ck('file left its folder','כפולה' not in ls,ls);ck('camera copy kept','a.png' in sh('ls /sdcard/DCIM/Camera'))
ev('document.querySelector(".dlg .line").click()');until('view=="bin"&&document.querySelector(".row")');time.sleep(1);shot('bin')
ck('bin thumbnail',ev('document.querySelector(".row .t img")?.naturalWidth>0'))
ev('document.querySelector(".ck").click();document.querySelector("[data-a=restore]").click()');until('!busy&&view=="bin"&&binD.length==0');time.sleep(1)
ck('restored, identical','כפולה' in sh('ls /sdcard/Download') and len(set(l.split()[0] for l in sh('md5sum /sdcard/DCIM/Camera/a.png /sdcard/Download/*.png').splitlines()))==1)
until('groups');ev('go("img")');until('document.querySelector(".dupc")');time.sleep(1);shot('img')
ck('badge in pictures',ev('document.querySelectorAll(".dupc").length')==1 and ev('document.querySelectorAll(".dupo").length')==1)
ev('document.querySelector("[data-a=extra]").click()');ck('mark only duplicates',ev('[...sel.values()].map(x=>x.n).join()')=='תמונה כפולה.png')
ev('document.querySelector("[data-a=all]").click()');ck('mark all',ev('sel.size')==2);ev('leave()')
ev('go("big")');time.sleep(1);ck('big list',ev('cur.length')==2)
ev('[...document.querySelectorAll(".row")].find(r=>r.innerText.includes("big2")).querySelector(".ck").click();document.querySelector("[data-a=del]").click()');time.sleep(.5);ev('document.querySelector(".dlg .red").click()');until('!busy&&binD.length==1')
ev('document.querySelector(".dlg .line").click()');until('view=="bin"&&document.querySelector("[data-a=empty]")');f0=ev('JSON.parse(P.space()).free')
ev('document.querySelector("[data-a=empty]").click()');time.sleep(.5);ev('document.querySelector(".dlg .red").click()');until('!busy&&binD.length==0');time.sleep(2)
f1=ev('JSON.parse(P.space()).free');ck('purge frees space',f1-f0>20e6,str(f1-f0));ck('bin folder empty',sh('ls /sdcard/.nikayon_sal')=='',sh('ls /sdcard/.nikayon_sal'));ck('other big file kept','big.mp4' in sh('ls /sdcard/Download'))
bad=ev('call("toBin",JSON.stringify([files.find(f=>f.x).i])).then(r=>r.bad.length)');ck('locked refused natively',bad==1 and 'msgstore' in sh('ls /sdcard/Android/media/com.whatsapp/WhatsApp/Databases'))
ev('P.open(String(files.find(f=>f.n=="a.png").i))');time.sleep(4);print(sh('dumpsys activity activities | grep -i -m1 resumedActivity'));shot('open');sh('input keyevent 4');time.sleep(3);sh(f'am start -n {P}/.MainActivity');time.sleep(2)
# apps: a small victim app = our own release build under another name
adb('install','victim.apk');sh(f'appops set {P} GET_USAGE_STATS allow')
ev('go("apps")');until('appsD&&view=="apps"&&document.querySelector(".row")');time.sleep(1);shot('apps')
a=ev('JSON.stringify(appsD)');print(a);ck('own app locked',ev('appsD.apps.find(a=>a.i=="com.uziel.nikayon").x')is True)
ck('victim listed',ev('!!appsD.apps.find(a=>a.i=="com.uziel.victim")'))
ev('document.querySelector(\'[data-i="com.uziel.victim"] .ck\').click();document.querySelector("[data-a=del]").click()');time.sleep(.5);ev('document.querySelector(".dlg .red").click()');time.sleep(4);shot('uninst')
print(sh('dumpsys activity activities | grep -i -m1 resumedActivity'));sh('uiautomator dump /sdcard/u.xml');x=sh('cat /sdcard/u.xml');import re
m=re.search(r'text="OK"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
ck('system uninstall window',bool(m))
if m: g=list(map(int,m.groups()));sh(f'input tap {(g[0]+g[2])//2} {(g[1]+g[3])//2}')
time.sleep(5);ck('victim removed','victim' not in sh('pm list packages'));ck('list refreshed',until('!appsD.apps.find(a=>a.i=="com.uziel.victim")',10));shot('end')
# WhatsApp screen, screenshots, the same picture in another quality
W='/sdcard/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images'
sh(f'mkdir -p "{W}/Sent"')
for a,b in [('orig','/sdcard/DCIM/Camera/orig.jpg'),('other','/sdcard/DCIM/Camera/other.jpg'),('rot','/sdcard/DCIM/Camera/rot.jpg'),('small',W+'/Sent/small.jpg'),('rotwa',W+'/rotwa.jpg'),('c1',W+'/c1.jpg'),('c2',W+'/c2.jpg'),('c1b',W+'/c1b.jpg'),('c1x',W+'/c1x.jpg')]: adb('push',f'nikayon/test/img/{a}.jpg',b)
sh('wm size 640x960');sh('wm density 320');time.sleep(3);sh(f'am start -n {P}/.MainActivity');time.sleep(2)
ev('home();scan()');until('!busy&&groups&&shotsOk&&view=="home"');time.sleep(1);shot('home3')
ev('go("wa")');time.sleep(1);shot('hub')
sg=lambda:ev('JSON.stringify([...shots].map(i=>files.find(f=>f.i==i)?.n).sort())')
ck('screenshots found',sg()=='["c1.jpg","c1b.jpg","c1x.jpg","c2.jpg"]',sg())
t0=time.time();ev('go("wasim")');until('cur&&view=="wasim"&&simG&&document.querySelector(".row")');time.sleep(2);shot('sim')
g=ev('JSON.stringify(grpList("wasim").map(g=>g.map(x=>x.n)).sort())');ck('same picture',g=='[["c1.jpg","c1b.jpg"],["orig.jpg","small.jpg"],["rot.jpg","rotwa.jpg"]]',g+' '+str(round(time.time()-t0,1)))
ev('goBack()');ck('back to whatsapp',ev('view')=='wa')
ev('go("waimg")');time.sleep(1);ev('document.querySelector("[data-w=out]").click()');ck('sent only',ev('cur.map(x=>x.n).join()')=='small.jpg');time.sleep(1);shot('sent')
ev('simJob=null;simG=null');t0=time.time();ev('go("sim")');until('simG');print('second time',round(time.time()-t0,2))
ck('chats window',ev('ACT.chats();$("dg").classList.contains("show")')is True);time.sleep(1);shot('chats')
# Google Drive: the real Code.gs against a pretend Drive on the test computer (fakedrive.js)
import html as H
srv=subprocess.Popen(['node','nikayon/test/fakedrive.js','8099']);time.sleep(2)
U='http://127.0.0.1:8099';state=lambda:json.load(urllib.request.urlopen(U+'/state'))
code=H.unescape(re.search(r'readonly[^>]*>([^<]*)<',urllib.request.urlopen(U+'/exec').read().decode()).group(1))
ev('$("dg").classList.remove("show");home()');n0=ev('files.length')
ev('go("drive");addForm();$("code").value="שלום";connect()');ck('bad code refused',ev('view')=='dadd')
ev('$("code").value='+json.dumps('[12:00] עוזיאל: '+code)+';connect()');ck('account connected',until('view=="drive"&&!busy',30) and ev('JSON.parse(P.accounts())[0].email')=='uziel@test.com')
ck('page never sees the key',code.split('|')[2] not in ev('P.accounts()'))
t0=time.time();ev('openDrive(JSON.parse(P.accounts())[0].id)');ck('drive scanned',until('mode&&view=="home"&&groups&&shotsOk&&!busy') and ev('files.length')==2511,str(round(time.time()-t0,1)));time.sleep(1);shot('drive')
ev('go("rdel")');time.sleep(3);shot('drdel');ck('advice',ev('cur.map(x=>x.i).sort().join()')=='apkOldFile0,emptyFile00,photoCopy01,photoOrig00',ev('cur.map(x=>x.i).join()'))
ck('drive picture',ev('[...document.querySelectorAll(".t img")].filter(i=>i.naturalWidth).length')==2)
ev('ACT.all();del()');time.sleep(.5);ev('document.querySelector(".dlg .red").click()');until('!busy&&!cur.length');st=state();ck('moved to drive trash','photoOrig00' in st['trash'] and 'photoCopy02' in st['live'] and len(st['trash'])==5)
ev('$("dg").classList.remove("show");go("bin")');until('cur&&view=="bin"&&cur.length==5');ev('sel.set("photoOrig00",cur.find(x=>x.i=="photoOrig00"));ACT.restore()');until('!busy&&view=="bin"&&cur.length==4&&files.length==2508');ck('restored in drive','photoOrig00' in state()['live'])
ev('go("bin")');until('view=="bin"&&cur.length==4');ev('purge(binD)');time.sleep(.5);ev('document.querySelector(".dlg .red").click()');until('!busy&&view=="bin"&&!cur.length');st=state();ck('emptied',not st['trash'] and len(st['live'])==2511,str(len(st['live'])))
ev('goBack();goBack()');ck('back to the phone',ev('view')=='drive' and ev('mode===null') and ev('files.length')==n0)
srv.kill();time.sleep(1);ev('openDrive(JSON.parse(P.accounts())[0].id)');ck('no network message',until('view=="dfail"',40));shot('dfail');ev('goBack();goBack()');ck('phone list is intact',ev('view')=='home' and ev('files.length')==n0)
crash=sh('logcat -d -b crash');ck('no crash',P not in crash,crash[-1500:])
print('FAILED',fail);sys.exit(bool(fail))
