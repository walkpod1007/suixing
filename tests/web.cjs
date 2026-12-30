const {chromium}=require('playwright');const path=require('path'),fs=require('fs'),http=require('http'),assert=require('assert/strict');
const base=path.resolve(__dirname,'../web'),images=path.resolve(process.env.SUIXING_QA || path.join(require('os').tmpdir(),'suixing-web-tests'));
fs.mkdirSync(images,{recursive:true});
const types={'js':'text/javascript','css':'text/css','html':'text/html','svg':'image/svg+xml','webp':'image/webp'};
const server=http.createServer((req,res)=>{const s=new URL(req.url,'http://localhost').pathname.slice(1)||'index.html';if(!/^[a-zA-Z0-9_.-]+$/.test(s)||s.startsWith('.')||!fs.existsSync(path.join(base,s))){res.writeHead(404).end();return}
res.writeHead(200,{'Content-Type':types[s.split('.').at(-1)]+'; charset=utf-8'});res.end(fs.readFileSync(path.join(base,s)))});
(async()=>{await new Promise(r=>server.listen(0,'127.0.0.1',r));const origin=process.argv[2]||'http://127.0.0.1:'+server.address().port+'/';
const prefix=process.argv[2]?'remote':'local';const brows=await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true});
try{
const page=await brows.newPage({viewport:{width:1440,height:940},acceptDownloads:true,reducedMotion:'reduce'});
const errors=[];page.on('pageerror',e=>errors.push(String(e).slice(0,98)));page.on('response',r=>{if(r.status()>=400)errors.push([r.status(),r.url().slice(0,123)])});
await page.goto(origin,{waitUntil:'load',timeout:45000});console.log('url:',page.url(),await page.title());
for(const w of [1440,1280,880,768,700,560,412,375,320]){
await page.setViewportSize({width:w,height:w>800?920:840});const t=await page.evaluate(()=>({width:document.documentElement.scrollWidth,failed:[...document.querySelectorAll('img')].filter(el=>!el.naturalWidth).length,cta:document.querySelector('.ctas').getBoundingClientRect().bottom}));
console.log(w,t.width,t.failed,t.cta);
if(t.width>w||t.failed)errors.push([w,t]);
if([1440,768,412,320].includes(w))await page.screenshot({path:path.join(images,prefix+'-'+w+'.png')});
if([1440,412].includes(w))await page.screenshot({path:path.join(images,prefix+'-full-'+w+'.png'),fullPage:true})}
await page.setViewportSize({width:1300,height:940});
await page.locator('#install').scrollIntoViewIfNeeded();
await page.locator('.scan img').screenshot({path:path.join(images,prefix+'-qr.png')});
await page.screenshot({path:path.join(images,prefix+'-install.png')});
await page.evaluate(()=>window.scrollTo(0,0));
for(let i of [1,2,0]){await page.locator('[data-scene="'+i+'"]').click();assert.equal(await page.locator('.modes [aria-pressed=true]').getAttribute('data-scene'),String(i))}
for(const el of await page.locator('[data-feature]').all()){await el.click();const name=await el.getAttribute("data-feature");await page.locator('#phone').evaluate(el=>el.decode());assert((await page.locator('#phone').getAttribute('src')).includes(name));if(name==='maps')await page.locator('#features').screenshot({path:path.join(images,prefix+'-features.png')});}
const bad=await page.evaluate(()=>[...document.links].map(a=>a.getAttribute("href")).filter(h=>h.startsWith('#')&&!document.getElementById(h.slice(1))));assert.deepEqual(bad,[]);
await page.goto(new URL('workshop.html',origin).href,{waitUntil:'load'});
await page.screenshot({path:path.join(images,prefix+'-builder.png')});
let net=0;const hit=r=>{net++;console.log('Unexpected request:',r.method(),r.resourceType(),new URL(r.url()).pathname)};page.on('request',hit);
for(const badId of ['dev.fixture.field','dev.bad.field/extra','https://example.org/project','a b.c.d']){await page.fill('#identity',badId);await page.locator('#generate').click();assert.match(await page.locator('#result').textContent(),/請填入/)}
for(const name of ['field','caption','turn','translate','record']){
await page.selectOption('#choice',name);await page.fill('#identity','dev.fresh.'+name);
if(prefix==='remote'){await page.locator('#generate').click();assert.equal(JSON.parse(await page.inputValue('#contents')).id,'dev.fresh.'+name);await page.selectOption('#file','main.ss');assert.equal(await page.inputValue('#contents'),fs.readFileSync(path.resolve(__dirname,'../glasses',name,'main.ss'),'utf8').replaceAll('\r',''));await page.locator('#select-code').click();assert(await page.locator('#contents').evaluate(e=>e.selectionEnd===e.value.length));console.log('verified',name);continue}const [download]=await Promise.all([page.waitForEvent('download',{timeout:7500}),page.locator('#generate').click()]);await download.saveAs(path.join(images,prefix+'-'+name+'.zip'));console.log('zip',download.suggestedFilename())}
page.removeListener('request',hit);console.log('outgoing while building',net);assert.equal(net,0);
await page.goto(new URL('preview.html',origin).href);
for(const id of ['talk','cast','subtitle','interpret','integrated','memo','hud','walk','speech']){
 await page.locator('#'+id).click();assert.equal(await page.locator('#'+id).getAttribute('aria-pressed'),'true');
 await page.locator('#next').click();assert(await page.locator('#display').isVisible());
 if(id==='cast'){await page.fill('#castText','札幌的第一場雪');assert(await page.locator('#display').isVisible());}
 if(id==='walk')await page.screenshot({path:path.join(images,prefix+'-walk.png')});
}
console.log('9 lens modes + local text layout OK');
await page.goto(new URL('check.html',origin).href,{waitUntil:'load'});
for(const w of [320,375,412,760,1280]){
  await page.setViewportSize({width:w,height:880});
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
  if(w===412)await page.screenshot({path:path.join(images,prefix+'-check.png')});
}
await page.setViewportSize({width:375,height:840});
const record=code=>page.locator('[data-answer="'+code+'"]').click();
page.on('request',hit);
await record(1);await record(2);
assert(await page.locator('#help').isVisible());
assert(page.url().endsWith('/check.html'));
if(prefix==='local'){
  page.removeListener('request',hit);
  await page.reload({waitUntil:'load'});
  assert(await page.locator('#help').isVisible());
  page.on('request',hit);
}
await page.locator('#next').click();
for(const code of [1,3,1,3])await record(code);
const summary=await page.inputValue('#summary');
assert(summary.includes('接話　卡住')&&summary.includes('字幕　略過')&&summary.includes('地圖　通過'));
await page.locator('#wipe').click();
assert.equal(await page.inputValue('#summary'),summary);
await page.locator('#wipe').click();
assert.equal(await page.locator('#count').textContent(),'已記錄 0 / 6');
page.removeListener('request',hit);assert.equal(net,0);
console.log('6 field checks, no outgoing results, optional tab state and reset OK');
await page.setViewportSize({width:1300,height:940});
if(!process.argv[2])await import('./practice.mjs');
await page.goto(new URL('practice.html',origin).href);await page.screenshot({path:path.join(images,prefix+'-practice.png')});console.log('practice',await page.locator('#primary').innerText());await page.locator('#primary').click();console.log('next',await page.locator('#primary').innerText());console.log('errors',JSON.stringify(errors));if(errors.length)throw Error('browser errors')
}finally{await brows.close();server.close()}})().catch(e=>{console.error(e.message.slice(0,690));process.exitCode=1;server.close()})
