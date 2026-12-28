// A local, deterministic exercise for the installed field app. The wearer
// controls are handled by the same main.ss. The other end is a fixed script.
// Generate from the project root with node glasses/practice.mjs --write.
import {readFileSync,writeFileSync} from 'node:fs';
import assert from 'node:assert/strict';
import vm from 'node:vm';
const read=file=>readFileSync(new URL(file,import.meta.url));
const app=JSON.parse(read('field/app.json').toString());
assert.equal(app.id,'dev.fixture.field');
// The app's local page function is named fetch. Avoid shadowing the browser's
// global API, which this exercise never uses.
const source=read('field/main.ss').toString().replace(/^fn /gm,'function ').replace(/^on /gm,'function ev_')
  .replace(/\bfetch\(\)/g,'requestPracticePage()');
const ids=app.ui.map(e=>e.id).concat(app.requests.map(r=>r.name));
const primitive='clock battery pad len sub num str now min max clamp connected has data rand exit screen text show move image gray size timer request sys'.split(' ');
function firmware(api){
  /*PROGRAM*/
  return {open:ev_open,close:ev_close,click:ev_click,double:ev_dblclick,turn:ev_crown,timeout:ev_timer,
    receive:ev_data,read:()=>({mode,arm,micNext,chain,serial,reading,heard,paused,current,target,total,answer,pieces,settle,gapUntil,started,seqno})};
}

// The word breaks are fixed so that the example cannot be mistaken for live
// Gemini. Each row fits the Android compact reader's 63-byte limit.
const story=[
  {parts:['日本','有下雪嗎？'],pages:[
    ['日本有些地區冬季會下雪。','北海道和日本海沿岸比較常見。']
  ]},
  {parts:['不是啦，我是說現在。'],pages:[
    ['你想知道日本現在有沒有下雪。','各地天氣不同，想查哪座城市？']
  ]},
  {parts:['札幌。下雪時能去哪裡散步？'],pages:[
    ['札幌下雪時，可以先走地下步行空間。','從札幌車站往大通站的方向走，','沿途有休息的地方。','想看看外面飄的雪，','可以走到靠近大通公園的出口。'],
    ['出了地下道，先別急著趕路。','在公園邊找間可以坐窗邊的咖啡店，','看看雪花落在樹梢。','想再走一段的話，','可以往東看看札幌電視塔。'],
    ['遇到風雪變大，就回到地下道。','這段行程不用急著走完，','留點時間給路上喜歡的小店。']
  ]},
  {parts:['結束對話'],pages:[]}
];

function makePractice(install,layout,names,lines){
  const model=Object.fromEntries(layout.map(e=>[e.id,{...e}]));
  let ms=0,packet={},counter=0,running=false,inbox=[],pending=null,answerData=null;
  let stage=0,voiceAt=0,finish=false,allowAuto=true,holdUntil=0,nextId=15236;
  let open=0,submit=0,permits=0,spoken=0,recorded=[];
  const ops={
    clock:()=>581+Math.trunc(ms/60000),battery:()=>76,now:()=>ms,
    len:s=>new TextEncoder().encode(s).length,sub:(s,i,n)=>s.slice(i,i+n),pad:(n,w)=>String(Math.trunc(n)).padStart(w,'0'),
    min:Math.min,max:Math.max,clamp:(n,a,b)=>Math.max(a,Math.min(b,Math.trunc(n))),
    num:s=>parseInt(s,10)||0,str:String,rand:n=>(nextId+=1763)%n,sys:name=>+(name==='worn'),
    connected:()=>1,has:k=>+(k==='screen'),data:k=>packet[k]??'',
    text:(id,s)=>{model[id].text=String(s)},show:(id,v)=>{model[id].hidden=!v},
    move:(id,x,y)=>Object.assign(model[id],{x,y}),size:(id,w,h)=>Object.assign(model[id],{w:Math.trunc(w),h}),
    gray:(id,g)=>{model[id].gray=Math.trunc(g)},image:(id,n)=>{model[id].src='ui'+String(n).padStart(2,'0')+'.png'},
    screen:(mode,seconds)=>{holdUntil=mode?ms+seconds*1000:0},
    exit:()=>{running=false},timer:(_,period)=>{running=period===200},
    request(kind,arg){
      counter=counter%255+1;
      inbox.push({kind,arg,id:counter});
      return counter;
    }
  };
  names.forEach(x=>{ops[x]=x});
  const device=install(ops);
  function reply(call,values){
    packet=call?{tag:call.arg,...values}:values;
    device.receive(call?call.id:0);
  }
  const frame=(status,key,position,last,start,rows=[])=>{
    const info=String(key).padStart(5,'0')+[position,last,start].map(v=>String(v).padStart(4,'0')).join('')+status;
    return {info,r0:rows[0]||' ',r1:rows[1]||' ',r2:rows[2]||' ',r3:rows[3]||' ',r4:rows[4]||' '};
  };
  function readPage(target){
    if(!answerData)return frame('i',0,1,1,1);
    const {item,key,sent}=answerData;
    const elapsed=ms-sent;
    if(elapsed<2200)return frame('w',key,1,1,2,[item.parts.join('')]);
    if(elapsed<3700)return frame('l',key,2,2,2,[item.pages[0][0]]);
    const end=1+item.pages.length;
    const page=target===0?2:Math.min(end,Math.max(1,target));
    if(page===end)answerData.finalSeen=true;
    const rows=page===1?[item.parts.join('')]:item.pages[page-2];
    if(!recorded.includes(page))recorded.push(page);
    return frame('d',key,page,end,2,rows);
  }
  function receive(call){
    const {kind,arg}=call;
    const token=Number(arg),part=Math.trunc(token/1e5),key=token%1e5;
    switch(kind){
      case 'voice':
        pending={call,part,key,at:ms,spoken:false};
        voiceAt=ms;
        break;
      case 'cancelmic':
        pending=null;
        reply(call,{st:'empty'});
        break;
      case 'senddraft':{
        const base=lines[stage];
        if(!base||!base.pages.length)throw Error('Unexpected commit');
        const item={parts:base.parts.slice(0,part),pages:base.pages};
        if(part!==base.parts.length)item.pages=[['這題只收到「'+item.parts.join('')+'」。','等「接著說」再補下一段。']];
        submit++;stage++;pending=null;recorded=[];
        answerData={item,key,sent:ms,allowed:false,finalSeen:false};
        reply(call,readPage(0));
        break;
      }
      case 'readpage':reply(call,readPage(token%10000-1));break;
      case 'permit':{
        const ok=answerData&&key===answerData.key&&answerData.finalSeen&&!answerData.allowed;
        if(ok){permits++;answerData.allowed=true}
        reply(call,{allow:ok?String(key):'0'});
        break;
      }
      case 'dropdraft':case 'receipt':reply(call,{});break;
      default:throw Error('Unexpected request '+kind);
    }
  }
  function say(){
    const state=device.read();
    if(!pending||pending.spoken||state.mode!==2||state.settle||pending.call.id!==state.seqno)return false;
    const item=lines[stage],word=item?.parts[pending.part];
    if(!word)return false;
    spoken++;
    pending.spoken=true;pending.ends=ms+1400;
    reply(null,{st:'rec',tx:word});
    return true;
  }
  function flush(){
    for(let limit=0;inbox.length;limit++){
      if(limit>20)throw Error('Unexpected loop');
      receive(inbox.shift());
    }
  }
  function tick(){
    ms+=200;
    if(running)device.timeout(0);
    flush();
    if(!pending)return;
    const {call,part,key,at,ends}=pending;
    const state=device.read();
    if(state.mode!==2||state.seqno!==call.id||state.settle){pending=null;return}
    const item=lines[stage];
    if(!pending.spoken){
      // A single sample sentence includes its internal two-second pause.
      if((part>0||allowAuto)&&ms-at>=(part?2000:2600))say();
      return;
    }
    if(ms<ends)return;
    pending=null;
    if(!item.pages.length){
      finish=true;
      reply(call,frame('s',0,1,1,1));
    }else{
      reply(call,frame('p',key,part+1,part+1,part+2,[item.parts.slice(0,part+1).join('')]));
    }
    flush();
  }
  function snapshot(){
    const state=device.read();
    return {...state,stage,auto:allowAuto,ms,open,submit,permits,spoken,finish,lit:holdUntil>ms,
      recorded:[...recorded],wait:Math.max(0,ms-voiceAt),
      ready:!!pending&&!pending.spoken&&pending.part===0&&state.mode===2&&!state.settle,
      part:pending?.part||0,quote:lines[stage]?.parts.join('')||'',prompt:answerData?.item.parts.join('')||''};
  }
  device.open();flush();
  return {model,snapshot,tick,say,
    auto(value){allowAuto=!!value},
    start(){
      const s=snapshot();
      if(finish||s.arm||s.chain||s.reading||s.mode===2||s.mode===4)return false;
      device.double();open++;flush();return true;
    },
    send(){
      const s=snapshot();
      if(s.mode!==2||!s.pieces||s.settle||s.heard||!s.gapUntil)return false;
      device.double();flush();return true;
    },
    single(){device.click();flush()},
    crown(direction){device.turn(direction<0?-1:1);flush()},
    close(){device.close();pending=null;inbox=[]}
  };
}
export function script(){
  const head='const {'+[...ids,...primitive].join(',')+'}=api;';
  const logic=firmware.toString().replace('/*PROGRAM*/',()=>head+'\n'+source);
  const args=[app.ui,ids,story].map(x=>JSON.stringify(x)).join(',');
  return 'function startPractice(){return ('+makePractice.toString()+')('+logic+','+args+')}';
}
export function fixture(){
  return vm.runInNewContext(script()+'\nstartPractice()',{TextEncoder},{timeout:1000});
}
export function html(){
  const pictures=Object.fromEntries(Array.from({length:24},(_,i)=>{
    const name='ui'+String(i).padStart(2,'0')+'.png';
    return [name,'data:image/png;base64,'+read('field/assets/'+name).toString('base64')];
  }));
  const body=script()+'\nconst sprites='+JSON.stringify(pictures)+';';
  assert(!/<\/script/i.test(body));
  const mark=read('../web/glasses.svg').toString();
  return read('practice-template.html').toString().replace('<!--MARK-->',()=>mark).replace('/*GENERATED*/',()=>body);
}
if(process.argv.includes('--write')){
  writeFileSync(new URL('../web/practice.html',import.meta.url),html());
  console.log('Generated web/practice.html');
}
