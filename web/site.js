'use strict';
const byId = (id) => document.getElementById(id);
const scenes = [
  '<small>日文 → 繁中</small><span lang="ja">次は、西４丁目です。</span><strong>下一站是西四丁目。</strong>',
  '<small>隨行　·　Gemini</small><span>札幌在哪裡？</span><strong>在日本北海道的西南部。</strong>',
  '<small>步行　·　示範路線</small><strong class="turn"><svg viewBox="0 0 32 32"><path d="M6 28V15Q6 10 11 10H26m-7-7 7 7-7 7"/></svg>120 公尺後右轉</strong><span>前往示範公園</span>'
];
const features = {
 chat:['全螢幕小程式','雙擊一次，接著問。',['「札幌在哪裡？」','「那裡冬天會下雪嗎？」'],'打開眼鏡裡的「隨行」後雙擊表冠。看到「請說」，接著追問即可。轉動表冠能回看原句，單擊暫停。','同一天沿用一串 Gemini 對話。隨行在手機加密保留最近七天問答，Google 帳戶紀錄另行管理。','練習連續問答','practice.html'],
 maps:['手機開圖・鏡片指引需金鑰','下一個路口，看一眼。',['「打開 Google 地圖」','「導航到台北車站」'],'第一句在手機開啟 Google 地圖。第二句準備步行路線，須確認後開始。鏡片在同一頁更新下一個轉彎與距離。','步行提示需要自己的 Google Routes API 金鑰、使用期間的精確位置與眼鏡小程式。只在安全處停下查看。','試看路口轉向','preview.html#walk'],
 translate:['手機可離線試用','把日英文字翻成繁中。',['すみません、東京駅はどこですか？','請問東京車站在哪裡？'],'打開即時翻譯，選日文或英文。直接輸入文字或試譯內建例句。選「下一句直接翻譯」可讓眼鏡聽寫下一句。','手機內建日英翻譯模型，不需另外下載。眼鏡聽寫由 Spare 負責，語言與辨識方式請在 Spare 確認。','試看分段翻譯','preview.html#interpret'],
 caption:['實驗功能・需字幕小程式','先看原文，再看譯文。',['When does the next train leave?','下一班列車何時出發？'],'在隨行選日文或英文並同意接收。Spare 的即時字幕選同一種語言和本機識別。開始後打開眼鏡的「隨行字幕」，只在畫面提示時雙擊。','先取得對方同意。長句受傳輸限制，譯文可能晚幾秒。手機須解鎖，實戴效果仍待驗證。結束時請在兩邊停止。','看字幕如何出現','preview.html#subtitle'],
 notes:['手機錄音・眼鏡文字筆記','隨手記下，回頭整理。',['「開始即時筆記」','「結束筆記」'],'眼鏡可分段做文字筆記。持續錄音則要在手機按開始，使用手機麥克風，支援離線中文逐字稿。選好段落可開啟 Gemini 草稿。','請先取得在場者同意。錄音與筆記會加密保留，直到手動刪除。鎖屏後錄音仍可持續，請在手機確認停止。','試看筆記與錄音','preview.html#memo'],
 movie:['全螢幕小程式','把要看的字送上鏡片。',['選「只投文字」','預覽後再按投放'],'投放行程或講稿無須問 Gemini。beta.7 錄的 MP4 可以在本機轉為綠字透明背景。beta.8 開發版的首頁可直接錄製透明 MOV。','最長二十分鐘。影片依手機送出的畫面重建，不含眼前景物、手機畫面或聲音。實際鏡片顯示時間可能不同。','開啟透明轉檔工具','transparent.html'],
 notices:['預設關閉','只看你選的通知。',['先選來源 App','可只顯示 App 名稱'],'開啟「收看通知」，只挑想在鏡片看到的 App。需要你另外同意 Android 的通知存取。','Android 會授予較廣的讀取範圍。隨行依清單篩選，通知不送給 Gemini，也不加入鏡片錄影。','看資料與權限','#data-faq'],
 panel:['手機首頁','把常用入口放在最前面。',['問答　導航　翻譯　錄音'],'選「自訂起始面板」，點功能名稱設定啟動頁，用左右鍵調整順序。也可以把隨行對話加進 Android 快速設定。','這裡改的是手機首頁。眼鏡首頁雙擊仍由 Spare 控制。打開隨行小程式後，雙擊才會進入連續對話。','了解表冠操作','practice.html']
};
function switchGroup(name, change){
 const all=[...document.querySelectorAll('[data-'+name+']')];
 all.forEach((btn,i)=>{
   btn.addEventListener('click',()=>{
     for(const el of all) el.setAttribute('aria-pressed',String(el===btn));
     change(btn.dataset[name]);
   });
   btn.addEventListener('keydown',e=>{
     if(!['ArrowRight','ArrowDown','ArrowLeft','ArrowUp','Home','End'].includes(e.key))return;
     e.preventDefault();
     const next=e.key==='Home'?0:e.key==='End'?all.length-1:(i+all.length+(['ArrowRight','ArrowDown'].includes(e.key)?1:-1))%all.length;
     all[next].focus();all[next].click();
   });
 });
}
switchGroup('scene',key=>{byId('lens').innerHTML=scenes[Number(key)];byId('lens-link').href='preview.html#'+['subtitle','talk','integrated'][Number(key)];});
switchGroup('feature',key=>{
  const [status,title,sample,story,limit,link,href]=features[key];
  byId('status').textContent=status;
  byId('feature-title').textContent=title;
  const example=byId('sample'); example.replaceChildren();
  sample.forEach((s,i)=>{if(i)example.append(document.createElement('br'));example.append(s)});
  byId('story').textContent=story;byId('limit').textContent=limit;
  const phone=byId('phone');phone.src=key+'.webp';phone.alt=title+' Android 模擬器示範';
  byId('more').firstChild.textContent=link+' ';byId('more').href=href;
});
function openAnswer(){
 const target=byId(location.hash.slice(1));
 if(target?.tagName==='DETAILS')target.open=true;
}
window.addEventListener('hashchange',openAnswer);openAnswer();
let timer;
function flash(t){
 const toast=byId('message');toast.textContent=t;clearTimeout(timer);
 timer=setTimeout(()=>{toast.textContent=''},3500);
}
const share=document.querySelector('.share');
if(share&&location.protocol==='https:'&&(navigator.share||navigator.clipboard)){
  share.hidden=false;
  share.addEventListener('click',async()=>{
    const url=location.origin+location.pathname.replace(/index\.html$/,'');
    try{
      if(navigator.share)await navigator.share({title:document.title,url});
      else{await navigator.clipboard.writeText(url);flash('已複製安裝指南網址');}
    }catch(e){if(e.name!=='AbortError')flash('請用瀏覽器的分享功能');}
  });
}
if(navigator.clipboard){
 for(const button of document.querySelectorAll('[data-copy]')){
  button.hidden=false;
  button.addEventListener('click',async()=>{
    try{await navigator.clipboard.writeText(byId(button.dataset.copy).textContent);flash('已複製校驗碼');}
    catch{flash('請長按校驗碼並選擇複製');}
  });
 }
}
