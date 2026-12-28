import http.server,sys
A='http://lvh.me:8080';B='http://localtest.me:8080'
full='style="position:fixed;inset:0;background:#cde;font-size:40px;display:block"'
P={'/link':f'<a {full} href="{B}/end">x</a>','/chain':f'<a {full} href="{B}/chain2">x</a>','/chain2':f'<a {full} href="http://127.0.0.1.nip.io:8080/end">x</a>',
'/blank':f'<a {full} target="_blank" href="{B}/end">x</a>','/noop':f'<a {full} target="_blank" rel="noopener noreferrer" href="{B}/end">x</a>',
'/open':f'<div {full} onclick="var w=window.open(\'\',\'_blank\');setTimeout(function(){{w.location=\'{B}/end\'}},800)">x</div>',
'/openlate':f'<div {full} onclick="setTimeout(function(){{window.open(\'{B}/end\')}},700)">x</div>',
'/post':f'<form method=post target="_blank" action="{B}/end"><button {full} name=a value=1>x</button></form>',
'/write':f'<div {full} onclick="var w=window.open();w.document.write(\'<h1>DOC</h1><img src={A}/shown?p=doc>\');w.document.close()">x</div>',
'/tube':f'<a {full} href="https://www.youtube.com/watch?v=1">x</a>','/tubeblank':f'<a {full} target=_blank href="https://www.youtube.com/watch?v=1">x</a>',
'/ad':f'<div {full}>ad</div><script>setTimeout(function(){{window.open("{B}/end")}},1500)</script>','/end':'<h1>END</h1>'}
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(s):
        p=s.path.split('?')[0];print(s.command,s.headers.get('Host'),s.path,'ref='+str(s.headers.get('Referer')),flush=True)
        b=('<meta name=viewport content="width=device-width">'+P.get(p,'')+f'<script>setTimeout(function(){{if(document.visibilityState=="visible")new Image().src="/shown?p={p[1:]}&r="+Math.random()}},600);addEventListener("pageshow",function(e){{if(e.persisted)new Image().src="/shown?p={p[1:]}&back"}})</script>').encode() if p in P else b''
        s.send_response(200 if p in P else 204);s.send_header('Content-Type','text/html');s.send_header('Cache-Control','no-store');s.end_headers();s.wfile.write(b)
    def do_POST(s): s.rfile.read(int(s.headers.get('Content-Length',0)));s.do_GET()
    def log_message(*a): pass
http.server.ThreadingHTTPServer(('',8080),H).serve_forever()
