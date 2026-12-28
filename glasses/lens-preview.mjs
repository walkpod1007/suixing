// Local preview of our own SpareScript subset. No network, no compiler, no permissions.
// The UI and event bodies come from the files used on the lens.
import {readFileSync,writeFileSync} from 'node:fs';
import {captionLayout,sampleCaptions} from './caption-preview.mjs';
const read=p=>readFileSync(new URL(p,import.meta.url));
export const manifest=JSON.parse(read('turn/app.json'));
export const program=read('turn/main.ss').toString();
export const sprites=Object.fromEntries(manifest.ui.filter(e=>e.type==='image').map(e=>[e.id,
  'data:image/png;base64,'+read('turn/assets/'+e.src).toString('base64')]));
function adapter(layout,screenCapable=true){
  const holds=[];
  const has=k=>Number(screenCapable&&k==="screen");
  const screen=(mode,seconds)=>holds.push({at:ms,mode,seconds});
  const cells=Object.fromEntries(layout.map(e=>[e.id,{...e}]));
  const tasks=new Map();
  let online=true,ms=0,packet={},seq=0,requests=[],calls=0;
  const text=(id,v)=>{cells[id].text=String(v);calls++};
  const show=(id,value)=>{cells[id].hidden=!value;calls++};
  const timer=(id,delay,repeat)=>{
    tasks.delete(id);
    if(delay)tasks.set(id,{at:ms+delay,repeat:repeat?delay:0});
  };
  const request=(key,arg)=>{
    if(!online)return 0;
    if(key!=='route'||!/^[1-9][0-9]{0,5}$/.test(arg))throw Error('Unknown request');
    seq=seq%255+1;requests.push({ms,seq,arg});return seq;
  };
  const now=()=>ms,connected=()=>online?1:0;
  const data=key=>packet[key]??'';
  const len=s=>new TextEncoder().encode(s).length;
  const sub=(s,start,n)=>{
    let a='',at=0;
    for(const ch of s){const bytes=len(ch);if(at>=start&&at+bytes<=start+n)a+=ch;at+=bytes}
    return a;
  };
  const num=s=>parseInt(s,10)||0,str=String,min=Math.min,max=Math.max,abs=Math.abs;
  /*PROGRAM*/
  function advance(n){
    const end=ms+n;
    let limit=50000;
    for(;;){
      const first=[...tasks].sort((a,b)=>a[1].at-b[1].at)[0];
      if(!first||first[1].at>end)break;
      if(--limit===0)throw Error('Timer loop');
      let [id,t]=first;ms=t.at;
      if(t.repeat)t.at+=t.repeat;else tasks.delete(id);
      ev_timer(id);
    }
    ms=end;
  }
  return {
    cells,requests,holds,open:ev_open,close:ev_close,click:ev_click,advance,
    connect(v){online=!!v},
    reply(values,id=seq){
      const tag=values._err?{}:{tag:requests[requests.length-1]?.arg};
      packet={...packet,...tag,...values};
      ev_data(id)
    },
    get time(){return ms}, get calls(){return calls},get pending(){return pending},
    get timers(){return tasks.size}
  };
}
export function factory(){
  const ids=manifest.ui.map(e=>e.id).concat(manifest.requests.map(r=>r.name));
  const constant=ids.map(id=>'const '+id+'='+JSON.stringify(id)+';').join('\n');
  const source=program.replace(/^fn /gm,'function ').replace(/^on /gm,'function ev_');
  return '('+adapter.toString().replace('/*PROGRAM*/',()=>constant+'\n'+source)+')';
}
export function preview(){
  const tpl=read('preview-template.html').toString();
  const vars='const layout='+JSON.stringify(manifest.ui)+', sprites='+JSON.stringify(sprites)+';\nconst simulate='+factory()+';';
  const localSub='const captionLayout='+JSON.stringify(captionLayout)+',subtitle='+JSON.stringify(sampleCaptions())+';';
  const shots=['start','mic','join','quote','answer','last','follow','wait','reply','pause','again',
    'choice0','choice1','choice2','road0','road1','road2','road3','road4','road5','choice4','pad0','pad1','pad2','pad3','pad4','rec0','rec1','rec2','live0','live1','live2','live3','live4','live5'];
  const field={start:'home',mic:'listen',quote:'question',answer:'answer'};
  const reader=Object.fromEntries(shots.map(name=>[name,
    'data:image/png;base64,'+read('../preview/'+(field[name]?'field-'+field[name]:'talk-'+name)+'.png').toString('base64')]));
  return tpl.replace('/*EMBED*/',()=>vars+'\n'+localSub+'\nconst reader='+JSON.stringify(reader)+';');
}
if(process.argv.includes('--write')){
  writeFileSync(new URL('../web/preview.html',import.meta.url),preview());
  console.log('Wrote full PNG lens preview for local use. Run node tools/build-preview.cjs before web publishing.');
}
