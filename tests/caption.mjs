import assert from 'node:assert/strict';
import {words,short,alphabet,spell,expandEnglish} from '../glasses/english-wire.mjs';
import '../glasses/generate-wire.mjs';
import {make,confirmPieces} from '../glasses/caption-preview.mjs';
import {readFileSync} from 'node:fs';
const own=p=>readFileSync(new URL('../glasses/caption/'+p,import.meta.url));
const m=JSON.parse(own('app.json'));
const src=own('main.ss').toString();
assert.equal(m.id,'dev.fixture.caption');
assert.deepEqual(m.permissions.sort(),['agent','captions','keys','screen']);
assert.equal(m.requests[0].kind,'captions_subscribe');
assert.deepEqual(m.requests.slice(1).map(x=>x.path),['caption/part','caption/end','caption/ready/{arg}']);
assert(!m.requests.some(v=>v.voice===true));
assert(!/\b(mic_raw|notify|clipboard|persist|save|load|voice|http_json)\b/.test(src));
assert(!src.includes('data("tr")'));
for(const [,literal] of src.matchAll(/"((?:\\.|[^"\\])*)"/g))assert(Buffer.byteLength(literal)<=63,literal);
assert.equal(own('icon.png').readUInt32BE(16),44);
for(const row of m.ui)assert(row.size===18&&row.y+row.h<=195&&row.x+row.w<=540);
function ready(x,lang='ja'){
  x.begin();
  assert.equal(x.calls[0].what,'probe');assert.equal(x.calls[0].arg,'26441');
  x.answer({allow:x.calls[0].arg,lang,pack:'2'});x.wait(1300);
  assert.equal(x.calls[1].what,'subtitles');
}
for(const trigger of ['denied','stale','permission','timer','locked']){
  const p=make();
  if(trigger==='denied'||trigger==='stale'){
    p.begin();p.answer({allow:trigger==='denied'?'0':'784',lang:'ja'});p.push(1,'no send');p.wait(2400);
    assert.equal(p.calls.length,1);assert.match(p.rows.row0,/未開放/);continue;
  }
  ready(p,'en');
  if(trigger==='permission'){
    p.answer({_err:'perm'});p.wait(1300);assert.match(p.rows.row0,/權限/);continue;
  }
  p.answer({st:'on'});p.wait(5800);
  assert.equal(p.calls.at(-1).what,'probe');
  if(trigger==='locked'){p.answer({allow:'0'});p.wait(2400);assert.match(p.rows.row0,/未開放/);continue;}
  p.answer({allow:p.calls.at(-1).arg,lang:'en',pack:'2'});p.wait(5900);
  p.answer({allow:p.calls.at(-1).arg,lang:'en',pack:'2'});p.wait(1500);assert.match(p.rows.row1,/還沒收到原文/);
}
const x=make();
x.push(0,'尚未授權');x.wait(600);assert.deepEqual(x.calls.map(c=>c.what),['probe']);
assert.ok(!Object.values(x.rows).includes('尚未授權'),'no subtitle or subscription before Pixel consent');
ready(x);x.answer({st:'on'});x.push(0,'東京駅はどこですか？');assert.equal(x.rows.row0,'東京駅はどこですか？');x.wait(1600);
assert.equal(x.calls[2].arg,'a東京駅');
x.answer({tag:confirmPieces(x),info:'99999000100060001b',r0:'東京駅はどこですか？',r1:'東京車站在哪裡？'});
assert.equal(x.rows.row2,'東京車站在哪裡？','legacy phone result moved into target lane');
x.push(0,'東京駅はどこですか？','不應採用的譯文');x.wait(1400);assert.equal(x.calls.length,4);
x.push(1,'朝');assert.equal(x.rows.row2,'東京車站在哪裡？');x.wait(400);x.push(2,'晝');x.push(3,'晚');
x.answer({tag:'A朝',info:'99999000200060001b',r0:'朝',r1:'早上'});
assert.equal(x.rows.row0,'晚');assert.equal(x.rows.row1,'');assert.equal(x.rows.row2,'早上');assert.match(x.rows.row4,/前句/);
x.wait(1300);assert.equal(x.calls.at(-1).arg,'A晝');
x.answer({tag:'A晝',info:'99999000300060001b',r0:'晝',r1:'中午'});
assert.equal(x.rows.row0,'晚');assert.equal(x.rows.row2,'中午');assert.match(x.rows.row4,/前句/);
x.wait(1300);assert.equal(x.calls.at(-1).arg,'A晚');
x.answer({tag:'A晚',info:'99999000400060001b',r0:'晚',r1:'晚上'});assert.equal(x.rows.row2,'晚上');
x.stop();x.wait(1200);assert.equal(x.calls.at(-1).what,'endlink');
x.push(4,'未授權');x.wait(2000);assert.equal(x.calls.at(-1).arg,'stop');
x.close();assert(!Object.values(x.rows).some(Boolean));assert.equal(x.holds.at(-1).on,0);
// No button after opening. A burst keeps the latest source visible and
// labels delayed targets. Partial transfers cannot replace the latest source.
{
  const y=make();assert.equal(y.calls.length,1);
  y.answer({allow:y.calls[0].arg,lang:'ja',pack:'2',lanes:'2'});y.wait(1300);
  y.answer({st:'on'});y.push(0,'春');y.wait(1200);
  for(const [i,v] of ['初','夏','秋','冬'].entries())y.push(i+1,v);
  assert.equal(y.rows.row0,'冬');assert.match(y.rows.row4,/略過/);
  let n=0;
  for(const v of ['春','夏','秋','冬']){
    n++;const c=y.calls.at(-1);assert.equal(c.arg,'A'+v);
    y.answer({tag:c.arg,info:'99999000'+n+'00060001b',r0:v,r1:'原文',r2:v+'天',r3:'譯文',r4:'持續收音'});
    assert.equal(y.rows.row0,'冬');assert.equal(y.rows.row2,v+'天');assert.equal(y.rows.row3,'譯文');
    assert.match(y.rows.row4,/語速/);y.wait(1200);
  }
  y.remove();y.push(5,'已摘下');assert.equal(y.holds.at(-1).on,0);
  assert.ok(!Object.values(y.rows).some(v=>/已摘下|冬天/.test(v)));
  y.wait(1400);assert.equal(y.calls.at(-1).what,'endlink');y.close();
}
{
  const x=make();ready(x,'en');x.answer({st:'on'});
  const s='Could you please tell me when the next train leaves?';
  x.push(1,s);assert.equal(x.rows.row0+' '+x.rows.row1,s);
  x.push(1,'late');x.push(0,'old');assert.equal(x.rows.row0+' '+x.rows.row1,s);x.close();
}
for(const c of ['unavailable','idle','invalid','disconnect','late','unarmed','lock','timeout','close']){
  const s=make();
  if(c==='unavailable'){s.begin();s.answer({_err:'kind'});assert.match(s.rows.row0,/未連上/);continue}
  ready(s,'en');
  if(c==='timeout'){s.wait(7000);assert.match(s.rows.row0,/沒有回應/);continue}
  s.answer({st:c==='idle'?'idle':'on'});
  if(c==='idle'){assert.match(s.rows.row0,/還沒有/);for(let i=0;i<22;i++){s.wait(5600);if(s.calls.at(-1).what==="probe")s.answer({allow:s.calls.at(-1).arg,lang:"en",pack:"2"});}assert.match(s.rows.row0,/停止/);continue}
  s.push(4,'hello');s.wait(1300);
  if(c==='close'){s.close();assert.equal(s.calls.at(-1).arg,'stop');continue}
  if(c==='disconnect'){s.offline();s.wait(400);assert.match(s.rows.row0,/中斷/);continue}
  if(c==='late'){s.wait(15000);assert.match(s.rows.row0,/逾時/);continue}
  if(c==='invalid'){s.answer({tag:'old',info:'99999000100060002b',r0:'old'});assert.match(s.rows.row0,/沒有收到/);continue}
  if(c==='lock'){s.answer({tag:'lock',info:'00000000000000000k'});assert.match(s.rows.row0,/鎖定/);continue}
  s.answer({tag:s.calls.at(-1).arg,info:'00000000000000000z',r0:'請確認'});assert.equal(s.rows.row0,'請確認');
}
const early=make();ready(early);
early.push(0,'こんにちは');early.answer({st:'on'});early.wait(1300);
assert.equal(early.calls.at(-1).arg,'As[QGU');assert.equal(early.rows.row0,'こんにちは');
early.push(2,'すみません');early.push(1,'早先的原文','晚來的譯文');
assert.equal(early.rows.row0,'すみません');
for(const pack of [undefined,'1','3']){
  const stale=make();stale.begin();stale.answer({allow:'26441',lang:'ja',pack});
  stale.wait(7000);stale.push(1,'こんにちは');
  assert.match(stale.rows.row0,/更新/);
  assert.equal(stale.calls.length,1,'a different format cannot subscribe');
}
const lateStop=make();ready(lateStop);lateStop.answer({st:'on'});
lateStop.push(1,'すみません、東京駅はどこですか？');lateStop.wait(1200);
const pending=lateStop.calls.at(-1);
const position=lateStop.calls.length;
lateStop.stop();
lateStop.answer({tag:pending.arg,info:'99999000100000000s'},position);
lateStop.push(2,'こんにちは');lateStop.wait(2500);
assert.match(lateStop.rows.row0,/停止/);
assert(!lateStop.calls.slice(position).some(packet=>packet.what==='interpret'));
const offline=make();ready(offline);offline.answer({st:'on'});offline.push(1,'こんにちは');offline.wait(1600);
offline.offline();offline.wait(200);offline.answer({tag:'As[QGU',info:'99999000100060001b',r0:'こんにちは',r1:'你好'});
assert.match(offline.rows.row0,/中斷/);assert.notEqual(offline.rows.row1,'你好');
const lost=make();ready(lost);lost.answer({st:'on'});lost.push(1,'東京駅はどこですか？');lost.wait(1400);
lost.answer({tag:lost.calls.at(-1).arg,info:'99999000200000000s'});
assert.match(lost.rows.row0,/分段/);
const server=readFileSync(new URL('../android/src/CaptionWire.java',import.meta.url),'utf8');
const kana=server.match(/KANA="([^"]+)"/)[1];
const symbols=server.match(/SYMBOLS="([^"]+)"/)[1];
assert.equal(symbols,alphabet);
assert.equal(JSON.parse(server.match(/SHORT=(".*?")/)[1]),short);
assert.equal(JSON.parse(server.match(/WORDS=\((".*?")\)/)[1]),words.join(' '));
for(let i=0;i<words.length;i++)for(const space of [true,false]){
  assert.equal(expandEnglish(spell(i,space)),words[i]+(space?' ':''));
}
const samples=[
  'こんにちは','すみません、東京駅はどこですか？','次の電車は何時に出発しますか？',
  'ありがとうございます','ひらがなと漢字カタカナ A~12','決済は400円です！','中文','~  祝  ~',...words.map(w=>w+' '),...words,
  'éのテスト😀★Café','When does the next train leave?', 'Can I pay by credit card?',
  '⛰️😀𠮷'.repeat(4),'a'.repeat(63),'🗼'.repeat(15),'切符'.repeat(10)+'月',
  ...[...kana],...Array.from({length:94},(_,i)=>'A'+String.fromCharCode(33+i)+'~月')];
let cases=0;
for(const unit of ['utf8','chars','raw','hybrid']){
  const machine=make(unit);
  for(const phrase of samples)for(const lang of ['ja','en']){
    assert(Buffer.byteLength(phrase)<=63);
    const packets=machine.packet(phrase,lang);
    let output='';
    for(const [i,part] of packets.entries()){
      assert(Buffer.byteLength(part)<=10);
      assert.equal(part[0],String.fromCharCode((i===packets.length-1?65:97)+i));
      if(lang==='en'){output+=expandEnglish(part.slice(1));continue}
      const codes=[...part.slice(1)];
      for(let j=0;j<codes.length;j++){
        const c=codes[j];
        if(c==='~'){assert.ok(codes[j+1]);output+=codes[++j];continue}
        output+=symbols.includes(c)?kana[symbols.indexOf(c)]:c;
      }
    }
    assert.equal(output,phrase);
    cases++;
  }
}
console.log('Verified '+cases+' UTF8 splits across four slicing behaviours and two languages.');
console.log('Spare caption checks passed start, dedupe, pressure, end and failure scenarios.');
if(process.env.FIELD_CAPTION_FIXTURE){
  // Render genuine (synthetic-data) Android replies through main.ss too.
  const frames=JSON.parse(readFileSync(process.env.FIELD_CAPTION_FIXTURE,'utf8'));
  assert.equal(frames.length,7);
  for(const lang of ['ja','en']){
    const demo=make();ready(demo,lang);demo.answer({st:'on'});
    let n=0;
    for(const rec of frames.filter(f=>f.lang===lang)){
      const {line,reply}=rec;
      demo.push(n,line);assert.equal(demo.rows.row0,line);
      assert.equal(demo.rows.row1,'');
      demo.wait(1400);
      const firstIdx=demo.calls.length-1;
      assert.equal(confirmPieces(demo),reply.tag);
      assert.deepEqual(demo.calls.slice(firstIdx).map(c=>c.arg),rec.packets);
      demo.answer(reply);
      for(let i=0;i<5;i++) assert.equal(demo.rows['row'+i],reply['r'+i]);
      const count=demo.calls.length;
      demo.push(n,line,'延遲的重複譯文');demo.wait(600);
      assert.equal(demo.calls.length,count);
      assert.equal(demo.rows.row1,reply.r1);n++;
    }
    assert.equal(n,lang==='ja'?4:3);
    demo.stop();demo.close();
  }
  console.log('All seven actual Android responses rendered in the caption script.');
}
