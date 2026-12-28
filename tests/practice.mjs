// The public rehearsal must use the very same pause logic distributed in the kit.
import {readFileSync} from 'node:fs';
import assert from 'node:assert/strict';
import {fixture,html} from '../glasses/practice.mjs';
assert.equal(readFileSync(new URL('../web/practice.html',import.meta.url),'utf8'),html(),'Run node glasses/practice.mjs --write');
const lens=fixture();lens.auto(false);lens.start();
let pauseAt,tailAt,followAt,stopped=false;
for(let i=0;i<360;i++){
  lens.tick();
  const s=lens.snapshot();
  if(s.ready&&!s.stage)lens.say();
  if(s.part===1&&s.gapUntil)pauseAt??=s.ms;
  if(s.spoken===2&&s.part===1)assert(s.ms-pauseAt>=4000&&s.submit===0,'speech after 4 seconds remains part of the question');
  if(s.part===2&&s.gapUntil)tailAt??=s.ms;
  if(s.submit===1){
    assert(s.ms-tailAt>=6000,'draft must not be submitted early');
    if(s.ready)followAt??=s.ms;
    if(!s.chain){
      assert.equal(s.ms-followAt,25000,'wait for the next question');
      assert.equal(s.open,1);
      assert.equal(s.recorded.length,1);
      stopped=true;break;
    }
  }
}
lens.close();
assert(stopped&&pauseAt&&tailAt&&followAt);
console.log('Practice matches field: four-second pause, one question, six-second grace, 25-second follow-up.');
