// Generate the tiny fixed labels for SpareScript. No photos, account or network.
const {chromium}=require('playwright');
const {mkdirSync,readFileSync,writeFileSync}=require('node:fs');
const {join}=require('node:path');
// Keep the icon, the standby mark and the Android launcher mark in sync.
const vector=readFileSync(join(__dirname,'../android/res/drawable/glasses.xml'),'utf8');
const shapes=[...vector.matchAll(/android:pathData="([^"]+)"/g)].map(m=>m[1]);
const labels=['你說','等待回覆','已暫停','自動翻頁','回答中','即將續聽','雙擊續問','雙擊繼續','準備收音','請說','正在聽','接著說'];
(async()=>{
  const typeface=readFileSync(process.argv[2]||'C:/Windows/Fonts/NotoSansTC-VF.ttf').toString('base64');
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined,headless:true});
  try{
    const page=await browser.newPage({offline:true,deviceScaleFactor:1});
    const assets=await page.evaluate(async({typeface,labels,shapes})=>{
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
      for(const [index,label] of labels.entries()){
        blank(76,16);c.font='500 14px FooterTC';c.textAlign='left';
        const dot=index>=9;
        const left=dot?13:0;
        if(left+c.measureText(label).width>76)throw Error(label);
        if(dot){
          c.fillStyle='#fff';c.beginPath();c.arc(5,8,4,0,2*Math.PI);c.fill();
        }
        c.fillStyle=dot?'#eee':'#bbb';c.fillText(label,left,13);add();
      }
      function mark(w,h,ink) {
        blank(w,h);c.save();c.translate(w/2,h/2);c.scale(w/96,w/96);c.translate(-48,-44);
        c.strokeStyle=ink;c.fillStyle=ink;c.lineWidth=5;c.lineJoin='round';c.lineCap='round';
        c.stroke(new Path2D(shapes[0]));c.fill(new Path2D(shapes[1]),'evenodd');c.restore();add();
      }
      mark(64,38,'#fff');mark(44,44,'#fff');
      return out;
    },{typeface,labels,shapes});
    const output=join(__dirname,'field','assets');mkdirSync(output,{recursive:true});
    writeFileSync(join(output,'../icon.png'),Buffer.from(assets.pop(),'base64'));
    for(const [i,png] of assets.entries())writeFileSync(join(output,'ui'+String(i).padStart(2,'0')+'.png'),Buffer.from(png,'base64'));
    console.log('Created '+assets.length+' field assets.');
  }finally{await browser.close()}
})().catch(e=>{console.error(e.message);process.exitCode=1});
