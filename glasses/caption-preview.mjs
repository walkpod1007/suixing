// Local rendering of the caption program. No phone, network, service or credentials.
import vm from 'node:vm';
import {readFileSync} from 'node:fs';
const own=p=>readFileSync(new URL('caption/'+p,import.meta.url));
const m=JSON.parse(own('app.json'));
const src=own('main.ss').toString();
export const captionLayout=m.ui;
export function make(units='utf8'){
  const calls=[],rows={},holds=[];
  let t=0,net=1,data={},tick=false;
  const len=s=>units==='chars'?[...s].length:(s.length===1&&s.charCodeAt(0)>=0xdc80&&s.charCodeAt(0)<=0xdcff?1:Buffer.byteLength(s));
  const sub=(s,i,n)=>{
    if(units==='chars'||units==='hybrid')return [...s].slice(i,i+n).join('');
    const bytes=Buffer.from(s).subarray(i,i+n);
    if(units==='raw'&&bytes.length===1&&bytes[0]>=128)return String.fromCharCode(0xdc00+bytes[0]);
    return bytes.toString().replace(/\uFFFD+$/u,'');
  };
  const a={str:String,len,sub,num:s=>parseInt(s,10)||0,now:()=>t,sys:k=>0,
    has:k=>k==='screen',rand:n=>26440,connected:()=>net,screen:(on,seconds)=>holds.push({on,seconds}),
    timer:(_,ms)=>{tick=ms!==0},exit:()=>{},text:(id,v)=>{rows[id]=v},
    request:(what,arg)=>{
      if(Buffer.byteLength(arg)>10)throw new Error('Spare argument exceeds ten bytes');
      if(arg.includes('�')||Buffer.from(arg).toString()!==arg)throw new Error('invalid UTF8');
      calls.push({what,arg,t});return calls.length;
    },
    data:key=>data[key]??''};
  for(const id of [...m.ui.map(x=>x.id),...m.requests.map(x=>x.name)])a[id]=id;
  vm.runInNewContext(src.replace(/^fn /gm,'function ').replace(/^on /gm,'function ev_'),a,{timeout:750});
  a.ev_open();
  return {
    packet(s,lang){
      a.japanese=lang==='ja';a.position=a.piece=0;
      const packets=[];
      do{
        const next=a.splitPacket(s);
        if(!next||Buffer.byteLength(next)>10||packets.length>25)throw new Error('caption packet did not fit');
        packets.push(next);a.piece++;
      }while(!a.completes);
      return packets;
    },
    calls,rows,holds,begin:()=>a.ev_dblclick(),stop:()=>a.ev_click(),close:()=>a.ev_close(),offline:()=>net=0,remove:()=>a.ev_sys('worn'),
    wait(ms){for(let i=0;i<ms;i+=200){t+=200;if(tick)a.ev_timer(0)}},
    answer(p,seq=calls.length){data=p;a.ev_data(seq)},
    push(n,cap,tr=''){data={n:String(n),cap,tr};a.ev_data(0)}
  }
}

// Simulated confirmations are used only to produce the offline guide.
export function confirmPieces(p){
  let count=0;
  for(;;){
    const call=p.calls.at(-1);
    if(call.what!=='interpret'||count>=26)throw Error('Missing caption transfer');
    if(/^[A-Z]/.test(call.arg))return call.arg;
    count++;
    p.answer({tag:call.arg,info:'99999'+String(count).padStart(4,'0')+'00000000s'});
    p.wait(1200);
  }
}

export function sampleCaptions(){
  const steps=[];
  const snap=(x,label,tip)=>steps.push([label,tip,m.ui.map(k=>x.rows[k.id]??'')]);
  const x=make();
  snap(x,'單擊開啟隨行字幕','在手機允許，開始 Spare 原文字幕');
  function connect(p,lang){
    p.begin();p.answer({allow:p.calls.at(-1).arg,lang,pack:'2'});
    p.wait(1400);p.answer({st:'on'});
  }
  connect(x,'ja');
  snap(x,'雙擊串接','先在 Spare 和隨行都選日語');
  for(let i=0;i<2;i++){x.wait(5700);x.answer({allow:x.calls.at(-1).arg,lang:'ja',pack:'2'})}
  x.wait(1600);
  snap(x,'如果沒有原文','先看 Spare 有沒有辨識出日語');
  function example(p,n,ja,raw,translation){
    p.push(n,raw);
    if(ja&&n===1)snap(p,'日文定稿','原文到達就先顯示');
    p.wait(1400);
    const info='99999'+String(n).padStart(4,'0')+'0006'+(ja?'0001':'0002')+'b';
    p.answer({tag:confirmPieces(p),info,r0:raw,r1:'',r2:translation,r3:'',r4:'● '+(ja?'日文':'英文')+' → 繁中　·　單擊結束'});
    snap(p,ja?(n===1?'日文翻成繁中':'下一句自動更新'):'英文翻成繁中',ja?(n===1?'譯文補在原文下面':'不用再按表冠'):'需先停止上一輪，兩邊都改英文');
  }
  example(x,1,true,'すみません、東京駅はどこですか？','請問東京車站在哪裡？');
  example(x,2,true,'ありがとうございます','謝謝你');
  x.stop();x.close();
  const y=make();
  connect(y,'en');
  example(y,1,false,'When does the next train leave?','下一班火車什麼時候出發？');
  y.stop();
  snap(y,'單擊結束串接','還要另外關閉 Spare 的即時字幕');
  y.close();
  return steps;
}
