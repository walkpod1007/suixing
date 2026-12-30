// Offline contract checks. This is not Spare's compiler, firmware or BLE simulator.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {manifest as m,program,factory,sprites} from '../glasses/lens-preview.mjs';
const build=vm.runInNewContext(factory(),{TextEncoder},{timeout:200});
const lens=()=>build(m.ui);
const arrows=['g_pause','g_straight','g_left','g_right','g_stayleft','g_stayright','g_uturn','g_circle','g_pin','g_stayleft','g_stayright'];
const words=['','直行','左轉','右轉','靠左','靠右','迴轉','第2出口','已抵達','稍向左轉','稍向右轉'];
const read=p=>readFileSync(new URL('../glasses/turn/'+p,import.meta.url));
const route=(n=3,mode='route',ttl=14)=>({dir:String(n),mode,turn:words[n],dist:n===8?'':'120 公尺',road:n===8?'':'示範路',ttl:String(ttl)});
const visible=l=>Object.values(l.cells).filter(e=>e.type==='image'&&!e.hidden).map(e=>e.id);
const only=(l,n)=>assert.deepEqual(visible(l),[arrows[n]]);
assert.match(m.id,/^dev\.[a-z0-9_-]+\.[a-z0-9_-]+$/);
assert(Buffer.byteLength(m.id)<=31&&Buffer.byteLength(m.name)<=23);
assert.deepEqual(m.permissions,['agent','screen']);
assert.equal(m.min_api,4);
assert.equal(m.requests.length,1);
assert.equal(m.requests[0].path,'turn/{arg}');
assert.equal(m.requests[0].kind,'agent');
assert.equal(m.requests[0].method,'GET');
assert.deepEqual(Object.keys(m.requests[0].fields),['dir','dist','road','turn','mode','ttl','tag']);
assert(!/persist\s|save\(|https?:|speech|microphone|location/.test(program));
assert(!/https?:|[a-z0-9]{40}/i.test(JSON.stringify(m)));
const labels=m.ui.filter(e=>e.type==='text');
assert(m.ui.length<=48);
assert.equal(new Set(m.ui.map(e=>e.id)).size,m.ui.length);
let packedPixels=0;
for(const item of m.ui){
  assert(item.x>=0&&item.y>=0&&item.x+item.w<=540&&item.y+item.h<=195);
  if(item.type==='text'){
    assert(item.size>=14&&item.h>=Math.ceil(item.size*1.3));
    assert(Buffer.byteLength(item.text)<=63);
    for(const other of labels)if(item!==other)assert(item.x+item.w<=other.x||item.x>=other.x+other.w||item.y+item.h<=other.y||item.y>=other.y+other.h);
  }
  if(item.type==='image'){
    const png=read('assets/'+item.src);
    assert.equal(sprites[item.id].split(',')[1],png.toString('base64'));
    assert.equal(png.readUInt32BE(16),item.w);assert.equal(png.readUInt32BE(20),item.h);
    assert.equal(png[25],0);assert(item.w<=128&&item.h<=128&&item.w%2===0);
    packedPixels+=item.w*item.h/2;
  }
}
assert.equal(read('icon.png').readUInt32BE(16),44);assert.equal(read('icon.png').readUInt32BE(20),44);
const reserve=32768-packedPixels-read('app.json').length;
assert(reserve>=6200);
console.log('Layout, app contract and PNGs OK. 4-bit image bytes',packedPixels,'remaining before code, icon and metadata',reserve);
for(let k=1;k<words.length;k++){
  const l=lens();l.open();only(l,0);
  l.reply(route(k));only(l,k);
  assert.equal(l.cells.source.hidden,false);assert.equal(l.cells.source.text,'Google Maps');
  assert.equal(l.cells.big.text,k===8?'已抵達':'120 公尺');
  assert.equal(l.cells.label.text,k===8?'隨行導航':words[k]);
  l.click();only(l,k);assert.equal(l.cells.big.text,words[k]);
  l.click();l.advance(1150);l.reply(route(k,'demo'));assert.match(l.cells.label.text,/^示範/);
  assert.equal(l.cells.source.hidden,true);
  l.advance(1150);l.reply(route(0,'idle'));only(l,0);
  l.close();assert.equal(l.timers,0);only(l,0);
}
{
  const l=lens();l.open();l.reply(route(3));
  for(let i=0;i<60;i++){l.advance(1150);l.reply(route(3));}
  assert(l.holds.length>=6&&l.holds.length<9);
  for(const h of l.holds)assert(h.mode===1&&h.seconds<=24);
  l.advance(1150);l.reply(route(0,'idle'));assert.equal(l.holds.at(-1).mode,0);
  l.advance(1150);l.reply({...route(),turn:'請看手機',dir:'0',road:''});only(l,0);assert.equal(l.cells.big.text,'請看手機');assert.equal(l.cells.roadline.text,'請確認步行指示');
  l.advance(1150);l.reply({...route(),dist:'誤差約 38 公尺',turn:'核對位置',road:'定位改善後自動恢復',dir:'0'});only(l,0);
  assert.equal(l.cells.label.text,'誤差約 38 公尺');assert.equal(l.cells.big.text,'核對位置');assert.equal(l.cells.roadline.text,'定位改善後自動恢復');
  l.advance(1150);l.reply({...route(),turn:'',road:'',dir:'0'});only(l,0);
  assert.equal(l.cells.big.text,'請看手機');assert.equal(l.cells.roadline.text,'請確認步行指示');
  l.close();assert.equal(l.holds.at(-1).mode,0);
  const older=build(m.ui,false);older.open();older.reply(route(3));older.close();assert.equal(older.holds.length,0);
}
for(const scenario of ['route','offline']){
  let l=lens();
  for(const line of read('scenarios/'+scenario+'.txt').toString().trim().split(/\r?\n/)){
    const [op,...args]=line.trim().split(' ');
    if(op==='connect')l.connect(Number(args[0]));
    else if(['open','close','click'].includes(op))l[op]();
    else if(op==='tick')l.advance(Number(args[0]));
    else if(op==='reply'){
      assert(l.pending,'reply must follow a request');
      l.reply(Object.fromEntries(args.map(a=>a.split('='))));
    }else if(op==='shot'){
      const expected={'turn-right':3,emphasis:3,straight:1,'turn-left':2,circle:7,arrived:8,idle:0,offline:0,agent:0,network:0,connected:5,expired:0,fresh:0};
      only(l,expected[args[0]]);
    }else assert.fail(op);
  }
  assert.equal(l.timers,0);
}
let l=lens();l.open();
l.reply(route(2),0);only(l,0);
l.reply(route(4),120);only(l,0);
l.reply(route(3));only(l,3);
l.advance(1150);l.reply(route(2),1);only(l,3);
l.reply(route(2,'route',1));only(l,2);
l.advance(1050);only(l,0);
l.advance(100);l.reply(route(4));l.advance(3510);only(l,0);
l.close();l.open();only(l,0);
l.reply(route(7));l.connect(false);l.advance(1200);only(l,0);
l.connect(true);l.advance(1200);l.reply({_err:'noagent'});only(l,0);assert(l.cells.roadline.text.includes('Spare'));
l.advance(1150);l.reply({...route(1),road:'一二三四五六七八九十非常長的路名'});assert.equal(l.cells.roadline.text,'一二三四五六七八九…');
l.close();l.reply(route(2));only(l,0);assert.equal(l.timers,0);
l=lens();l.open();l.advance(2750);l.reply(route(2));only(l,0);
l.close();l.open();l.reply({...route(1),dist:'',turn:'直行'});assert.equal(l.cells.big.text,'直行');
l.advance(1200);l.reply({...route(1),dist:'1,200 公尺',turn:'直行'});assert.equal(l.cells.big.text,'1,200 公尺');
for(const fault of [{_err:'net'},{_err:'auth'},{_err:'noagent'},{...route(),mode:'x'},{...route(),dir:'11'},route(3,'route',0),{...route(),turn:''}]){
  l.advance(1150);l.reply(fault);only(l,0);assert(!l.cells.roadline.text.includes('示範路'));
}
l.close();
const stress=lens();stress.open();
for(let n=0;n<1570;n++){
  const i=n%10+1;stress.reply(route(i));only(stress,i);
  stress.click();stress.advance(1150);
}
stress.close();
assert.equal(stress.requests.length,1571);
for(let i=1;i<stress.requests.length;i++)assert(stress.requests[i].ms-stress.requests[i-1].ms>=1000);
assert.equal(stress.timers,0);
console.log('10 maneuvers, 2 scenarios, timeout, disconnect, late replies, no-agent, cleanup and 30 simulated minutes OK');
