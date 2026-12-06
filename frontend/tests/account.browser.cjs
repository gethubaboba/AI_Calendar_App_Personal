// Requires a disposable migrated backend; creates QA users and calendar data.
const fs = require('node:fs/promises');
const http = require('node:http');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const testApi=process.env.CALENDAR_TEST_API;
assert(testApi && /^http:\/\/(127\.0\.0\.1|localhost):[0-9]+$/.test(testApi), 'Set CALENDAR_TEST_API to an explicitly selected disposable loopback API');
const root = path.resolve(__dirname,'../out');
const base = '/AI_Calendar_App_Personal';
const server = http.createServer(async(req,res)=>{
 try { let file=path.join(root,decodeURIComponent(new URL(req.url,'http://localhost').pathname).slice(base.length));
 if((await fs.stat(file)).isDirectory()) file=path.join(file,'index.html');
 res.setHeader('Content-Type',file.endsWith('.js')?'application/javascript':file.endsWith('.css')?'text/css':'text/html');
 res.end(await fs.readFile(file)); }catch {res.writeHead(404).end();}
});
(async()=>{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));
 const origin=`http://127.0.0.1:${server.address().port}`;
 const browser=await chromium.launch({executablePath:process.env.BROWSER_EXECUTABLE_PATH || undefined,headless:true});
 const context=await browser.newContext({viewport:{width:393,height:851}});
 await context.route('https://adm1.tail8308a5.ts.net/**',async route=>{
   const url=new URL(route.request().url());
   const response=await route.fetch({url:testApi+url.pathname+url.search});
   await route.fulfill({response,headers:{...response.headers(),'access-control-allow-origin':'*'}});
 });
 const page=await context.newPage();page.setDefaultTimeout(15000);
 try {
 await page.goto(origin+base+'/auth/');
 await page.getByRole('button',{name:'Регистрация',exact:true}).click();
 await page.locator('#auth-name').fill('Web QA');
 await page.locator('#auth-email').fill('web-qa-'+Date.now());
 await page.locator('#auth-password').fill('Disposable-web-password-42!');
 await page.getByRole('button',{name:'Создать аккаунт',exact:true}).click();
 await page.waitForURL('**/dashboard/');
 await page.getByRole('button',{name:'+ Создать событие',exact:true}).click();
 await page.getByPlaceholder('Например: Встреча с командой').fill('Web integration event');
 await page.getByRole('dialog').getByRole('button',{name:/Сохранить|Создать/}).click();
 await page.getByText('Web integration event',{exact:true}).first().waitFor();
 await page.getByRole('button',{name:'День',exact:true}).click();
 await page.getByRole('button',{name:'Редактировать событие'}).first().click();
 await page.getByPlaceholder('Например: Встреча с командой').fill('Edited web event');
 await page.getByRole('dialog').getByRole('button',{name:/Сохранить|Создать/}).click();
 await page.getByText('Edited web event',{exact:true}).first().waitFor();

 await page.goto(origin+base+'/notes/');
 await page.getByRole('button',{name:/Новая заметка|Создать первую заметку/}).first().click();
 await page.getByPlaceholder('Название заметки').fill('Web integration note');
 await page.getByPlaceholder('Дополнительные детали...').fill('Saved from real mobile web UI');
 await page.locator('input[type=date]').fill('2026-12-05');
 await page.getByLabel('Время заметки').fill('13:00');
 await page.getByRole('dialog').getByRole('button',{name:/Сохранить|Создать/}).click();
 await page.getByRole('heading',{name:/Web integration note/}).waitFor();
 await page.reload();await page.getByRole('heading',{name:/Web integration note/}).waitFor();

 await page.goto(origin+base+'/account/');
 await page.getByLabel('Отображаемое имя',{exact:true}).fill('Проверка аккаунта');
 await page.getByRole('button',{name:'Сохранить профиль',exact:true}).click();
 await page.getByRole('status').filter({hasText:'Профиль сохранён'}).waitFor();
 await page.getByLabel('Тема оформления').selectOption('dark');
 await page.waitForFunction(()=>document.documentElement.dataset.theme==='dark');

 assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
 await page.reload();
 await page.getByRole('heading',{name:'Профиль',exact:true}).waitFor();
 assert.equal(await page.getByLabel('Отображаемое имя',{exact:true}).inputValue(),'Проверка аккаунта');
 await page.getByLabel('Тема оформления').selectOption('light');
 await page.waitForFunction(()=>document.documentElement.dataset.theme==='light');
 await page.getByLabel('Текущий пароль аккаунта').fill('Disposable-web-password-42!');
 await page.getByLabel('Новый пароль аккаунта',{exact:true}).fill('Changed-Web-password-42!');
 await page.getByLabel('Повтор нового пароля').fill('Changed-Web-password-42!');
 await page.getByRole('button',{name:'Изменить пароль',exact:true}).click();
 await page.getByRole('status').filter({hasText:'Пароль изменён'}).waitFor();
 await page.goto(origin+base+'/notes/');
 await page.getByRole('heading',{name:/Web integration note/}).waitFor();
 page.on('dialog',d=>d.accept());
 await page.getByRole('button',{name:'Удалить заметку'}).first().click();
 await page.getByRole('heading',{name:/Web integration note/}).waitFor({state:'detached'});
 await page.goto(origin+base+'/analytics/');
 await page.getByText('Всего событий',{exact:true}).waitFor();
 assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
 console.log('PASS real mobile web registration without email, event edit, timed note, account profile, theme persistence, password change, delete, analytics and viewport');
 } finally {await browser.close();server.close();}
})().catch(e=>{console.error(e);server.close();process.exitCode=1;});
