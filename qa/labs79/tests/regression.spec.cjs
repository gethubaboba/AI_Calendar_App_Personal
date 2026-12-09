const {test,expect}=require('./fixtures.cjs');
const {AuthPage,CalendarPage}=require('../pages/index.cjs');
const AxeBuilder=require('@axe-core/playwright').default;
test('REG01 поля редактора связаны с подписями',async({signed:page})=>{
  const e=await(await new CalendarPage(page).open()).create();
  await expect(e.root.getByLabel('Название *',{exact:true})).toHaveCount(1);
  await expect(e.root.getByLabel('Описание',{exact:true})).toHaveCount(1);
  await expect(e.root.getByLabel('Дата *',{exact:true})).toHaveCount(1);
});
test('REG02 фокус не выходит из модального редактора',async({signed:page})=>{
  const e=await(await new CalendarPage(page).open()).create();
  const save=e.root.getByRole('button',{name:'Создать',exact:true});
  await expect(save).toBeEnabled();await save.focus();await page.keyboard.press('Tab');
  expect(await e.root.evaluate(el=>el.contains(document.activeElement))).toBe(true);
  await page.keyboard.press('Escape');await expect(e.root).toBeHidden();
});
test('REG03 достаточный контраст формы входа',async({page},info)=>{
  await new AuthPage(page).open();
  const result=await new AxeBuilder({page}).withRules(['color-contrast']).analyze();
  await info.attach('axe-contrast.json',{body:JSON.stringify(result,null,2),contentType:'application/json'});
  expect(result.violations).toEqual([]);
});
