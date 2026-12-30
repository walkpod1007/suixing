'use strict';
// Store-only ZIP. All filenames are hardcoded in the checked-in bundle.
// The ID is never an archive path, URL parameter, cookie or storage key.
const enc = new TextEncoder();
function checksum(bytes){
  let c=0xffffffff;
  for(const b of bytes){
    c^=b;
    for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0);
  }
  return (c^0xffffffff)>>>0;
}
function zipFiles(entries){
  const blocks=[],index=[];
  let offset=0, length=0;
  for(const [path,bytes] of entries){
    const name=enc.encode(path);
    const h=new Uint8Array(30),hView=new DataView(h.buffer);
    hView.setUint32(0,0x04034b50,true);
    hView.setUint16(4,20,true);
    hView.setUint16(6,0x0800,true);
    hView.setUint16(12,0x21,true);
    hView.setUint32(14,checksum(bytes),true);
    hView.setUint32(18,bytes.length,true);
    hView.setUint32(22,bytes.length,true);
    hView.setUint16(26,name.length,true);
    const meta=new Uint8Array(46),view=new DataView(meta.buffer);
    view.setUint32(0,0x02014b50,true);
    view.setUint16(4,20,true);
    meta.set(h.subarray(4),6);
    view.setUint32(42,offset,true);
    blocks.push(h,name,bytes);
    index.push(meta,name);
    length+=meta.length+name.length;
    offset+=h.length+name.length+bytes.length;
  }
  const end=new Uint8Array(22),eView=new DataView(end.buffer);
  eView.setUint32(0,0x06054b50,true);
  eView.setUint16(8,entries.length,true);
  eView.setUint16(10,entries.length,true);
  eView.setUint32(12,length,true);
  eView.setUint32(16,offset,true);
  return new Blob([...blocks,...index,end],{type:'application/zip'});
}
const form=document.getElementById('pack'),choice=document.getElementById('choice');
const input=document.getElementById('identity'),result=document.getElementById('result');
const output=document.getElementById('output'),contents=document.getElementById('contents');
const file=document.getElementById('file');
const canDownload=location.protocol==='file:'||['127.0.0.1','localhost'].includes(location.hostname);
if(canDownload)document.getElementById('generate').textContent='下載小程式原始碼 ZIP ↓';
let source={};
function clearResult(){
  output.hidden=true;contents.value='';result.textContent='';source={};
}
file.addEventListener('change',()=>{contents.value=source[file.value]||'';});
document.getElementById('select-code').addEventListener('click',()=>{
  contents.focus();contents.select();contents.setSelectionRange(0,contents.value.length);
  document.getElementById('selection').textContent='已全選 '+file.value+'。請按 Ctrl+C、⌘C 或手機的「複製」。';
});
const notes={
 field:'含 Gemini 全螢幕 24hr 續問、對話跳導航、跳錄音與雙語字幕。需 Agent、聽寫、螢幕和按鍵權限。',
 translate:'點開即自動啟動日／英 → 繁中即時雙語字幕（5 分鐘靜音續聽、轉表冠切語言、單擊暫停）。需 Agent、聽寫、螢幕和按鍵權限。',
 record:'點開即自動啟動 Pixel 持續錄音並顯示計時與逐字稿（單擊停止存檔、長按退出背景續錄）。需 Agent、螢幕和按鍵權限。',
 turn:'獨立的步行轉彎箭頭畫面。需 Agent 與螢幕權限。',
 caption:'另搭配 Spare 即時字幕。需字幕、Agent、螢幕和按鍵權限。譯文定稿後才傳送。'
};
const requested=new URLSearchParams(location.search).get('app');
if(Object.hasOwn(notes,requested))choice.value=requested;
function update(){
  clearResult();
  input.value='';
  input.placeholder='dev.你的代號.'+choice.value;
  document.getElementById('note').textContent=notes[choice.value];
}
update();
choice.addEventListener('change',update);
input.addEventListener('input',clearResult);
form.addEventListener('submit',e=>{
  e.preventDefault();
  const kind=choice.value;
  const id=input.value.trim();
  if(!/^dev\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(id)||id.length>96||/^dev\.(?:fixture|example)\./.test(id)){
    input.value='';
    result.textContent='請填入工坊分配的完整 ID。只需要 app.json 的 id，請勿填網址或通行碼。';
    result.className='error';
    input.focus();
    return;
  }
  result.className='';
  if(typeof modules==='undefined'||!Object.hasOwn(modules,kind)){
    result.textContent='小程式來源尚未載入，請重新整理，或依原始碼教學製作。';
    return;
  }
  const files=Object.entries(modules[kind]).map(([path,entry])=>[
    path, path==='app.json'?enc.encode(JSON.stringify({id,...entry},null,2)+'\n'):
      Uint8Array.from(atob(entry),char=>char.charCodeAt(0))
  ]);
  source=Object.fromEntries(files.filter(([name])=>name==='app.json'||name==='main.ss')
    .map(([name,bytes])=>[name,new TextDecoder().decode(bytes)]));
  file.value='app.json';contents.value=source['app.json'];output.hidden=false;
  result.textContent='已產生 '+kind+' 的設定，請將下方全文存成 app.json，並在手機填入相同的 ID。';
  document.getElementById('selection').textContent='可用 Ctrl+C 或手機的複製功能，再貼回自己的專案。';
  if(!canDownload)return;
  const blob=zipFiles(files);
  const url=URL.createObjectURL(blob);
  const link=document.createElement('a');
  link.href=url;link.download='suixing-'+kind+'.zip';
  document.body.append(link);link.click();link.remove();
  setTimeout(()=>URL.revokeObjectURL(url),60000);
  result.textContent='已準備 suixing-'+kind+'.zip（'+files.length+' 個檔案）。解壓縮後放進工坊專案，記得在手機填相同的 ID。';
});
