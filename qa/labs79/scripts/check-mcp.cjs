// Inspector connects only to a disposable labs79 API and never logs JWTs.
const {execFile}=require('node:child_process');
const execute=require('node:util').promisify(execFile);
const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const {randomUUID}=require('node:crypto');
const fetch=(url,options={})=>globalThis.fetch(url,{...options,signal:AbortSignal.timeout(15000)});
const API=process.env.QA_API_URL||'http://127.0.0.1:18080';
if(!/^http:\/\/(127\.0\.0\.1|localhost):18080$/.test(API)&&!(process.env.QA_DOCKER==='1'&&API==='http://api:8000'))throw Error('Use isolated labs79 API only');
async function main(){
  console.log('MCP QA: create disposable account');
  const account=await fetch(API+'/api/auth/register',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'mcp_'+randomUUID().replaceAll('-',''),password:'Disposable-QA-password-79!'})});
  assert.equal(account.status,201);
  const {access_token}=await account.json();
  const headers={'Content-Type':'application/json',Authorization:'Bearer '+access_token};
  const title='Inspector '+randomUUID();
  const event=await fetch(API+'/api/events',{method:'POST',headers,body:JSON.stringify({title,date:'2026-12-09'})});
  assert.equal(event.status,201);
  const inspector=path.resolve(__dirname,'../node_modules/@modelcontextprotocol/inspector/cli/build/index.js');
  const steps=[];
  async function run(method,args=[]){
    console.log('MCP Inspector: '+method+(args.includes('propose_change')?' propose_change':''));
    let result;
    try { result={status:0,...await execute(process.execPath,[inspector,API+'/api/agent/mcp','--transport','http','--method',method,'--header','Authorization: Bearer '+access_token,...args],{encoding:'utf8',timeout:45000,windowsHide:true})}; }
    catch(error){ result={status:error.code||1,stdout:error.stdout,stderr:error.stderr}; }
    const stdout=(result.stdout||'').replaceAll(access_token,'[REDACTED]');
    const stderr=(result.stderr||'').replaceAll(access_token,'[REDACTED]');
    steps.push({method,status:result.status,stdout,stderr});
    assert.equal(result.status,0,stderr);
    return JSON.parse(stdout);
  }
  const tools=await run('tools/list');
  assert.deepEqual(tools.tools.map(t=>t.name).sort(),['list_events','list_notes','propose_change']);
  const listed=await run('tools/call',['--tool-name','list_events','--tool-arg','from_date=2026-12-09','--tool-arg','to_date=2026-12-09']);
  assert.notEqual(listed.isError,true);
  assert.ok(JSON.stringify(listed).includes(title),'Inspector must read the event created in PostgreSQL');
  const proposal=await run('tools/call',['--tool-name','propose_change','--tool-arg','action=create','--tool-arg','kind=note','--tool-arg','fields='+JSON.stringify({title:'MCP preview',text:'From Inspector'})]);
  assert.notEqual(proposal.isError,true);
  const content=JSON.parse(proposal.content[0].text);
  const before=await(await fetch(API+'/api/notes',{headers})).json();
  assert.equal(before.length,0,'Preview must not write a note');
  assert.equal(typeof content.id,'string');
  const confirmed=await fetch(API+'/api/agent/confirm',{method:'POST',headers,body:JSON.stringify({proposal_id:content.id})});
  assert.equal(confirmed.status,200);
  const after=await(await fetch(API+'/api/notes',{headers})).json();
  assert.equal(after.length,1);
  const repeated=await fetch(API+'/api/agent/confirm',{method:'POST',headers,body:JSON.stringify({proposal_id:content.id})});
  assert.notEqual(repeated.status,200,'Proposal cannot be applied twice');
  const output={date:new Date().toISOString(),inspector:require('../node_modules/@modelcontextprotocol/inspector/package.json').version,passed:true,checks:['initialize and tools/list via official Inspector','tools/call reads PostgreSQL event','proposal only previews','explicit user confirmation writes one note','repeat confirmation rejected'],steps};
  fs.mkdirSync(path.resolve('artifacts'),{recursive:true});
  fs.writeFileSync(path.resolve('artifacts/mcp-inspector.json'),JSON.stringify(output,null,2));
  console.log('Official MCP Inspector: '+output.checks.length+' checks passed (JWT redacted)');
}
main().catch(error=>{console.error(error.message,error.cause?.message||'');process.exitCode=1;});
