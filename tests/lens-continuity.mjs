// Replay a single continuous session through glasses/field/main.ss. The delays
// come from the test-only Android CSV. Speech, pages and timers are simulated.
// Run with node tests/lens-continuity.mjs --field <csv> <turns>.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {app,field,fixture} from './lens-harness.mjs';

assert(field && app.id === 'dev.fixture.field','Use --field for the full-screen lens app');
const [, , flag, path, count]=process.argv;
assert.equal(flag,'--field');
assert(/^\d+$/.test(count) && Number(count)>0 && Number(count)<=2000);
const [header,...entries]=readFileSync(path,'utf8').replace(/^\uFEFF/,'').trim().split(/\r?\n/);
assert.equal(header,'"round","type","elapsedMs","afterSendMs","readback","stream","pssKb","permits"');
assert.equal(entries.length,Number(count));
// Enforce the same event and timing order as continuity-report.py, even
// when a developer has only Node installed and runs the offline replay.
let elapsed=0;
const timeRows=entries.map((line,i)=>{
  const m=/^"(\d+)","(first|follow|card|title|pause|midnight)","(\d+)","(\d+)","(True|False)","(True|False)","(\d+)","(\d+)"$/.exec(line);
  assert(m && +m[1]===i+1 && +m[8]===i+1 && +m[4]>=1 && +m[4]<=83000,'Unexpected metrics record '+(i+1));
  const turn=i+1,type=m[2],end=Number(m[3]),delay=Number(m[4]);
  const expected=turn===1?'first':turn%29===0?'title':turn%13===0?'card':turn%7===0?'pause':'follow';
  assert(type===expected || (turn>1 && type==='midnight'), 'Unexpected scenario at turn '+turn);
  assert.equal(m[5]==='True',turn%11===0 && type!=='midnight','Restore mismatch at turn '+turn);
  assert(Number.isSafeInteger(end) && end-elapsed>=delay,'Invalid completion time at turn '+turn);
  elapsed=end;
  return {turn,type,delay,partial:m[6]==='True'};
});

const lens=fixture();
const {api,model}=lens;
const body=line=>[line,' ',' ',' ',' '];
function page(s,k,position,last,start,text=' '){
  const info=String(k).padStart(5,'0')+[position,last,start].map(v=>String(v).padStart(4,'0')).join('')+s;
  return {info,...Object.fromEntries(body(text).map((v,i)=>['r'+i,v]))};
}
function shown(text){
  assert(model.tip.hidden && model.lead.hidden);
  for(const [i,value] of body(text).entries()){
    const row=model['line'+i];
    assert(!row.hidden && row.size===18 && row.text===value,'Line '+i+' expected '+value);
  }
}
let seen=0, pages=0, drafts=0, turns=0, multisegment=0, partials=0;
function next(max=5000){
  const start=api.now();
  for(;;){
    if(lens.calls.length===seen){
      assert(api.now()-start<max,'Step timed out after '+JSON.stringify(lens.last)+' at turn '+(turns+1));
      lens.advance(200);
      continue;
    }
    assert.equal(lens.calls.length,seen+1);
    const call=lens.calls[seen++];
    if(call.kind==='receipt'){ lens.reply({});continue; }
    return call;
  }
}
function want(kind,max){
  const call=next(max);
  assert.equal(call.kind,kind,'Expected '+kind+' on turn '+(turns+1)+' got '+JSON.stringify(call));
  return call;
}
api.ev_open();want('readpage');
lens.reply(page('i',0,1,1,1));
lens.advance(2400);
assert.equal(lens.calls.filter(c=>c.kind==='voice').length,0);
api.ev_dblclick(); // The only starting gesture.
let previous='';
for(const row of timeRows){
  const {turn,type,delay,partial}=row;
  const mic=want('voice');
  const k=+mic.arg;
  assert(k>0 && k<98000);
  if(previous){shown(previous);assert.equal(model.statebar.index,20);}
  const q='第'+turn+'題，後來呢？';
  const segments=type==='pause'?2:1;
  if(segments>1)multisegment++;
  for(let n=1;n<=segments;n++){
    if(n>1){
      const more=want('voice');
      assert.equal(+more.arg,k+(n-1)*100000);
      lens.advance(2400);
    }
    lens.reply({st:'rec',tx:'第'+turn},0);
    lens.advance(n===1?1800:1000);
    lens.reply(page('p',k,n,n,n+1,n===segments?q:'第'+turn+'題'));
    drafts++;
    if(n===segments)shown(q);
  }
  const tail=want('voice');
  assert.equal(+tail.arg,k+segments*100000);
  const end=want('cancelmic',7600);
  assert.equal(end.arg,'end');
  assert(end.ms-tail.ms>=6000&&end.ms-tail.ms<=6200);
  lens.reply({st:'empty'});
  const commit=want('senddraft');
  assert.equal(+commit.arg,k+segments*100000);
  lens.reply(page('w',k,1,1,2,q));shown(q);
  let visible=0,sawPartial=false;
  // Add a three-page reply at regular intervals. Streaming can begin before
  // the final length is known. Each extra page must remain readable.
  const total=turn%9===0?3:1;
  const answer=i=>'第'+turn+'題，回答頁 '+i;
  let lastAt=0;
  for(;;){
    const request=next(12000);
    if(request.kind==='permit'){
      assert.equal(+request.arg,k);
      assert.equal(visible,total,'No follow-up allowed until the last page');
      if(partial)assert(sawPartial);
      previous=answer(total);shown(previous);
      lens.advance(200*(turn%5));
      lens.reply({allow:String(k)});
      break;
    }
    assert.equal(request.kind,'readpage');
    const ticket=Number(request.arg)%1e9;
    assert.equal(Math.trunc(ticket/10000),k);
    const target=ticket%10000-1;
    const pos=target===0?1:target-1;
    assert(pos>0 && pos<=total);
    lens.advance(200*(turn%3));
    if(!visible && (request.ms-commit.ms<delay || (partial&&!sawPartial))){
      if(partial){
        if(!sawPartial)partials++;
        sawPartial=true;
        lens.reply(page('l',k,2,2,2,'正在產生 '+turn));shown('正在產生 '+turn);
      }else{
        lens.reply(page('w',k,1,1,2,q));shown(q);
      }
      continue;
    }
    assert.equal(pos,visible+1);
    if(visible)assert(request.ms-lastAt>=7600);
    visible++;pages++;
    previous=answer(visible);
    lens.reply(page('d',k,visible+1,total+1,2,previous));
    lastAt=api.now();shown(previous);
  }
  turns++;
}
want('voice');shown(previous);
lens.advance(2000);
lens.reply(page('s',0,1,1,1,'結束對話'));
lens.advance(90000);
assert.equal(model.statebar.index,18);shown(previous);
assert.equal(lens.calls.length,seen,'No more requests after a spoken stop');
assert.equal(lens.calls.filter(c=>c.kind==='permit').length,turns);
assert.equal(lens.calls.filter(c=>c.kind==='voice').length,drafts+turns+1);
assert.equal(lens.calls.filter(c=>c.kind==='senddraft').length,turns);
assert.equal(lens.holds.at(-1)[1],0);
api.ev_close();
assert(!lens.active);
console.log(JSON.stringify({model:'offline SpareScript',turns,startingDoubleClicks:1,spokenStops:1,
  multisegment,drafts,partialTurns:partials,pages,longReplies:Math.floor(turns/9),requests:seen,
  sequenceWraps:Math.floor((seen-1)/255)}));
