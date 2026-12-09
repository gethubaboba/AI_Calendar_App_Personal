const {test,expect}=require('./fixtures.cjs');
const {CalendarPage,AuthPage}=require('../pages/index.cjs');
const AxeBuilder=require('@axe-core/playwright').default;
const fs=require('node:fs/promises');
const path=require('node:path');
const artifacts=process.env.QA_ARTIFACTS||'artifacts';
test('A11Y01 WCAG AA основные экраны',async({signed:page},info)=>{
  const findings=[];
  for(const name of ['dashboard','notes','auth']){
    await page.goto('./'+name+'/');
    if(name==='dashboard')await expect(page.getByRole('button',{name:'Предыдущий период'})).toBeVisible();
    const result=await new AxeBuilder({page}).withTags(['wcag2a','wcag2aa','wcag21a','wcag21aa']).analyze();
    findings.push({page:name,violations:result.violations});
  }
  await info.attach('axe-full.json',{body:JSON.stringify(findings,null,2),contentType:'application/json'});
  await fs.writeFile(path.resolve(artifacts,'axe-'+info.project.name+'.json'),JSON.stringify(findings,null,2));
  expect(findings.flatMap(x=>x.violations.map(v=>({page:x.page,id:v.id,impact:v.impact,nodes:v.nodes.map(n=>n.target)})))).toEqual([]);
});
test('SHOT01 скриншоты диапазона разрешений',async({signed:page},info)=>{
  for(const width of [320,375,768,1440,1920]){
    await page.setViewportSize({width,height:width<768?812:1000});
    await new CalendarPage(page).open();
    await expect(page.getByRole('button',{name:'+ Создать событие',exact:true})).toBeVisible();
    await expect(page.getByText('Нет записей на этот день',{exact:true})).toBeVisible();
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
    expect(await page.locator('.calendar-month-grid button').evaluateAll(nodes=>nodes.every(el=>{const r=el.getBoundingClientRect();return r.width>=44&&r.height>=44;}))).toBe(true);
    await page.screenshot({path:artifacts+'/'+info.project.name+'-'+width+'.png',fullPage:true});
  }
});
