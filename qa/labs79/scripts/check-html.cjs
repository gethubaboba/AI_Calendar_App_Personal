const {spawnSync}=require('node:child_process');
const fs=require('node:fs');
const path=require('node:path');
const java=process.env.JAVA_HOME?path.join(process.env.JAVA_HOME,'bin',process.platform==='win32'?'java.exe':'java'):'java';
const result=spawnSync(java,['-jar','node_modules/vnu-jar/build/dist/vnu.jar','--skip-non-html','--format','json','--stdout','site'],{encoding:'utf8',timeout:120000,windowsHide:true,maxBuffer:8*1024*1024});
if(result.error)throw result.error;
if(![0,1].includes(result.status))throw Error(result.stderr||'Nu validator failed');
const report=JSON.parse(result.stdout);
fs.mkdirSync('artifacts',{recursive:true});
fs.writeFileSync(path.resolve('artifacts/html-validation.json'),JSON.stringify(report,null,2));
const errors=(report.messages||[]).filter(message=>message.type==='error');
console.log('Nu HTML errors: '+errors.length);
if(errors.length){console.error(JSON.stringify(errors,null,2));process.exitCode=1;}
