// Only synthetic test strings from the dedicated AVD harness.
// Use the exact on-lens packetizer and the same 1 Hz pacing rules.
import {make} from '../../glasses/caption-preview.mjs';
import {strict as assert} from 'node:assert';
const lang=process.argv[2],line=process.argv[3];
assert(['ja','en'].includes(lang)&&line.length>0&&Buffer.byteLength(line)<=63);
const app=make();
const list=app.packet(line,lang);
const demo=make();
demo.begin();demo.answer({allow:demo.calls[0].arg,lang,pack:'2'});demo.wait(1300);
demo.answer({st:'on'});demo.wait(1200);demo.push(1,line);demo.wait(200);
assert.equal(demo.rows.row0,line);
const packets=[];
for(let i=0;i<list.length;i++){
  const c=demo.calls.at(-1);
  assert.equal(c.what,'interpret');
  assert.equal(c.arg,list[i]);assert(Buffer.byteLength(c.arg)<=10);
  packets.push(c.arg);
  if(i<list.length-1){
    demo.answer({tag:c.arg,info:'99999'+String(i+1).padStart(4,'0')+'00000000s'});
    demo.wait(1200);
  }
}
for(let j=1;j<demo.calls.length;j++)assert(demo.calls[j].t-demo.calls[j-1].t>=1000);
console.log(JSON.stringify(packets));
