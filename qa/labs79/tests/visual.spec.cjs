const {test,expect}=require('./fixtures.cjs');
const {AuthPage}=require('../pages/index.cjs');
test('VIS01 форма входа соответствует утверждённому снимку',async({page})=>{
  await new AuthPage(page).open();
  await expect(page).toHaveScreenshot('auth.png',{fullPage:true,animations:'disabled',maxDiffPixelRatio:0.005});
});
