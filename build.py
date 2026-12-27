# אורז את "ניקיון למחשב": קובץ התקנה (ZIP) וקובצי עדכון. הרצה: python3 build.py
import os,zipfile,hashlib,json
os.chdir(os.path.dirname(os.path.abspath(__file__)))
out=os.environ.get('OUT','../updates/pc-nikayon');os.makedirs(out,exist_ok=True)
def data(n):
    b=open('files/'+n,'rb').read()
    if n.endswith(('.ps1','.xaml')): b=b'\xef\xbb\xbf'+b.decode('utf-8-sig').replace('\r','').replace('\n','\r\n').encode()   # Windows PowerShell needs the mark to read Hebrew
    return b
names=sorted(os.listdir('files'))
def pack(path,items):
    with zipfile.ZipFile(path,'w',zipfile.ZIP_DEFLATED) as z:
        for n,b in items: z.writestr(zipfile.ZipInfo(n,(2026,1,1,0,0,0)),b,zipfile.ZIP_DEFLATED)
pack(out+'/files.zip',[(n,data(n)) for n in names])
bat=open('install.bat.src','rb').read().replace(b'\n',b'\r\n')
pack(out+'/nikayon-pc.zip',[('התקנה.bat',bat)]+[('files/'+n,data(n)) for n in names])
v=open('files/version.txt').read().strip()
json.dump({'version':v,'sha256':hashlib.sha256(open(out+'/files.zip','rb').read()).hexdigest().upper()},open(out+'/version.json','w'))
print(v,os.listdir(out))
