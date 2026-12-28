// Run after tests/run-phone.ps1. The JS wrapper executes the wearable's actual
// splitPacket. The phone's Java class parses every packet, including symbols,
// combining marks and non-Latin letters. Input consists only of invented text.
import {execFileSync} from 'node:child_process';
import {resolve,join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {make} from '../glasses/caption-preview.mjs';
import {words} from '../glasses/english-wire.mjs';
const [, ,jdk,tmp]=process.argv;
if(!jdk||!tmp)throw Error('Supply the JDK and a temporary class directory');
const exe=k=>join(jdk,'bin',k+(process.platform==='win32'?'.exe':''));
const dir=fileURLToPath(new URL('.',import.meta.url));
execFileSync(exe('javac'),['-encoding','UTF-8','-d',tmp,resolve(dir,'../android/src/CaptionWire.java'),resolve(dir,'CaptionInterop.java')],{stdio:'inherit'});
let seed=68023;
const choose=xs=>xs[(seed=(Math.imul(seed,1664525)+1013904223)>>>0)%xs.length];
const bytes=s=>Buffer.byteLength(s,'utf8');
const base=s=>Buffer.from(s).toString('base64');
const pieces=[
 '東京駅','時刻','いくらですか','こ','はい','切符','ここから','予約','この','まっすぐ','ええと','カフェ','珈琲','東口','新幹線',
 '２分','21:38','no. 2','NT$25','London','台北','é','Ñ','é','〒','🌧️','🌨','🍎','🗼','🚌','𠮷','한글','Ω','ごめん','؟',
 ...Array.from({length:95},(_,i)=>String.fromCharCode(32+i))
];
let rows=[];
for(const units of ['utf8','raw','chars','hybrid']){
  const app=make(units);
  for(const lang of ['ja','en']){
    const check=line=>{
      const packets=app.packet(line,lang);
      rows.push([lang,base(line),...packets.map(base)].join(' '));
    };
    for(const w of words){check(w+' ');check(w+'?');}
    for(let n=0;n<470;n++){
      let line=choose(['すみません、','駅','We ','No, ','I ','Where ','OK. ','HELLO~','1234 ', '🗼']);
      const limit=15+(n%49);
      for(let k=0;k<64;k++){
        const term=k%3?choose(pieces):choose(words)+' ';
        if(bytes(line+term)>limit)break;
        line+=term;
      }
      check(line);
    }
    for(const term of ['a','~','@','?','^','♦','X','音','す','\u00a0M','あa🗼','ＪＲ'])check(term.repeat(Math.floor(63/bytes(term))));
  }
}
process.stdout.write(execFileSync(exe('java'),['-cp',tmp,'com.dog3c.field.CaptionInterop'],{input:rows.join('\n')+'\n',encoding:'utf8'}));
