// Offline model of the SpareScript calls used by 隨行對話. Compile on Spare for hardware.
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {readFileSync} from 'node:fs';
const field=process.argv.includes('--field');
const here=file=>readFileSync(new URL('../glasses/'+(field?'field':'talk')+'/'+file,import.meta.url));
const app=JSON.parse(here('app.json'));
const source=here('main.ss').toString().replace(/^fn /gm,'function ').replace(/^on /gm,'function ev_');
const layout=Object.fromEntries(app.ui.map(el=>[el.id,el]));
function fixture({online=true,screen=true}={}){
  const model=JSON.parse(JSON.stringify(layout)),calls=[],holds=[];
  let ticks=0,packet={},requestId=0,period=0,exited=false;
  const ui=name=>{assert(model[name],name);return model[name]};
  const api={
    clock:()=>581+Math.floor(ticks/60000),battery:()=>82,pad:(n,w)=>String(Math.trunc(n)).padStart(w,'0'),
    len:s=>Buffer.byteLength(s),sub:(s,start,n)=>s.slice(start,start+n),
    num:s=>parseInt(s,10)||0,str:String,now:()=>ticks,min:Math.min,max:Math.max,
    clamp:(n,a,b)=>Math.max(a,Math.min(b,Math.trunc(n))),connected:()=>+online,has:k=>+(k==='screen'&&screen),
    data:k=>packet[k]??'',rand:n=>(requestId*3761+782)%n,exit(){exited=true},
    screen:(mode,seconds)=>{assert(screen);holds.push([ticks,mode,seconds])},
    text:(id,v)=>{ui(id).text=String(v)},show:(id,v)=>{ui(id).hidden=!v},
    move:(id,x,y)=>{ui(id).x=x;ui(id).y=y},
    image:(id,index)=>{assert.equal(ui(id).type,"image");assert(index>=0&&index<23);ui(id).index=index},
    gray:(id,v)=>{ui(id).gray=v},size:(id,w,h)=>{ui(id).w=w;ui(id).h=h},
    timer:(id,ms)=>{assert.equal(id,0);assert(ms===0||ms===200);period=ms},
    request:(kind,arg)=>{
      assert(online);
      assert(['poller','writepad','closepad','endrec'].includes(kind)?/^[1-9]\d{0,8}$/.test(arg):kind==='readpage'?/^[1-9]\d{0,9}$/.test(arg):kind==='receipt'?/^[1-9]$/.test(arg)||field&&/^9[89]\d{3}$/.test(arg):kind==='cancelmic'?['end','stop'].includes(arg):['voice','senddraft'].includes(kind)?/^[1-9]\d{0,6}$/.test(arg):['permit','dropdraft'].includes(kind)&&/^[1-9]\d{0,4}$/.test(arg));
      requestId=requestId%255+1;
      calls.push({ms:ticks,id:requestId,kind,arg});return requestId;
    }
  };
  for(const id of [...Object.keys(layout),...app.requests.map(r=>r.name)])api[id]=id;
  vm.runInNewContext(source,api,{timeout:1000});
  return {
    api,calls,model,holds,
    get exited(){return exited},get last(){return calls.at(-1)}, get active(){return period>0},
    advance(ms){assert.equal(ms%200,0);for(let i=0;i<ms;i+=200){ticks+=200;if(period)api.ev_timer(0)}},
    reply(fields,seq=requestId){
      const original=calls.findLast(c=>c.id===seq);
      const tagged=original&&!fields._err&&['readpage','voice','senddraft','poller','writepad','closepad','endrec'].includes(original.kind);
      packet={...packet,...(tagged?{tag:original.arg}:{}),...fields};api.ev_data(seq);
    },
    online(value){online=value}
  };
}

export {app,field,source,layout,here,fixture};
