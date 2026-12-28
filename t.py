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


import os
srv=subprocess.Popen(['python3','srv.py'],stdout=open('srv.log','w'),stderr=subprocess.DEVNULL);adb('reverse','tcp:8080','tcp:8080')
print('names',sh('ping -c1 lvh.me | head -1; ping -c1 localtest.me | head -1; ping -c1 vcap.me | head -1'))
for d in ('redgifs.com','example.com'): print(d,subprocess.run(['curl','-s',f'https://family.adguard-dns.com/resolve?type=A&name={d}'],capture_output=True,text=True).stdout[:200])
def prefs(extra=''):
    sh(f'am force-stop {P}');open('p.xml','w').write("<?xml version='1.0' encoding='utf-8'?><map><boolean name=\"init\" value=\"true\"/><int name=\"seenVer\" value=\"205\"/>"+extra+'</map>');adb('push','p.xml','/data/local/tmp/p.xml')
    sh(f"mkdir -p {D}; cp /data/local/tmp/p.xml {D}/masnen.xml; chown -R $(stat -c %u:%g /data/data/{P}) {D}; restorecon -R {D}")
def mark(): return os.path.getsize('srv.log')
def since(m): return open('srv.log').read()[m:]
def opn(p,w=7): m=mark();sh(f'am start -n {P}/com.uziel.robot.LinkActivity -a android.intent.action.VIEW -d http://lvh.me:8080{p}');time.sleep(w);return since(m)
for v in ('205',):
    print('=====',v,flush=True);print(adb('install','-r','-g',f'm/{v}.apk'));prefs()
    for p,want in (('/chain','chain2'),('/blank','end'),('/open','end')):
        o=opn(p);m=mark();sh('input tap 160 350');time.sleep(7);l=since(m);ck(f'{v} {p} opens',f'shown?p={want}' in l and 'LinkActivity' in front(),(f'first={"shown" in o} ',l[:400],front()))
        if p=='/chain': m=mark();sh('input tap 160 350');time.sleep(7);ck(f'{v} third site opens','shown?p=end' in since(m),since(m)[:300])
        if v=='205':
            if p=='/post': ck('sent as a form','POST localtest' in l,l)
            shot(p[1:]);m=mark();sh('input keyevent 4');time.sleep(4);ck(f'{v} {p} back returns to the page','LinkActivity' in front(),front())
opn('/ad',9);ck('advertisement window not opened','END' not in since(0)[-1:] and 'GET localtest.me:8080 /end' not in open('srv.log').read().split('/ad ')[-1])
for p in ('/tube','/tubeblank'):
    opn(p);sh('input tap 160 350');time.sleep(5);x=ui();print(texts(x)[:8]);shot(p[1:]);ck(p+': says blocked, page stays','האתר חסום' in x and 'LinkActivity' in front(),front());tap('חזרה');time.sleep(2);ck(p+': page still there','LinkActivity' in front())
opn('/tube');sh('input tap 160 350');time.sleep(5);tap('פתיחה עם קוד');time.sleep(3);ck('leads to the code screen','BlockActivity' in front(),front())
prefs('<set name="okSites"><string>youtube.com</string></set>');opn('/tube');sh('input tap 160 350');time.sleep(12);shot('tubeok');x=ui();ck('site opened for good is open','האתר חסום' not in x and 'LinkActivity' in front(),front())
prefs();print(sh('iptables -I OUTPUT -p tcp --dport 443 -m string --string family.cloudflare-dns.com --algo bm -j DROP 2>&1'))
opn('/link',22);m=mark();sh('input tap 160 350');time.sleep(22);ck('one check service down: still opens','shown?p=end' in since(m),since(m)[:300])
prefs();sh(f'am start -n {P}/com.uziel.robot.LinkActivity -a android.intent.action.VIEW -d https://www.redgifs.com/');time.sleep(22);ck('second service blocks an improper site','BlockActivity' in front(),front())
prefs();sh('iptables -F OUTPUT');sh(f'am start -n {P}/com.uziel.robot.LinkActivity -a android.intent.action.VIEW -d https://www.redgifs.com/');time.sleep(10);ck('first service blocks it too','BlockActivity' in front(),front())
prefs();sh(f'am start -n {P}/com.uziel.robot.LinkActivity -a android.intent.action.VIEW -d https://www.kolzchut.org.il/he/');time.sleep(14);shot('kz');ck('a real site opens','LinkActivity' in front())
prefs();sh('iptables -I OUTPUT -p tcp --dport 443 -j DROP; ip6tables -I OUTPUT -p tcp --dport 443 -j DROP');opn('/link',50);x=ui();print(texts(x));ck('no check at all: not called blocked','BlockActivity' not in front(),front())
print(sh('logcat -d -b crash | tail -20'));print('BAD',bad);srv.kill()
