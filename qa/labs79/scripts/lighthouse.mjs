import lighthouse from 'lighthouse';
import {launch} from 'chrome-launcher';
import {createRequire} from 'node:module';
import fs from 'node:fs/promises';
const require=createRequire(import.meta.url);
const {chromium}=require('playwright');
const browser=await launch({chromePath:chromium.executablePath(),chromeFlags:['--headless','--no-sandbox']});
try{
  const result=await lighthouse('http://127.0.0.1:18030/AI_Calendar_App_Personal/auth/',{port:browser.port,output:['html','json'],onlyCategories:['performance','accessibility','best-practices'],logLevel:'error'});
  await fs.writeFile('artifacts/lighthouse-auth.html',result.report[0]);
  await fs.writeFile('artifacts/lighthouse-auth.json',result.report[1]);
  const scores=Object.fromEntries(Object.entries(result.lhr.categories).map(([k,v])=>[k,Math.round(v.score*100)]));
  console.log(JSON.stringify(scores));
  if(Object.values(scores).some(x=>x<90))process.exitCode=1;
}finally{await browser.kill();}
