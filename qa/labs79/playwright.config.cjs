const {defineConfig,devices}=require('@playwright/test');
const baseURL=(process.env.QA_WEB_URL||'http://127.0.0.1:18030/AI_Calendar_App_Personal').replace(/\/$/,'')+'/';
const apiURL=process.env.QA_API_URL||'http://127.0.0.1:18080';
const artifacts=process.env.QA_ARTIFACTS||'artifacts';
if(!/^artifacts(?:\/[a-z0-9-]+)*$/.test(artifacts))throw Error('QA_ARTIFACTS must stay inside artifacts/');
const isolatedApi=/^http:\/\/(127\.0\.0\.1|localhost):18080$/.test(apiURL)||(process.env.QA_DOCKER==='1'&&apiURL==='http://api:8000');
if(!/^http:\/\/(127\.0\.0\.1|localhost):18030\//.test(baseURL)||!isolatedApi)throw Error('Use only the isolated labs79 loopback ports or its Docker api service');
module.exports=defineConfig({
  testDir:'./tests',fullyParallel:true,workers:process.env.CI?2:3,
  timeout:Number(process.env.QA_TIMEOUT||30000),expect:{timeout:10000},retries:process.env.CI?1:0,
  outputDir:artifacts+'/results',reporter:[['list'],['html',{outputFolder:artifacts+'/html',open:'never'}],['json',{outputFile:artifacts+'/results.json'}],['junit',{outputFile:artifacts+'/junit.xml'}]],
  use:{baseURL,trace:'retain-on-failure',screenshot:'only-on-failure',video:'retain-on-failure',locale:'ru-RU',timezoneId:'Europe/Moscow',colorScheme:'light'},
  projects:[
    {name:'chromium-desktop',use:{...devices['Desktop Chrome'],viewport:{width:1440,height:900}},testIgnore:/api\.spec/},
    {name:'firefox-desktop',use:{...devices['Desktop Firefox'],viewport:{width:1440,height:900}},testIgnore:/api\.spec/},
    {name:'chromium-mobile',use:{...devices['iPhone 13'],defaultBrowserType:'chromium',viewport:{width:375,height:812}},testIgnore:/api\.spec/},
    {name:'api',testMatch:/api\.spec/},
    ...(process.env.QA_EDGE==='1'?[{name:'edge-desktop',testMatch:/audit\.spec/,use:{browserName:'chromium',channel:'msedge',viewport:{width:1440,height:900}}}]:[]),
  ],
  webServer:{command:'node scripts/serve.cjs',url:'http://127.0.0.1:18030/health',reuseExistingServer:!process.env.CI},
});
