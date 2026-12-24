const [,,digits,cmd,...a]=process.argv,te=new TextEncoder(),S=crypto.subtle,U='http://localhost:8080';
const k0=await S.importKey('raw',te.encode(digits),'PBKDF2',false,['deriveBits']),d=new Uint8Array(await S.deriveBits({name:'PBKDF2',hash:'SHA-256',salt:te.encode('mishmeret-remote-v1'),iterations:300000},k0,384));
const K=await S.importKey('raw',d.slice(0,32),'AES-GCM',false,['encrypt','decrypt']),t=Buffer.from(d.slice(32,48)).toString('hex');
const call=async o=>{const r=await fetch(U+'/exec',{method:'POST',body:JSON.stringify({...o,t}),redirect:'manual'});return (await fetch(r.headers.get('location').replace('10.0.2.2','localhost'))).json()};
const put=async(b,id,o)=>{const iv=crypto.getRandomValues(new Uint8Array(12)),c=new Uint8Array(await S.encrypt({name:'AES-GCM',iv,additionalData:te.encode(b)},K,te.encode(JSON.stringify(o))));return call({op:'put',b,id,m:Buffer.concat([iv,c]).toString('base64')})};
const get=async b=>{const m=(await call({op:'get',b})).m,o={};for(const i in m){const x=Buffer.from(m[i],'base64');o[i]=JSON.parse(new TextDecoder().decode(await S.decrypt({name:'AES-GCM',iv:x.subarray(0,12),additionalData:te.encode(b)},K,x.subarray(12))))}return o};
const now=Date.now();
if(cmd==='report'){await put('r','aaaa11',{pc:'aaaa11',name:'מחשב חדש – הילדים',v:'3.6',at:now-120000,until:+a[0]?now+600000:0,open:+a[0]?'openid77':'',log:[{t:now-3600000,x:'⛔ נחסם: youtube.com'},{t:now-3000000,x:'🔑 הוקש קוד שגוי'},{t:now-60000,x:'📨 נשלחה בקשת אישור (משה): www.youtube.com'}]});await put('r','bbbb22',{pc:'bbbb22',name:'מחשב ישן',v:'3.6',at:now-8*3600000,until:0,open:'',log:[]})}
const mm=Math.floor(now/60000);
if(cmd==='visits'){await put('r','aaaa11v0',{vp:'aaaa11',v:[[mm-1500,'btl.gov.il',0],[mm-1480,'ynet.co.il',0]]});await put('r','aaaa11v1',{vp:'aaaa11',v:[[mm-50,'drive.google.com',0],[mm-20,'www-long-site-name.example.co.il',1],[mm-3,'gov.il',0]]})}
if(cmd==='ids')console.log('@@ ids '+JSON.stringify(await call({op:'get',b:'r',ids:['aaaa11','aaaa11v0','aaaa11v1','clraaaa11']}).then(r=>Object.keys(r.m))));
if(cmd==='show')console.log('@@ '+a[0]+' '+JSON.stringify(await get(a[0])));
