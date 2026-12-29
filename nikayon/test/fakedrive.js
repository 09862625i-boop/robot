// a pretend Google Drive that runs the real Code.gs. POST /exec answers with a redirect, like Google does.
const fs=require('fs'),vm=require('vm'),http=require('http'),crypto=require('crypto');
const DAY=864e5,now=Date.now(),iso=d=>new Date(now-d*DAY).toISOString(),files=new Map();
const add=(id,o)=>files.set(id,Object.assign({id,name:id,mimeType:'image/jpeg',size:'1000',modifiedTime:iso(100),shared:false,starred:false,parents:['folderPics0'],ownedByMe:true,trashed:false},o));
add('folderPics0',{name:'תמונות',mimeType:'application/vnd.google-apps.folder',parents:['rootroot00']});add('folderShot0',{name:'Screenshots',mimeType:'application/vnd.google-apps.folder',parents:['folderPics0']});
add('photoOrig00',{name:'חתונה.jpg',size:'5000000',md5Checksum:'aa',modifiedTime:iso(400),hasThumbnail:true,imageMediaMetadata:{width:4000,height:3000,cameraMake:'X'}});
add('photoCopy01',{name:'חתונה (1).jpg',size:'5000000',md5Checksum:'aa',modifiedTime:iso(300),hasThumbnail:true});
add('photoCopy02',{name:'עותק של חתונה.jpg',size:'5000000',md5Checksum:'aa',modifiedTime:iso(500),shared:true,hasThumbnail:true});
add('shotOld0000',{name:'a.png',parents:['folderShot0'],size:'300000',md5Checksum:'s1'});add('shotTall000',{name:'IMG-9.jpg',size:'200000',md5Checksum:'s2',imageMediaMetadata:{width:1080,height:2340}});
add('videoOld000',{name:'סרטון ישן.mp4',mimeType:'video/mp4',size:'900000000',md5Checksum:'v',modifiedTime:iso(700)});
add('gdocPlan000',{name:'תוכנית עסקית',mimeType:'application/vnd.google-apps.document',size:undefined,quotaBytesUsed:'1024'});add('scriptBox00',{name:'דוור',mimeType:'application/vnd.google-apps.script',size:undefined});
add('apkOldFile0',{name:'app-debug.apk',mimeType:'application/vnd.android.package-archive',size:'9000000',md5Checksum:'k'});add('emptyFile00',{name:'ריק.txt',mimeType:'text/plain',size:'0',md5Checksum:'e'});
add('pdfRecent00',{name:'חוזה.pdf',mimeType:'application/pdf',size:'2000000',md5Checksum:'p',viewedByMeTime:iso(2)});add('notMine0000',{name:'של שיר.pdf',mimeType:'application/pdf',ownedByMe:false});
add('trashOld000',{name:'כבר באשפה.jpg',trashed:true,trashedTime:iso(3)});
for(let i=0;i<2500;i++)add('bulk'+String(i).padStart(8,'0'),{name:'מוזיקה '+i+'.mp3',mimeType:'audio/mpeg',size:'4000000',md5Checksum:'b'+i,parents:['rootroot00']});
let flaky=new Set(['bulk00000003']),calls=0;const PNG=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==','base64');
const res=(c,b,t)=>({getResponseCode:()=>c,getContentText:()=>String(b),getBlob:()=>({getContentType:()=>t||'application/json',getBytes:()=>b})});
function api(r){calls++;if(r.url.startsWith('https://thumb/'))return res(200,PNG,'image/png');if(r.headers.Authorization!=='Bearer T')return res(401,'no');
 const u=new URL(r.url),p=u.pathname.replace('/drive/v3/','');if(p==='about'){let t=0;files.forEach(f=>t+=+(f.size||0));return res(200,JSON.stringify({user:{emailAddress:'uziel@test.com'},storageQuota:{limit:'16106127360',usage:String(t),usageInDrive:String(t)}}))}
 if(p==='files'){const q=u.searchParams.get('q');let l=[...files.values()].filter(f=>f.trashed===/trashed=true/.test(q));const F='application/vnd.google-apps.folder';l=q.startsWith('mimeType=')?l.filter(f=>f.mimeType===F):l.filter(f=>f.mimeType!==F&&f.ownedByMe);const s=+(u.searchParams.get('pageToken')||0);return res(200,JSON.stringify({files:l.slice(s,s+1000),nextPageToken:s+1000<l.length?String(s+1000):undefined}))}
 const id=p.replace('files/',''),f=files.get(id);if(!f)return res(404,'{}');if(flaky.has(id)&&r.method==='patch'){flaky.delete(id);return res(403,'{"reason":"userRateLimitExceeded"}')}
 if(r.method==='patch'){if(!f.ownedByMe)return res(403,'no');f.trashed=JSON.parse(r.payload).trashed;f.trashedTime=iso(0);return res(200,'{}')}if(r.method==='delete'){files.delete(id);return res(204,'')}
 return res(200,JSON.stringify({trashed:f.trashed,ownedByMe:f.ownedByMe,thumbnailLink:f.hasThumbnail?'https://thumb/'+id+'=s220':undefined}))}
const props={},port=+process.argv[2]||8099,host=process.argv[3]||'10.0.2.2';
const ctx={PropertiesService:{getScriptProperties:()=>({getProperty:k=>props[k]||null,setProperty:(k,v)=>{props[k]=v},deleteAllProperties:()=>{for(const k in props)delete props[k]}})},Utilities:{getUuid:()=>crypto.randomUUID(),sleep(){},base64Encode:b=>Buffer.from(b).toString('base64')},
 ScriptApp:{getOAuthToken:()=>'T',getService:()=>({getUrl:()=>'http://'+host+':'+port+'/exec'})},UrlFetchApp:{fetchAll:a=>a.map(api)},HtmlService:{createHtmlOutput:h=>({h,setTitle(){return this}})},ContentService:{MimeType:{JSON:1},createTextOutput:s=>({s,setMimeType(){return this}})},DriveApp:{}};
vm.createContext(ctx);vm.runInContext(fs.readFileSync(__dirname+'/../drive/Code.gs','utf8'),ctx);
const out=new Map();let n=0;
http.createServer((q,r)=>{let b='';q.on('data',d=>b+=d).on('end',()=>{const u=q.url;
 if(u==='/state'){r.setHeader('content-type','application/json');return r.end(JSON.stringify({live:[...files.values()].filter(f=>!f.trashed).map(f=>f.id),trash:[...files.values()].filter(f=>f.trashed).map(f=>f.id),calls}))}
 if(q.method==='POST'){const k='/echo'+(++n);out.set(k,ctx.doPost({postData:{contents:b}}).s);r.writeHead(302,{Location:k});return r.end()}
 if(out.has(u))return r.end(out.get(u));r.setHeader('content-type','text/html; charset=utf-8');r.end(ctx.doGet().h)})}).listen(port,()=>console.log('up'));
