// Re-create the guide's simulated 2x lens screenshots from the local
// caption script. All fixtures are invented. The browser is offline.
'use strict';
const {chromium}=require('playwright');
const {join}=require('node:path');
const {pathToFileURL}=require('node:url');
const {mkdirSync}=require('node:fs');
const assert=require('node:assert/strict');
const folder=process.env.FIELD_LENS_SHOTS||join(__dirname,'..','preview');
mkdirSync(folder,{recursive:true});
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined,headless:true});
  try{
    const page=await browser.newPage({offline:true,viewport:{width:1180,height:960},deviceScaleFactor:2,locale:'zh-TW'});
    await page.goto(pathToFileURL(join(__dirname,'..','鏡片預覽.html')).href+'#subtitle');
    assert.equal(await page.locator('#subtitle').getAttribute('aria-pressed'),'true');
    await page.addStyleTag({content:'#display{width:540px;height:220px;background:#020704;filter:none;position:fixed;top:0;left:0;z-index:100;pointer-events:none}'});
    await page.evaluate(()=>document.fonts.ready);
    for(const [index,key] of [[0,'ready'],[2,'waiting'],[3,'source'],[4,'first'],[6,'english'],[7,'stop']]){
      await page.locator('#steps button').nth(index).click();
      const disp=page.locator('#display');
      const png=await disp.screenshot({path:join(folder,'subtitle-lens-'+key+'.png')});
      assert.equal(png.readUInt32BE(16),1080);
      assert.equal(png.readUInt32BE(20),440);
      console.log('OK',key,await disp.getAttribute('aria-label'));
    }
  }finally{await browser.close()}
})().catch(err=>{console.error(err.message);process.exitCode=1});
