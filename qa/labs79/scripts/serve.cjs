const http = require('node:http');
const fs = require('node:fs/promises');
const path = require('node:path');
const root = path.resolve(__dirname, '../site');
const base = '/AI_Calendar_App_Personal';
http.createServer(async(req,res)=>{
  try {
    let url = new URL(req.url,'http://127.0.0.1');
    if(url.pathname==='/health') return res.end('ok');
    if(!url.pathname.startsWith(base+'/')) {res.writeHead(404);return res.end();}
    let target=path.resolve(root,'.'+decodeURIComponent(url.pathname.slice(base.length)));
    if(!target.startsWith(root+path.sep)) {res.writeHead(403);return res.end();}
    if((await fs.stat(target)).isDirectory())target=path.join(target,'index.html');
    const mime={'.html':'text/html; charset=utf-8','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.ico':'image/x-icon'};
    res.setHeader('Content-Type',mime[path.extname(target)]||'application/octet-stream');
    res.end(await fs.readFile(target));
  }catch{res.writeHead(404);res.end();}
}).listen(18030,'127.0.0.1');
