/**
 * Stateful integration for the fielddemo AVD. Execute the project's actual
 * SpareScript handlers with synthetic STT end events. All Agent responses are
 * from the Android test APK on the local emulator. Never launch this on a phone.
 */
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {request} from 'node:http';
import {setTimeout as wait} from 'node:timers/promises';
import {app,fixture,field} from '../lens-harness.mjs';

const options=JSON.parse(readFileSync(0,'utf8').replace(/^\uFEFF/,''));
assert(field&&app.id==='dev.fixture.field'&&options.package==='com.dog3c.fielddemo'&&/^emulator-\d+$/.test(options.serial));
assert(Number.isInteger(options.port)&&options.port>=1024&&options.port<65536);
assert(/^[A-Za-z0-9_-]{43}$/.test(options.key));
const lens=fixture();
const endpoints=new Map(app.requests.map(r=>[r.name,r]));
const story=process.argv.includes('--snow');
const inputs=story?[
  {pieces:['日本','有下雪嗎？'],response:'日本有些地區冬季會下雪。'},
  {pieces:['想去看雪，推薦哪一座城市？'],response:'可以看看北海道的札幌。從車站走到大通公園，沿途就能欣賞雪景。'},
  {pieces:['那裡現在幾度？'],response:'札幌目前有雪。氣溫為攝氏 1.5 度。'},
  {pieces:['把那裡的雪寫成一個小故事。'],response:readFileSync(new URL('../voice/res/raw/snow_story.txt',import.meta.url),'utf8').trim()},
  {pieces:['結束對話。']}
]:[
  {pieces:['日本','有下雪嗎？'],response:'日本有些地區冬季會下雪。'},
  {pieces:['我是說現在。'],response:'同一個對話，問的是日本目前有沒有下雪。'},
  {pieces:['測試札幌的天氣圖。'],response:'札幌目前有雪。氣溫為攝氏 1.5 度。'},
  {pieces:['測試長回答。'],response:Array.from({length:12},(_,n)=>'第'+(n+1)+'段，這是要在鏡片上分頁顯示的測試內容。').join('')+'回答結束。'},
  {pieces:['結束對話。']}
];

function exchange(entry,text=''){
  const ep=endpoints.get(entry.kind);
  assert.equal(ep.kind,'agent');assert(/^\d+$/.test(entry.arg));
  const path='/v1/spare/app/'+ep.path.replace('{arg}',entry.arg);
  assert(/^\/v1\/spare\/app\/[a-z]+(?:\/\d+)?$/.test(path));
  const payload=ep.method==='POST'?Buffer.from(JSON.stringify({
    app:app.id,arg:entry.arg,...(ep.voice?{text}:{})
  }),'utf8'):undefined;
  const headers={Host:'127.0.0.1:28791',Authorization:'Bearer '+options.key,
    'X-Spare-Protocol':'1','X-Spare-App':app.id,Connection:'close'};
  if(payload){headers['Content-Type']='application/json';headers['Content-Length']=payload.length;}
  return new Promise((resolve,reject)=>{
    const h=request({host:'127.0.0.1',port:options.port,path,headers,method:ep.method,agent:false},res=>{
      let size=0;const buffers=[];
      res.on('data',b=>{size+=b.length;if(size<12000)buffers.push(b);});
      res.on('end',()=>{
        try{
          assert.equal(res.statusCode,200,entry.kind+' status');assert(size<12000);
          const raw=JSON.parse(Buffer.concat(buffers).toString('utf8')),values={};
          for(const [dest,key] of Object.entries(ep.fields)){
            assert(Object.hasOwn(raw,key),entry.kind+' missing '+key);
            assert.equal(typeof raw[key],'string');assert(Buffer.byteLength(raw[key])<=63);
            values[dest]=raw[key];
          }
          if(Object.hasOwn(values,'tag'))assert.equal(values.tag,entry.arg);
          resolve(values);
        }catch(e){reject(e)}
      });
    });
    h.setTimeout(9500,()=>h.destroy(new Error('emulator request timeout')));
    h.on('error',reject);h.end(payload);
  });
}
let handled=0,which=0,piece=0,presses=0,launched=false,stopped=false;
const frames=new Map(),spoken=[],streamed=new Set();
let firstAt=Date.now();
const displayed=()=>[0,1,2,3,4].map(k=>lens.model['line'+k].text.trim()).join('');
const tick=async n=>{for(let at=0;at<n;at+=200){await wait(200);lens.advance(200);}};
async function processEvent(event){
  const test=inputs[which];
  if(event.kind==='cancelmic'){
    assert.equal(event.arg,'end');lens.reply({st:'done',tx:''},event.id);return;
  }
  let words='';
  if(event.kind==='voice'){
    assert(test&&launched&&!stopped);
    if(piece===test.pieces.length)return; // actual grace timer closes this empty pickup
    if(piece===0)spoken.push(which);
    words=test.pieces[piece++];
    if(piece>1)await tick(2200); // human pause
    lens.reply({st:'rec',tx:words},0);
    await tick(1200);
  }
  const packet=await exchange(event,words);
  if(event.kind==='permit'){
    assert.equal(packet.allow,event.arg);
    const pageList=[...frames.entries()].sort((a,b)=>a[0]-b[0]);
    assert.equal(pageList.length,lens.api.total-lens.api.answer+1);
    const text=pageList.map(item=>item[1]).join('');
    assert.equal(text,test.response,'all answer pages must be delivered in order');
    if(which===3)assert(pageList.length>=3);
    assert(!text.includes('暫時內容')&&!text.includes('圖卡上的按鈕'));
    console.log('PASS script '+(which+1)+' · pages='+pageList.length+' segments='+piece+' before next listen');
    frames.clear();which++;piece=0;
  }
  lens.reply(packet,event.id);
  if(event.kind==='voice'){
    if(!test.response){
      assert(packet.info.endsWith('s'),'local stop must not be submitted');
      assert.equal(lens.api.chain,0);assert.equal(lens.model.statebar.index,18);
      assert(displayed().endsWith(inputs[3].response.slice(-5)),'leave the last answer visible when stopped');
      stopped=true;return;
    }
    assert.equal(displayed(),test.pieces.slice(0,piece).join(''),'partial dictation on lens');
  }else if(event.kind==='senddraft'){
    assert(test.response);assert(packet.info.endsWith('w'));
    assert.equal(displayed(),test.pieces.join(''),'first full question before answer');
    assert.equal(lens.model.statebar.index,12);
  }else if(event.kind==='readpage'){
    if(!launched){
      // A recent, manually sent phone page takes priority on open. It must
      // never start listening until the simulated wearer's single double-tap.
      assert(/^9[89]\d{15}d$/.test(packet.info),'expected previously requested projection');
      assert.equal(lens.api.chain,0);assert(lens.model.mark.hidden);
      assert.equal(lens.calls.filter(c=>c.kind==='voice').length,0);
      launched=true;presses++;lens.api.ev_dblclick();return;
    }
    assert(['w','l','d'].includes(packet.info.at(-1)),'expected a conversation page');
    if(packet.info.endsWith('l'))streamed.add(which);
    if(packet.info.endsWith('d')&&lens.api.current>=lens.api.answer){
      assert(lens.model.mark.hidden&&lens.model.lead.hidden);
      for(let i=0;i<5;i++){
        const row=lens.model['line'+i];assert.equal(row.size,18);assert(!row.hidden);
        assert.equal(row.text,packet['r'+i]);
      }
      frames.set(lens.api.current,displayed());
    }
  }
}
lens.api.ev_open();
while(!stopped){
  if(Date.now()-firstAt>195000)throw Error('reader stalled at turn '+(which+1)+' · '+lens.api.mode);
  if(handled<lens.calls.length){await processEvent(lens.calls[handled++]);continue;}
  await tick(200);
}
assert.equal(presses,1);assert.deepEqual(spoken,[0,1,2,3,4]);
assert.equal(lens.calls.filter(r=>r.kind==='permit').length,4);
assert.equal(lens.calls.filter(r=>r.kind==='senddraft').length,4); // The stop phrase ends at /part, before /commit.
const voiceCount=lens.calls.filter(e=>e.kind==='voice').length;
await tick(4400);
assert.equal(lens.calls.filter(e=>e.kind==='voice').length,voiceCount);
lens.api.ev_close();assert(!lens.active);assert.equal(lens.api.chain,0);
console.log('PASS single double-press, four completed answers, '+streamed.size+' streamed turns and spoken stop');
