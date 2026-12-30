// Offline model of the SpareScript calls used by 隨行對話. Compile on Spare for hardware.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {app,field,source,layout,here,fixture} from './lens-harness.mjs';
assert.equal(app.id,field?'dev.fixture.field':'dev.fixture.talk');
assert.equal(app.min_api,4);
const pauseMs=field?6000:3000;
assert.deepEqual(app.permissions.slice().sort(),['agent','keys','microphone','screen']);
assert.equal(app.requests.length,11);
const [send,get]=app.requests;
assert.equal(send.method,'POST');assert.equal(send.path,'part');assert.equal(send.voice,true);
assert.equal(get.method,'GET');assert.equal(get.path,'front/{arg}');
assert.deepEqual(send.fields,get.fields);
assert.deepEqual(Object.values(get.fields),['tag','info','r0','r1','r2','r3','r4']);
assert(!/\b(save|load|persist|notify|show_card|http|clipboard)\b/.test(source));
for(const e of app.ui)assert(e.x>=0&&e.y>=0&&e.x+e.w<=540&&e.y+e.h<=195,e.id);
const rows=[0,1,2,3,4].map(n=>layout['line'+n]);
for(const [n,row] of rows.entries()){
  assert.equal(row.size,18);assert(row.w>=480);
  if(n<rows.length-1)assert(row.y+row.h<=rows[n+1].y);
  // Spare fonts have extra line-box padding. tests/optics.py checks the actual ink.
  else assert(row.y+row.size+6<=layout.statebar.y);
}
for(const label of app.ui.filter(el=>el.type==='text')){
  assert.equal(label.size,18,label.id);assert.equal(label.bold,false,label.id);
}
assert.equal(layout.track.w,60);assert.equal(layout.track.h,2);
assert.equal(layout.statebar.type,"image");
for(let n=0;n<23;n++){
  const glyph=here("assets/ui"+String(n).padStart(2,'0')+'.png');
  assert.equal(glyph.readUInt32BE(16),n<=10?8:field?76:128);
  assert.equal(glyph.readUInt32BE(20),16);
}
function countText(model){
  return Array.from({length:9},(_,i)=>model["digit"+(8-i)]).filter(d=>!d.hidden)
    .map(d=>d.index===10?'/':String(d.index)).join('');
}
const frame=(state,key,pg,last,first,...lines)=>({info:String(key).padStart(5,'0')+[pg,last,first].map(x=>String(x).padStart(4,'0')).join('')+(state==='lock'?'k':state[0]),
   r0:lines[0]||'',r1:lines[1]||'',r2:lines[2]||'',r3:lines[3]||'',r4:lines[4]||''});
const f=fixture();
f.api.ev_open();assert.equal(f.last.arg,'1');assert.equal(f.calls.length,1);
f.reply(frame('idle',0,1,1,1));assert.equal(f.model.lead.text,field?'隨行  ·  Gemini':'隨行對話');
f.advance(4000);assert.equal(f.calls.length,2,'only the idle receipt');
f.api.ev_dblclick();f.advance(200);assert.equal(f.last.kind,'voice');
const key=f.last.arg;
f.reply({st:'rec',tx:'測試'},0);assert.equal(f.model.lead.text,'正在聽');
f.api.ev_dblclick();f.advance(200);assert.equal(f.calls.length,3);
f.reply(frame('wait',key,1,1,2,'札幌在哪裡？'));
assert.equal(f.model.line0.text,'札幌在哪裡？');assert.equal(countText(f.model),'1/1');
f.advance(1000);assert.equal(Number(f.last.arg)%1000000000,key*10000+1);
const ready=frame('done',key,2,3,2,'札幌','在日本','北海道','的','西部。');
f.reply(ready,f.last.id-1);assert.equal(f.model.line0.text,'札幌在哪裡？');
f.reply(ready);assert(f.model.lead.hidden&&f.model.tip.hidden);
for(const row of rows)assert(!f.model[row.id].hidden&&f.model[row.id].text);
assert.equal(countText(f.model),'1/2');assert.equal(f.model.meter.w,30);
f.api.ev_click();const count=f.calls.length+1;f.advance(10000);
assert.equal(f.calls.length,count,'manual pause holds the current page');
f.api.ev_click();f.advance(7400);assert.equal(f.calls.length,count);
f.advance(200);assert.equal(Number(f.last.arg)%1000000000,key*10000+4);
f.reply(frame('done',key,3,3,2,'最後一頁。'));assert.equal(countText(f.model),'2/2');
f.api.ev_crown(-2);f.advance(1200);assert.equal(Number(f.last.arg)%1000000000,key*10000+2);
f.reply(frame('done',key,1,3,2,'札幌在哪裡？'));assert.equal(f.model.statebar.index,11);
f.api.ev_click();f.advance(1200);assert.equal(Number(f.last.arg)%1000000000,key*10000+3);
f.reply(ready);f.api.ev_dblclick();f.advance(1200);assert.equal(f.last.kind,'voice');
const key2=f.last.arg;assert.notEqual(key,key2);
f.reply(frame('wait',key2,1,1,2,'那裡冬天呢？'));
for(let i=0;i<56;i++){
  f.advance(1200);assert.equal(Number(f.last.arg)%1000000000,key2*10000+1);
  f.reply(frame('wait',key2,1,1,2,'那裡冬天呢？'));
}
f.advance(1200);f.reply(frame('live',key2,2,2,2,'冬天常下雪。'));
assert.equal(f.model.line0.text,'冬天常下雪。');assert.equal(f.model.statebar.index,15);
f.advance(1200);assert.equal(Number(f.last.arg)%1000000000,key2*10000+3);
f.reply(frame('done',key2,2,2,2,'冬天常下雪。'));
const doneCount=f.calls.length;
f.advance(80000);assert.equal(f.calls.length,doneCount+1);assert.equal(f.last.kind,'permit');assert.equal(f.last.arg,key2);
assert.deepEqual(f.holds.at(-1).slice(1),[0,0]);
assert(f.holds.filter(h=>h[1]).length>=10);
f.api.ev_close();assert(!f.active);
assert(rows.every(row=>!f.model[row.id].text));
f.api.ev_open();assert.equal(f.last.arg,'1');f.reply(frame('done',key2,2,2,2,'冬天常下雪。'));
assert.equal(f.model.line0.text,'冬天常下雪。');
assert.equal(f.calls.filter(c=>c.kind==='voice').length,2,'wake never resends');
f.api.ev_longpress();assert(f.exited);assert.deepEqual(f.holds.at(-1).slice(1),[0,0]);
f.api.ev_close();f.advance(10000);assert(!f.active);
const limited=fixture({online:false,screen:false});
limited.api.ev_open();assert.equal(limited.model.lead.text,'尚未連線');
limited.online(true);limited.api.ev_click();limited.advance(1200);
limited.reply(frame('lock',0,1,1,1));assert.equal(limited.model.lead.text,'請解鎖 Pixel');
limited.api.ev_dblclick();limited.advance(1400);limited.reply({_err:'perm'});
assert.equal(limited.model.lead.text,'無法聽寫');
limited.api.ev_dblclick();limited.advance(44000);
assert.equal(limited.model.lead.text,'已暫停');
limited.api.ev_close();assert.equal(limited.holds.length,0);
const cached=fixture();cached.api.ev_open();cached.reply({_err:'net'});cached.advance(1600);
cached.reply(frame('done',12,2,2,2,'新內容。'));
assert.equal(cached.model.line0.text,'新內容。','fresh matching tag wins over an old _err');
cached.api.ev_close();
const bad=fixture();bad.api.ev_open();bad.advance(38000);
assert.equal(bad.calls.length,3);assert.equal(bad.model.lead.text,'請確認連線');
bad.api.ev_close();assert(!bad.active);
console.log('Full-screen dialogue passed. Five rows, voice, polling, stale frames, long replies, page controls, sleep/wake, lock, disconnect and release.');

// First read after a process restart can use the reserved ID and a ten-digit ticket.
const restored=fixture();
restored.api.ev_open();
restored.reply(frame('done',99999,2,2,2,'札幌在日本北海道。'));
restored.advance(2400);assert.equal(restored.last.kind,'receipt');
restored.api.ev_crown(-1);restored.advance(1400);
assert.equal(restored.last.arg,'1999990002');
restored.reply(frame('done',99999,1,2,2,'札幌在哪裡？'));
assert.equal(restored.model.line0.text,'札幌在哪裡？');
restored.api.ev_click();restored.advance(1400);
assert.equal(restored.last.arg,'999990003');
restored.reply(frame('done',99999,2,2,2,'札幌在日本北海道。'));
assert.equal(restored.model.line0.text,'札幌在日本北海道。');
restored.api.ev_dblclick();restored.advance(1400);
assert.equal(restored.last.kind,'voice');const seq=restored.last.arg;
restored.advance(2000);
restored.reply(frame('part',seq,1,1,2,'那裡冬天呢？'));restored.advance(pauseMs+1000);
assert.equal(restored.last.kind,'senddraft');
restored.reply({_err:'net'});restored.advance(1400);
assert.equal(restored.last.kind,'readpage');
assert.equal(+restored.last.arg%1e9,seq*10000+1);
restored.reply(frame('done',seq,2,2,2,'那裡冬天常下雪。'));
assert.equal(restored.model.line0.text,'那裡冬天常下雪。');
assert.equal(restored.calls.filter(c=>c.kind==='voice').length,2);
assert.equal(restored.calls.filter(c=>c.kind==='senddraft').length,1);
restored.api.ev_close();
// Replay the Java-exported frames using the mapping in the installed manifest.
const sequence=readFileSync(new URL('./geometry/pages.txt',import.meta.url),'utf8');
const compare=fixture();let checked=0,rem=0;
for(const line of sequence.split(/\r?\n/)){
  const [cmd,val]=line.split(' ');
  if(cmd==='open')compare.api.ev_open();
  if(cmd==='tick'){rem+=Number(val);compare.advance(rem-rem%200);rem%=200;}
  if(cmd==='crown')compare.api.ev_crown(+val);
  if(cmd==='reply'){
    const p=Object.fromEntries(line.slice(6).split(' ').map(item=>item.split('=')));
    const json={tag:p.tag,info:p.info,r0:p.r0,r1:p.r1,r2:p.r2,r3:p.r3,r4:p.r4};
    assert.equal(compare.last.arg,p.tag);
    const mapped=Object.fromEntries(Object.entries(get.fields).map(([slot,field])=>[slot,json[field]]));
    compare.reply(mapped);
    for(let i=0;i<5;i++)assert.equal(compare.model['line'+i].text,json['r'+i]);
    checked++;
  }
}
assert.equal(checked,5);
console.log('Passed high ticket, readback, voice reply loss without resending and Java -> manifest -> actual lens source',checked,'pages');

// Only the wearer can start a chain. A completed final page and its
// single-use phone response unlock one follow-up while the same app is open.
assert.equal(app.requests[3].path,'ready/{arg}');
assert.equal(app.requests[4].kind,'dictate');
function newChain(){
  const p=fixture();p.api.ev_open();p.reply(frame('done',99999,2,2,2,'昨日測試以外的內容'));
  p.advance(3200);assert.equal(p.last.kind,'receipt');
  p.api.ev_dblclick();p.advance(1200);assert.equal(p.last.kind,'voice');return p;
}
function finishQuestion(p,parts=1){
  const voiceId=p.last.arg;
  p.reply(frame('wait',voiceId,1,1,2,'札幌在哪裡？'));p.advance(1200);
  p.reply(frame('live',voiceId,2,2,2,'位於北海道。'));p.advance(1200);
  assert.equal(p.last.kind,'readpage','a partial answer cannot open the microphone');
  p.reply(frame('done',voiceId,2,1+parts,2,'位於北海道。'));p.advance(1200);
  if(parts===1)assert.equal(p.last.kind,'permit');return voiceId;
}
const session=newChain();
for(let i=0;i<12;i++){
  const id=finishQuestion(session);
  session.reply({allow:id});session.advance(1200);assert.equal(session.last.kind,'voice');
  assert.notEqual(session.last.arg,id);
  assert.equal(session.model.statebar.index,20);assert.equal(session.model.line0.text,'位於北海道。');
  assert(!session.model.line0.hidden&&session.model.lead.hidden);
  session.reply({st:'rec',tx:'新的問題'},0);assert.equal(session.model.statebar.index,21);
  if(!i){session.advance(15400);assert.equal(session.last.kind,'voice','let a long question finish');}
}
session.reply(frame('stop',0,1,1,1));session.advance(32000);
assert.equal(session.model.statebar.index,18);
assert.equal(session.calls.filter(c=>c.kind==='voice').length,13);
for(let i=1;i<session.calls.length;i++)assert(session.calls[i].ms-session.calls[i-1].ms>=1000,'no polling faster than the phone limit');
session.api.ev_close();
for(const why of ['pause','silence','close','crown','refused','late','cancel','empty','network','reading']){
  const p=newChain(),id=finishQuestion(p);
  if(why==='refused')p.reply({allow:'0'});
  else if(why==='late'){p.advance(4600);p.reply({allow:id});}
  else if(why==='cancel'){p.api.ev_click();p.reply({allow:id});}
  else if(why==='reading'){p.api.ev_crown(-1);p.reply({allow:id});}
  else{
    p.reply({allow:id});p.advance(1200);assert.equal(p.last.kind,'voice');
    if(why==='pause')p.api.ev_click();
    if(why==='silence'){
      p.advance(15000);
      if(field){assert.equal(p.last.kind,'voice','a longer wait to ask the next question');p.advance(10000);}
    }
    if(why==='empty')p.reply({_err:'empty'});
    if(why==='crown')p.api.ev_crown(-1);
    if(why==='network')p.online(false);
    if(why==='close'){p.api.ev_close();p.api.ev_open();p.reply(frame('done',99999,2,2,2,'重開後的回答。'));}
    if(['silence','pause','crown'].includes(why)){assert.equal(p.last.kind,'cancelmic');assert.equal(p.last.arg,'stop');}
  }
  p.advance(48000);
  assert.equal(p.calls.filter(c=>c.kind==='voice').length,['refused','cancel','late','reading'].includes(why)?1:2,why);
  if(['pause','silence','empty'].includes(why)){assert.equal(p.model.line0.text,'位於北海道。');assert.equal(p.model.statebar.index,18);}
  p.api.ev_close();
}
const multiple=newChain(),id=finishQuestion(multiple,2);
assert.equal(multiple.last.kind,'receipt');multiple.advance(6600);
assert.equal(multiple.last.kind,'readpage');
multiple.reply(frame('done',id,3,3,2,'第二頁。'));multiple.advance(1400);
assert.equal(multiple.last.kind,'permit');
multiple.reply({allow:id});multiple.advance(1200);
assert.equal(multiple.last.kind,'voice');assert.equal(multiple.model.line0.text,'第二頁。');
multiple.api.ev_close();
console.log('Hands-free: 12 follow-ups, final-page gate, quiet timeout, local stop, cancel, replay, disconnect and pause passed');
const meterTest=fixture();
for(const [n,m] of [[1,1],[2,19],[10,99],[10,296],[131,1234],[9998,9999],[1,2]]){
  meterTest.api.pageMeter(n,m);assert.equal(countText(meterTest.model),n+'/'+m);
  const glyphs=Object.values(meterTest.model).filter(k=>k.id.startsWith('digit')&&!k.hidden);
  assert(Math.min(...glyphs.map(el=>el.x))>=meterTest.model.track.x+70);
  assert(glyphs.every(el=>el.y===174&&el.h===16&&el.x+el.w<=526));
}
meterTest.api.front(1);assert.equal(countText(meterTest.model),'');
console.log('Fixed footer, one to four digits and uniform text style passed.');

// Spare may split one question into several complete dictation results.
assert.equal(app.requests[5].path,'commit');assert(!app.requests[5].voice);
assert.equal(app.requests[6].path,'discard');
function speak(p,piece,text){
  const key=Number(p.last.arg)%100000;
  assert.equal(p.last.kind,'voice');
  p.advance(2200);
  p.reply(frame('part',key,piece,piece,piece+1,text));
  assert.equal(p.model.line0.text,text);assert.equal(p.model.statebar.index,22);
  assert.equal(p.last.kind,'voice');assert.equal(+p.last.arg,key+piece*100000);
  return key;
}
const gaps=newChain();
const joinedKey=speak(gaps,1,'札幌');
gaps.advance(pauseMs-200);
assert(gaps.model.meter.w<9&&gaps.model.meter.w>0);
gaps.reply({st:'rec',tx:'冬天'},0);
gaps.advance(2600);assert.equal(gaps.last.kind,'voice','speech near deadline avoids a cut');
assert.equal(gaps.model.statebar.index,21);
speak(gaps,2,'札幌冬天');gaps.advance(2000);gaps.reply({st:'rec',tx:'會下雪'},0);
speak(gaps,3,'札幌冬天會下雪嗎？');
gaps.advance(pauseMs);assert.equal(gaps.last.arg,'end');
gaps.advance(600);assert.equal(gaps.last.kind,'senddraft');assert.equal(+gaps.last.arg,300000+joinedKey);
gaps.reply(frame('wait',joinedKey,1,1,2,'札幌冬天會下雪嗎？'));
gaps.advance(1200);assert.equal(+gaps.last.arg%1e9,joinedKey*10000+1);
gaps.reply(frame('done',joinedKey,2,2,2,'會。'));
gaps.advance(1200);assert.equal(gaps.last.kind,'permit');
gaps.reply({allow:String(joinedKey)});gaps.advance(1200);assert.equal(gaps.last.kind,'voice');
assert.equal(gaps.calls.filter(c=>c.kind==='senddraft').length,1,'one send during a four-piece sequence');
gaps.api.ev_close();
for(const action of ['single','close','long','failure','network','spoken','late','early','empty','busy']){
  const p=newChain(),key=speak(p,1,'測試第一段');
  p.advance(1200);
  if(action==='single')p.api.ev_click();
  if(action==='close')p.api.ev_close();
  if(action==='long')p.api.ev_longpress();
  if(action==='failure')p.reply({_err:'net'});
  if(action==='network')p.online(false);
  if(action==='spoken')p.reply(frame('stop',0,1,1,1));
  if(action==='early')p.api.ev_dblclick();
  if(action==='empty')p.reply({_err:'empty'});
  if(action==='busy'){p.reply({_err:'busy'});p.advance(1200);assert.equal(p.last.kind,'voice');p.api.ev_click();}
  if(action==='late'){
    const prev=p.last.id;p.advance(pauseMs-1200);assert.equal(p.last.arg,'end');
    p.reply(frame('part',key,2,2,3,'測試第一段補充'),prev);assert.equal(p.last.kind,'voice');
    p.advance(pauseMs+2000);assert.equal(p.last.kind,'senddraft');assert.equal(+p.last.arg,200000+key);
  }
  if(action==='early'){p.advance(600);assert.equal(p.last.kind,'senddraft');}
  p.advance(9000);
  assert.equal(p.calls.filter(c=>c.kind==='senddraft').length,['late','early','empty'].includes(action)?1:0,action);
  if(['single','spoken','busy'].includes(action))assert.equal(p.model.line0.text,'昨日測試以外的內容');
  p.api.ev_close();
}
if(field){
  const p=newChain();speak(p,1,'請幫我找');
  p.advance(1200);p.reply({st:'rec',tx:''},0);
  p.advance(4400);p.reply({st:'rec',tx:''},0);p.advance(800);
  assert.equal(p.last.kind,'voice','wait from first mic-ready callback');
  p.advance(800);assert.equal(p.last.arg,'end','repeated empty events cannot extend recording');
  p.advance(600);assert.equal(p.last.kind,'senddraft');p.api.ev_close();
  const q=newChain();speak(q,1,'札幌');q.advance(1600);q.reply({_err:'empty'});q.advance(400);
  assert.equal(q.last.kind,'voice','reopen a silent mic within the same grace period');
  assert.equal(q.calls.filter(c=>c.kind==='voice').length,3);
  q.advance(3400);q.reply({st:'rec',tx:'冬天'},0);q.advance(1600);
  assert.equal(q.last.kind,'voice','voice at 5.4 seconds prevents early send');
  speak(q,2,'札幌冬天');q.advance(pauseMs+800);
  assert.equal(q.calls.filter(c=>c.kind==='senddraft').length,1);
  q.api.ev_close();
  // Verify configurable pauseSeconds (4s, 9s, 12s) encoded in ans = 1000 + pauseSec.
  for(const sec of [4,9,12]){
    const c=newChain();
    const k=Number(c.last.arg)%100000;
    c.advance(2200);
    c.reply(frame('part',k,1,1,1000+sec,'我明天要去京都'));
    c.advance(sec*1000-400);
    assert.equal(c.last.kind,'voice',sec+'s pause window stays open before deadline');
    assert(!c.calls.some(x=>x.kind==='senddraft'));
    c.advance(1200);
    assert.equal(c.calls.filter(x=>x.kind==='senddraft').length,1,sec+'s pause window commits cleanly after deadline');
    c.api.ev_close();
  }
}
// Run the real field state machine at its 200 ms timer resolution. The
// dictation service can signal readiness late, and its final phrase may
// arrive after the grace period even though live words arrived in time.
if(field){
  const tick=200, readyLimit=1400;
  let joined=0, afterDeadline=0, lateFinal=0, quiet=0;
  const begin=readyMs=>{
    const f=newChain(), key=speak(f,1,'如果我明天');
    f.advance(readyMs);
    f.reply({st:'rec',tx:''},0);
    return {f,key};
  };
  const sentOnce=(f,key,pieces)=>{
    const sends=f.calls.filter(c=>c.kind==='senddraft');
    assert.equal(sends.length,1,'send the complete question once');
    assert.equal(+sends[0].arg,pieces*100000+key);
    f.api.ev_close();
  };
  for(let readyMs=0;readyMs<=readyLimit;readyMs+=tick){
    for(let pause=0;pause<pauseMs;pause+=tick){
      for(const asr of [400,2600]){
        const {f,key}=begin(readyMs);
        f.advance(pause);
        assert.equal(f.last.kind,'voice','premature cutoff before speaking at '+pause+' ms');
        f.reply({st:'rec',tx:'去京都'},0);
        f.advance(asr);
        assert.equal(f.last.kind,'voice','cut off while waiting for a transcript');
        const text='如果我明天去京都要帶傘嗎？';
        f.reply(frame('part',key,2,2,3,text));
        assert.equal(f.model.line0.text,text);
        // A fast result can precede the next available request slot.
        for(let i=0;i<6&&+f.last.arg!==200000+key;i++)f.advance(tick);
        assert.equal(f.last.kind,'voice');
        assert.equal(+f.last.arg,200000+key);
        f.advance(pauseMs-tick);
        assert(!f.calls.some(c=>c.kind==='senddraft'));
        f.advance(800);
        sentOnce(f,key,2);
        joined++;
        if(pause+asr>=pauseMs)afterDeadline++;
      }
    }
    // A final chunk already in flight wins over the microphone stop event.
    const {f,key}=begin(readyMs);
    const pending=f.last.id;
    f.advance(pauseMs);
    assert.equal(f.last.kind,'cancelmic');
    f.reply(frame('part',key,2,2,3,'如果我明天去京都要帶傘嗎？'),pending);
    assert.equal(f.last.kind,'voice');
    f.advance(pauseMs+800);
    sentOnce(f,key,2);
    lateFinal++;
    const silent=begin(readyMs);
    silent.f.advance(pauseMs+600);
    sentOnce(silent.f,silent.key,1);
    quiet++;
  }
  console.log('Field timing: '+joined+' joined, '+afterDeadline+' at or after the deadline, '+lateFinal+' late finals, '+quiet+' silent stops.');
}
console.log('Pause guard passed for late speech, cancellation, timeout, early send, a busy mic, and combined replies.');
assert.equal(app.requests[7].path,'hud/{arg}');
assert(app.requests[8].voice&&app.requests[8].path==='pad');
assert(!app.requests[9].voice&&!app.requests[10].voice);
assert(app.ui.length<=48);
function commitVoice(words){
  const p=newChain(),key=speak(p,1,words);
  p.advance(pauseMs+600);assert.equal(p.last.kind,'senddraft');
  return [p,key];
}
// Real #21 landing, double click and automatic next capture. A prepared
// translation must not be mistaken for a normal "done" with auto-follow.
for(const [lang,number,source,translated,next,answer] of [
  ['日文',1,'こんにちは','你好','ありがとうございます','謝謝你'],
  ['英文',2,'Hello','你好','Thank you','謝謝你']
]){
  const p=fixture();p.api.sys=()=>0;p.api.ev_open();
  p.reply(frame('zero',0,0,0,0,lang+' → 繁中','雙擊後，直接說'+lang));
  p.advance(3200);
  assert.equal(p.model.lead.text,lang+' → 繁中');
  assert(!p.calls.some(c=>c.kind==='voice'),'a prepared page cannot record on open');
  p.api.ev_dblclick();p.advance(1200);assert.equal(p.last.kind,'voice');
  const key=speak(p,1,source);p.advance(pauseMs+600);
  assert.equal(p.last.kind,'senddraft');assert.equal(+p.last.arg,key+100000);
  p.reply(frame('book',key,0,6,number,source,translated,'','','● 請說　·　單擊結束'));
  assert.equal(p.api.panel,'b');assert.equal(p.model.line0.text,source);
  assert.equal(p.model.line1.text,translated);
  p.advance(1200);assert.equal(p.last.kind,'writepad');
  assert.equal(+p.last.arg,400100000+key);
  if(field){
    // Interpreter mode stays alive across > 60s ambient pauses and re-arms within ~1s after empty dictation.
    p.reply({_err:'empty'});
    p.advance(1000);assert.equal(p.last.kind,'writepad','fast 350ms+1s re-arm on silent interpreter gap');
    p.advance(65000);p.reply({_err:'empty'});
    p.advance(1000);assert.equal(p.api.panel,'b','interpreter survives 65s pause inside 120s window');
  }
  p.reply(frame('book',key,1,6,number,next,answer,'','','● 請說　·　單擊結束'));
  assert.equal(p.model.line0.text,next);assert.equal(p.model.line1.text,answer);
  p.api.ev_click();p.advance(2400);assert.equal(p.last.kind,'closepad');
  p.reply(frame('zero',0,0,0,0,'已結束即時翻譯','雙擊繼續提問'));
  assert.equal(p.api.panel,'');p.api.ev_close();
}
console.log('Direct translation passed. Two wearable languages, explicit start, continuous listening and manual stop.');
const demoStep=(dir=3,ttl=6)=>frame('navigation',0,dir,ttl,1,'示範 · 步行','右轉','120 公尺','示範路','單擊看進度');
{
  const [p,key]=commitVoice('測試導航箭頭');
  p.reply(frame('wait',key,1,1,2,'測試導航箭頭'));
  p.advance(1200);p.reply(demoStep());
  assert.equal(p.api.panel,'n');assert(!p.model.divider.hidden&&!p.model.fin3.hidden&&p.model.statebar.hidden);
  assert.equal(p.model.line2.text,'120 公尺');
  p.api.ev_click();p.advance(1200);
  assert.equal(p.last.kind,'poller');assert.equal(+p.last.arg%4,2);
  p.reply(frame('navigation',0,3,6,1,'示範 · 進度','右轉 120 公尺','全程剩餘 450 公尺','第 1 / 4 段','單擊回到轉向'));
  assert(p.model.line2.text.includes('全程剩餘'));
  p.api.ev_click();
  for(let i=0;i<40;i++){
    p.advance(1200);assert.equal(p.last.kind,'poller');assert.equal(+p.last.arg%4,0);
    p.reply(demoStep(i%11));
    for(const el of Object.values(p.model)){
      if(!el.hidden&&el.type==='rect')assert(el.x>=0&&el.x+el.w<=540&&el.y>=0&&el.y+el.h<=195,el.id);
    }
  }
  assert(p.holds.filter(x=>x[1]===1).length>=4);
  assert.equal(p.calls.filter(c=>c.kind==='permit').length,0,'never auto-listen on walk');
  p.api.ev_dblclick();p.advance(1200);assert.equal(p.last.kind,'voice');
  assert(p.model.fin3.hidden&&p.model.divider.hidden);
  assert.equal(p.model.line2.x,14);
  p.api.ev_close();
}
for(const reason of ['expired','lost','tag','offline','stopped','bad','delayed']){
  const p=fixture();p.api.ev_open();
  p.reply(demoStep(2,reason==='expired'?1:7));
  p.advance(1200);
  if(reason==='lost')p.advance(2000);
  if(reason==='tag'){p.reply({...demoStep(),tag:'stale'});p.advance(200);}
  if(reason==='offline'){p.online(false);p.advance(200);}
  if(reason==='stopped')p.reply(frame('zero',0,0,0,0,'導航頁已結束','雙擊繼續提問'));
  if(reason==='bad')p.reply(demoStep(12));
  if(reason==='delayed'){const late=p.last.id;p.advance(2800);p.reply(demoStep(),late);}
  assert(p.model.fin1.hidden&&p.model.shaft.hidden&&p.model.line2.hidden,reason);
  if(reason==='expired'){
    p.reply(demoStep());assert(!p.model.fin1.hidden&&!p.model.line2.hidden,'recovered route');
  }
  p.api.ev_close();
}
for(const stop of ['spoken','button','unworn','close','silence','lock','error']){
  const [p,id]=commitVoice('開始即時筆記');
  p.api.sys=k=>0;
  p.reply(frame('book',id,0,6,0,'即時筆記','逐段儲存','','','單擊結束'));
  p.advance(1200);assert.equal(p.last.kind,'writepad');assert.equal(+p.last.arg,400100000+id);
  p.reply({st:'rec',tx:'我'},0);assert(p.model.line4.text.includes('正在聽'));
  assert.equal(p.model.line0.text,'即時筆記','note mode must not render translation partials');
  p.reply(frame('book',id,1,6,0,'即時筆記','已存一段','要記得帶雨傘','','單擊結束'));
  assert.equal(p.model.line2.text,'要記得帶雨傘');
  p.advance(1200);assert.equal(+p.last.arg,400200000+id);
  if(stop==='spoken')p.reply(frame('zero',0,0,0,0,'已存一段','雙擊繼續提問'));
  if(stop==='button'){
    const held=p.last.id;
    p.api.ev_click();assert.equal(p.last.arg,'end');
    p.reply(frame('book',id,2,6,0,'即時筆記','已存兩段','帶雨傘','喝水','單擊結束'),held);
    p.advance(1200);assert.equal(p.last.kind,'closepad');assert.equal(+p.last.arg,id);
    p.reply(frame('zero',0,0,0,0,'已存兩段','雙擊繼續提問'));
  }
  if(stop==='unworn')p.api.ev_sys('worn');
  if(stop==='close')p.api.ev_close();
  if(stop==='silence'){p.reply({_err:'empty'});p.advance(42000);}
  if(stop==='lock')p.reply(frame('lock',0,0,0,0,'請解鎖 Pixel'));
  if(stop==='error')p.reply({_err:'bad'});
  assert.equal(p.api.panel,'',stop);const n=p.calls.length;p.advance(6400);
  assert.equal(p.calls.slice(n).filter(c=>['writepad','voice','senddraft'].includes(c.kind)).length,0,'no microphone after '+stop);
}
{
  const p=fixture();p.api.ev_open();p.reply(frame('book',0,0,6,0));p.advance(2400);
  assert(!p.calls.some(c=>c.kind==='writepad'),'cold open cannot start dictation');
}
for(const active of [false,true]){
  const [p,key]=commitVoice('開始錄音');
  p.reply(frame('wait',key,1,1,2,'開始錄音'));p.advance(1200);
  p.reply(frame('capture',0,0,6,0,'錄音與即時筆記','尚未收音'));
  p.advance(1200);assert.equal(+p.last.arg%2,1);
  if(active)p.reply(frame('capture',543,3,6,0,'錄音中','3 段','帶雨傘'));
  p.api.ev_click();p.advance(1400);
  if(active){assert.equal(p.last.kind,'endrec');assert.equal(+p.last.arg,543);p.reply(frame('zero',0,0,0,0,'已要求停止收音'));}
  else assert(!p.calls.some(c=>c.kind==='endrec'));
  assert.equal(p.api.panel,'');
}
console.log('Live pages passed. All maneuvers, stale frame removal, progress, spoken and manual note stops, lock, silence, recording and session isolation.');
if(field){
  const relay=fixture();relay.api.ev_open();relay.reply(frame('idle',0,1,1,1));
  assert(!relay.model.mark.hidden&&relay.model.bar0.hidden);
  assert.equal(relay.model.watch.text,'09:41');assert.equal(relay.model.cell.text,'82%');
  relay.advance(60000);assert.equal(relay.model.watch.text,'09:42');
  relay.reply({relay:'98025'},0);relay.advance(200);
  assert.equal(relay.last.kind,'readpage');assert.equal(Number(relay.last.arg)%1e9,980250001);
  relay.reply(frame('done',98025,1,2,1,'投在鏡片的第一頁'));
  assert.equal(relay.model.line0.text,'投在鏡片的第一頁');assert(relay.model.mark.hidden&&relay.model.watch.hidden);
  relay.advance(1200);assert.equal(relay.last.kind,'receipt');assert.equal(relay.last.arg,'98025');
  relay.reply({ack:'1'});relay.advance(6800);assert.equal(relay.last.kind,'readpage');
  relay.reply(frame('done',98025,2,2,1,'第二頁'));relay.advance(6000);
  assert(!relay.calls.some(c=>['voice','permit'].includes(c.kind)));
  const n=relay.calls.length;
  relay.reply({relay:'98025'},0);relay.advance(1600);assert.equal(relay.calls.length,n);
  relay.api.ev_dblclick();relay.advance(1400);assert.equal(relay.last.kind,'voice');
  relay.reply({relay:'98026'},0);relay.advance(1800);assert.equal(relay.last.kind,'voice');
  relay.api.sys=k=>+(k==='folded');relay.api.ev_sys('folded');relay.advance(200);
  relay.api.ev_dblclick();relay.advance(2000);assert.equal(relay.calls.filter(c=>c.kind==='voice').length,1);
  relay.api.ev_close();
  console.log('Field 1.0 · clock, battery, projection, receipts, no remote mic or interruption');
  // 1.1.0-beta.5: Fast-commit (1001) skips 6-12s pause for explicit navigation/recording/subtitle commands
  {
    const fast=newChain();
    const fk=Number(fast.last.arg)%100000;
    fast.advance(1400);
    fast.reply(frame('part',fk,1,1,1001,'導航到台北車站'));
    fast.advance(400);
    assert.equal(fast.calls.filter(c=>c.kind==='senddraft').length,1,'1001 fast-commit sends command within <1s without opening anotherPart mic');
    fast.reply(frame('wait',fk,1,1,2,'導航到台北車站'));
    fast.advance(1200);
    fast.reply(frame('navigation',0,0,4,0,'Google Maps','前往 台北車站','正在等候手機定位','正在定位 · 已等 0 秒','雙擊可說話'));
    assert.equal(fast.api.panel,'n','immediately transitions from dialogue into navigation screen');
    assert(!fast.model.divider.hidden&&!fast.model.shaft.hidden,'navigation left glyph pane and divider active');
    // Double-click from navigation back to conversation -> jump to recording -> double-click back to conversation!
    fast.api.ev_dblclick();fast.advance(1200);assert.equal(fast.last.kind,'voice');
    const rk=Number(fast.last.arg)%100000;
    fast.advance(1400);
    fast.reply(frame('part',rk,1,1,1001,'跳錄音'));
    fast.advance(400);
    assert.equal(fast.last.kind,'senddraft');
    fast.reply(frame('wait',rk,1,1,2,'跳錄音'));
    fast.advance(1200);
    fast.reply(frame('capture',777,1,6,0,'●  錄音中   00:02','Pixel 麥克風  ·  1 段','會議重點','','說「停止錄音」或單擊'));
    assert.equal(fast.api.panel,'c','immediately transitions into recording screen');
    fast.api.ev_dblclick();fast.advance(1200);
    assert.equal(fast.last.kind,'voice','double-click on recording HUD opens voice command while Pixel keeps recording');
    assert.equal(fast.api.panel,'');
    fast.api.ev_close();
  }
  // 1.1.0-beta.5: Subtitle translation survives 240s (4-minute) hands-free silence inside 300s window
  {
    const sub=newChain();
    const sk=Number(sub.last.arg)%100000;
    sub.advance(1400);
    sub.reply(frame('part',sk,1,1,1001,'字幕翻譯'));
    sub.advance(400);
    assert.equal(sub.last.kind,'senddraft');
    sub.reply(frame('book',sk,0,6,1,'日英自動 → 繁中','請讓對方說話','每段結束後顯示翻譯','','● 請說　·　單擊結束'));
    assert.equal(sub.api.panel,'b');
    sub.advance(1200);assert.equal(sub.last.kind,'writepad');
    sub.advance(240000);sub.reply({_err:'empty'});
    sub.advance(1000);
    assert.equal(sub.api.panel,'b','subtitle interpreter stays active across 4-minute silence');
    assert.equal(sub.last.kind,'writepad','automatically re-arms microphone for next foreign utterance');
    sub.reply(frame('book',sk,1,6,2,'Where is the exit?','出口在哪裡？','','','● 請說　·　單擊結束'));
    assert.equal(sub.model.line0.text,'Where is the exit?');
    assert.equal(sub.model.line1.text,'出口在哪裡？');
    sub.advance(1400);
    sub.reply({st:'rec',tx:'Is this'},0);
    assert.equal(sub.model.line0.text,'Is this');assert.equal(sub.model.line2.text,'出口在哪裡？');
    assert.match(sub.model.line4.text,/前句/);
    sub.reply(frame('book',sk,2,6,2,'Is this the right platform?','','是這個月台嗎？','','● 英文 → 繁中'));
    sub.advance(1400);
    sub.reply({st:'rec',tx:'Thank you'},0);
    assert.equal(sub.model.line0.text,'Thank you');assert.equal(sub.model.line2.text,'是這個月台嗎？');
    sub.api.ev_click();sub.reply({st:'rec',tx:'late'},0);
    assert.notEqual(sub.model.line0.text,'late');
    sub.api.ev_close();
  }
  console.log('Field 1.1.0-beta.5 · <1s fast-commit, dialogue <-> nav <-> recording <-> 5-min bilingual subtitles verified.');
}
