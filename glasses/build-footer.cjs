// Generate the tiny fixed labels for SpareScript. No photos, account or network.
const {chromium}=require('playwright');
const {mkdirSync,readFileSync,writeFileSync}=require('node:fs');
const {join}=require('node:path');
const labels=[
  ['你說','轉動翻頁'],['你說','回應中'],['已暫停','單擊繼續'],
  ['自動翻頁','單擊暫停'],['Gemini','接收中'],['即將續聽','單擊暫停'],
  ['雙擊開口','轉動回看'],['已暫停','雙擊繼續'],['準備收音','單擊暫停'],
  ['請說','單擊暫停'],['正在聽','停頓送出'],['接著說','雙擊送出']
];
(async()=>{
  const typeface=readFileSync(process.argv[2]||'C:/Windows/Fonts/NotoSansTC-VF.ttf').toString('base64');
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined,headless:true});
  try{
    const page=await browser.newPage({offline:true,deviceScaleFactor:1});
    const assets=await page.evaluate(async({typeface,labels})=>{
      const tc=new FontFace('FooterTC','url(data:font/ttf;base64,'+typeface+')',{weight:'100 900'});
      document.fonts.add(await tc.load());
      const canvas=document.createElement('canvas'),c=canvas.getContext('2d');
      const out=[];
      function blank(w,h){
        canvas.width=w;canvas.height=h;
        c.fillStyle='#000';c.fillRect(0,0,w,h);c.textBaseline='alphabetic';
      }
      function add(){out.push(canvas.toDataURL().split(',')[1]);}
      for(const ch of '0123456789/'){
        blank(8,16);c.fillStyle='#aaa';c.font='500 13px FooterTC';
        c.textAlign='center';c.fillText(ch,4,13);add();
      }
      for(const [index,pair] of labels.entries()){
        blank(128,16);c.font='500 14px FooterTC';c.textAlign='left';
        const [action,hint]=pair;
        const dot=index>=9;
        const start=dot?13:0;
        const split=Math.round(start+c.measureText(action).width);
        if(split+14+c.measureText(hint).width>128)throw Error(pair.join(' '));
        if(dot){
          c.fillStyle='#fff';c.beginPath();c.arc(5,8,4,0,2*Math.PI);c.fill();
        }
        c.fillStyle=dot?'#eee':'#bbb';c.fillText(action,start,13);
        c.fillStyle='#888';c.fillRect(split+6,7,2,2);
        c.fillStyle=dot?'#bbb':'#aaa';c.fillText(hint,split+14,13);
        add();
      }
      return out;
    },{typeface,labels});
    const output=join(__dirname,'talk','assets');mkdirSync(output,{recursive:true});
    for(const [i,png] of assets.entries())writeFileSync(join(output,'ui'+String(i).padStart(2,'0')+'.png'),Buffer.from(png,'base64'));
    console.log('Created '+assets.length+' fixed-size footer elements.');
  }finally{await browser.close()}
})().catch(e=>{console.error(e.message);process.exitCode=1});
