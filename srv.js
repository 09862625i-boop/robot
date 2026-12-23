const http=require('http'),fs=require('fs'),vm=require('vm'),C={},P={},pend={};let n=0;
const g={JSON,String,CacheService:{getScriptCache:()=>({get:k=>k in C?C[k]:null,put:(k,v)=>{C[k]=v},remove:k=>{delete C[k]}})},PropertiesService:{getScriptProperties:()=>({getProperty:k=>k in P?P[k]:null,setProperty:(k,v)=>{P[k]=v},deleteProperty:k=>{delete P[k]}})},LockService:{getScriptLock:()=>({waitLock(){},releaseLock(){}})},ContentService:{MimeType:{},createTextOutput:t=>({setMimeType:()=>t})}};
vm.createContext(g);vm.runInContext(fs.readFileSync('Code.gs','utf8'),g);
http.createServer((q,r)=>{let b='';q.on('data',d=>b+=d);q.on('end',()=>{
 if(q.url.startsWith('/box.json'))return r.end(JSON.stringify({url:fs.existsSync('nobox')?'':'http://10.0.2.2:8080/exec'}));
 if(q.url.startsWith('/exec')){pend[++n]=g.doPost({postData:{contents:b}});r.statusCode=302;r.setHeader('location','http://10.0.2.2:8080/echo?'+n);return r.end()}
 if(q.url.startsWith('/echo'))return r.end(pend[q.url.split('?')[1]]); r.statusCode=404;r.end()})}).listen(8080);
