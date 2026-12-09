const {test:base,expect}=require('@playwright/test');
const {randomUUID}=require('node:crypto');
const API=process.env.QA_API_URL||'http://127.0.0.1:18080';
const PASSWORD='Disposable-QA-password-79!';
const ORIGINS=[new URL(process.env.QA_WEB_URL||'http://127.0.0.1:18030').origin,new URL(API).origin];
const test=base.extend({
  _safe: [async({context},use)=>{await context.route('**/*',async route=>{const url=new URL(route.request().url());if(url.origin==='https://qa.invalid'){const response=await route.fetch({url:API+url.pathname+url.search});return route.fulfill({response,headers:{...response.headers(),'access-control-allow-origin':'*'}});}return ORIGINS.includes(url.origin)?route.continue():route.abort();});await use();await context.unrouteAll({behavior:'ignoreErrors'});},{auto:true}],
  account:async({request},use)=>{
    const username='qa_'+randomUUID().replaceAll('-','');
    const response=await request.post(API+'/api/auth/register',{data:{username,name:'Лабораторный пользователь',password:PASSWORD}});
    if(response.status()!==201)throw Error('Fixture registration failed: '+await response.text());
    const tokens=await response.json();
    await use({username,password:PASSWORD,tokens,headers:{Authorization:'Bearer '+tokens.access_token}});
  },
  signed:async({page,account},use)=>{
    await page.addInitScript(tokens=>{if(sessionStorage.getItem('qa-auth'))return;sessionStorage.setItem('qa-auth','1');localStorage.setItem('access_token',tokens.access_token);localStorage.setItem('refresh_token',tokens.refresh_token);},account.tokens);
    await use(page);
  },
});
module.exports={test,expect,API,PASSWORD};
